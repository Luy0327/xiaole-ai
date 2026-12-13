package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.TerminalRuntime
import ai.xiaole.app.agent.terminal.terminalEnvironment
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

internal class EnvironmentDoctor(
    private val store: EnvironmentCapabilityStore,
    private val execute: suspend (
        key: EnvironmentKey,
        identity: String,
        command: String,
        timeoutSeconds: Long,
    ) -> InstallerCommandResult = { key, identity, command, timeoutSeconds ->
        InstallerShellRunner.run(
            command = command,
            timeoutSeconds = timeoutSeconds,
            environment = key.distribution.terminalEnvironment,
            linuxRootfsPath = key.rootfsPath,
            identity = identity,
        )
    },
    private val rootAvailable: () -> Boolean = { TerminalRuntime.rootAvailable },
    private val clock: () -> Long = System::currentTimeMillis,
    private val perComponentTimeoutSeconds: Long = DEFAULT_COMPONENT_TIMEOUT_SECONDS,
    private val totalBudgetMillis: Long = DEFAULT_TOTAL_BUDGET_MILLIS,
    private val monotonicNanos: () -> Long = System::nanoTime,
) {
    init {
        require(perComponentTimeoutSeconds > 0)
        require(totalBudgetMillis > 0)
        require(totalBudgetMillis <= Long.MAX_VALUE / NANOS_PER_MILLI)
    }

    suspend fun check(key: EnvironmentKey, componentIds: Set<String>): EnvironmentSnapshot {
        require(key.rootfsPath.isNotBlank())
        require(LinuxEnvironmentPaths.backendOf(key.rootfsPath) == key.backend) {
            "Environment key backend does not match its frozen rootfs path"
        }
        require(componentIds.all { it in COMPONENT_IDS }) { "Unknown environment component" }
        if (componentIds.isEmpty()) return store.read(key)

        val existing = store.read(key)
        val existingById = existing.components.associateBy { it.componentId }
        val updated = existing.components.toMutableList()
        val identity = if (key.backend == LinuxExecutionBackend.PROOT) "user" else "root"
        val startedAtNanos = monotonicNanos()
        val deadlineNanos = startedAtNanos + totalBudgetMillis * NANOS_PER_MILLI
        val checkedAt = clock()

        for (componentId in COMPONENT_ORDER.filter { it in componentIds }) {
            val previous = existingById[componentId]
            val result = when {
                key.backend == LinuxExecutionBackend.CHROOT && !rootAvailable() ->
                    failedCheck(componentId, ROOT_UNAVAILABLE, "Root access is unavailable")
                monotonicNanos() >= deadlineNanos ->
                    failedCheck(componentId, TOTAL_TIMEOUT, "Environment check time budget elapsed")
                else -> executeCheck(key, identity, componentId, PROBES.getValue(componentId), deadlineNanos)
            }
            val installState = when {
                result.passed -> ComponentInstallState.INSTALLED
                result.code == COMPONENT_MISSING && previous == null -> ComponentInstallState.ABSENT
                previous != null -> previous.installState
                else -> ComponentInstallState.ABSENT
            }
            val capability = ComponentCapability(
                componentId = componentId,
                revision = currentRevision(componentId),
                version = if (result.passed) extractVersion(result.summary) ?: previous?.version else previous?.version,
                installState = installState,
                checkState = if (result.passed) ComponentCheckState.PASSED else ComponentCheckState.FAILED,
                checkedAt = checkedAt,
                reasonCode = result.code,
                checks = listOf(result),
            )
            val existingIndex = updated.indexOfFirst { it.componentId == componentId }
            if (existingIndex >= 0) updated[existingIndex] = capability else updated += capability
        }

        return EnvironmentSnapshot(
            key = key,
            components = updated.sortedBy { COMPONENT_ORDER.indexOf(it.componentId).let { index -> if (index < 0) Int.MAX_VALUE else index } },
            capturedAt = checkedAt,
        ).also(store::write)
    }

    private suspend fun executeCheck(
        key: EnvironmentKey,
        identity: String,
        componentId: String,
        probe: Probe,
        deadlineNanos: Long,
    ): CapabilityCheck {
        val remainingNanos = (deadlineNanos - monotonicNanos()).coerceAtLeast(0L)
        if (remainingNanos == 0L) return failedCheck(componentId, TOTAL_TIMEOUT, "Environment check time budget elapsed")
        val allowedNanos = minOf(perComponentTimeoutSeconds * NANOS_PER_SECOND, remainingNanos)
        val timeoutMillis = ((allowedNanos + NANOS_PER_MILLI - 1) / NANOS_PER_MILLI).coerceAtLeast(1L)
        val timeoutSeconds = ((timeoutMillis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND)
            .coerceIn(1L, perComponentTimeoutSeconds)

        return try {
            val result = withTimeout(timeoutMillis) {
                execute(key, identity, probe.command, timeoutSeconds)
            }
            when {
                result.exitCode == 0 -> CapabilityCheck(
                    id = "$componentId.runtime",
                    passed = true,
                    summary = successSummary(componentId, result.output),
                )
                result.exitCode == -2 -> failedCheck(componentId, CHECK_TIMEOUT, "Runtime check timed out")
                result.exitCode == -1 && key.backend == LinuxExecutionBackend.CHROOT && !rootAvailable() ->
                    failedCheck(componentId, ROOT_UNAVAILABLE, "Root access is unavailable")
                result.output.contains("missing:", ignoreCase = true) ||
                    result.output.contains("not found", ignoreCase = true) ||
                    result.output.contains("command not found", ignoreCase = true) ->
                    failedCheck(componentId, COMPONENT_MISSING, "One or more required executables are unavailable")
                result.exitCode == -1 -> failedCheck(componentId, COMMAND_START_FAILED, "Could not start a command in the selected environment")
                else -> failedCheck(componentId, CHECK_FAILED, "Runtime probe exited with code ${result.exitCode}")
            }
        } catch (_: TimeoutCancellationException) {
            failedCheck(componentId, CHECK_TIMEOUT, "Component check timed out")
        } catch (_: SecurityException) {
            failedCheck(componentId, ROOT_UNAVAILABLE, "Root access is unavailable")
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            failedCheck(componentId, COMMAND_START_FAILED, "Could not start a command in the selected environment")
        }
    }

    private fun successSummary(componentId: String, output: String): String {
        if (componentId == BASE) return BASE_CHECK_PASSED
        val version = extractVersion(output)
        return version?.let { "$VERSION_PREFIX$it" } ?: "check passed"
    }

    private fun extractVersion(output: String): String? {
        val explicit = output.lineSequence()
            .map(String::trim)
            .firstOrNull { it.startsWith(VERSION_PREFIX) }
            ?.removePrefix(VERSION_PREFIX)
            .orEmpty()
        val match = VERSION_PATTERN.find(explicit.ifBlank { output }) ?: return null
        return match.groupValues[1].take(MAX_VERSION_CHARS)
    }

    private fun currentRevision(componentId: String): Int = when (componentId) {
        BASE -> BASE_COMPONENT_REVISION
        COMMON_TOOLS -> AlpineEnvironmentPaths.TOOLSET_REVISION
        APK_ANALYSIS -> AlpineEnvironmentPaths.APK_ANALYSIS_REVISION
        else -> LinuxPackageProfiles.ALL.firstOrNull { it.id == componentId }?.revision ?: 1
    }

    private fun failedCheck(componentId: String, code: String, output: String): CapabilityCheck = CapabilityCheck(
        id = "$componentId.runtime",
        passed = false,
        code = code,
        summary = output.trim().take(MAX_SUMMARY_CHARS).ifBlank { code },
    )

    private data class Probe(val command: String)

    companion object {
        const val BASE = "base"
        const val COMMON_TOOLS = "common_tools"
        const val PYTHON = "python"
        const val NODE = "node"
        const val SSH = "ssh"
        const val APK_ANALYSIS = "apk_analysis"
        private val COMPONENT_ORDER = listOf(BASE, COMMON_TOOLS, PYTHON, NODE, SSH, APK_ANALYSIS)
        val COMPONENT_IDS: Set<String> = COMPONENT_ORDER.toSet()

        const val ROOT_UNAVAILABLE = "ROOT_UNAVAILABLE"
        const val CHECK_TIMEOUT = "CHECK_TIMEOUT"
        const val TOTAL_TIMEOUT = "TOTAL_CHECK_TIMEOUT"
        const val COMMAND_START_FAILED = "COMMAND_START_FAILED"
        const val COMPONENT_MISSING = "COMPONENT_MISSING"
        const val CHECK_FAILED = "CHECK_FAILED"

        private const val BASE_COMPONENT_REVISION = 1
        private const val DEFAULT_COMPONENT_TIMEOUT_SECONDS = 10L
        private const val DEFAULT_TOTAL_BUDGET_MILLIS = 120_000L
        private const val MILLIS_PER_SECOND = 1_000L
        private const val NANOS_PER_SECOND = 1_000_000_000L
        private const val NANOS_PER_MILLI = 1_000_000L
        private const val MAX_SUMMARY_CHARS = 240
        private const val MAX_VERSION_CHARS = 160
        private const val VERSION_PREFIX = "XIAOLE_VERSION:"
        private const val BASE_CHECK_PASSED = "XIAOLE_BASE_OK"
        private val VERSION_PATTERN = Regex("(?<![A-Za-z0-9])v?(\\d+\\.\\d+(?:\\.\\d+){0,2}(?:[-+][A-Za-z0-9.]+)?)(?![A-Za-z0-9])")

        private val PROBES = mapOf(
            BASE to Probe("test -x /bin/sh && /bin/sh -c 'printf XIAOLE_BASE_OK'"),
            COMMON_TOOLS to Probe(
                "set -e; for x in bash git curl rg jq tar unzip; do command -v \"${'$'}x\" >/dev/null 2>&1 || { printf 'missing:%s\\n' \"${'$'}x\"; exit 20; }; done; printf 'XIAOLE_VERSION:'; git --version; curl --version | head -n 1; rg --version | head -n 1; jq --version",
            ),
            PYTHON to Probe(
                "printf 'XIAOLE_VERSION:'; uv --version && python3 --version && python3 -c 'import ssl,json,sqlite3; print(\"imports-ok\")'",
            ),
            NODE to Probe("printf 'XIAOLE_VERSION:'; node --version && npm --version"),
            SSH to Probe("printf 'XIAOLE_VERSION:'; ssh -V 2>&1; ssh -G localhost >/dev/null"),
            APK_ANALYSIS to Probe("printf 'XIAOLE_VERSION:'; java -version 2>&1 && jadx --version && apktool --version"),
        )
    }
}
