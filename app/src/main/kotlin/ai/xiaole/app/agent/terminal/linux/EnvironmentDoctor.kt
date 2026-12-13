package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.TerminalRuntime
import ai.xiaole.app.agent.terminal.terminalEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class EnvironmentDoctor(
    private val store: EnvironmentCapabilityStore,
    private val execute: suspend (String) -> InstallerCommandResult = { command ->
        if (store.backend == LinuxExecutionBackend.CHROOT && !TerminalRuntime.rootAvailable) InstallerCommandResult(-3, "")
        else InstallerShellRunner.run(command, if (command.startsWith("xiaole-android ")) 60 else 10, store.distribution.terminalEnvironment, store.root.absolutePath,
            if (store.backend == LinuxExecutionBackend.PROOT) "user" else "root")
    },
) {
    suspend fun check(id: String): CapabilityCheck = withContext(Dispatchers.IO) {
        val script = when (id) {
            "base" -> "test -x /bin/sh && /bin/sh -c 'cat /etc/os-release | head -1'"
            "common_tools" -> "git --version && curl --version >/dev/null && rg --version >/dev/null && jq --version"
            "python" -> "uv --version && python --version && python -c 'import ssl, sqlite3'"
            "node" -> "node --version && npm --version"
            "ssh" -> "ssh -V && ssh -G -F /dev/null localhost >/dev/null"
            "dsh" -> "pnpm --version && dsh --version"
            "apk_analysis" -> "java -version && jadx --version && apktool --version"
            "native_dependencies" -> "cc --version && c++ --version && make --version && cmake --version && ninja --version && pkg-config --version && /usr/bin/python3-config --includes"
            "android_build" -> "xiaole-android doctor"
            "android_native" -> "xiaole-android doctor --native"
            else -> return@withContext CapabilityCheck(id, "UNSUPPORTED")
        }
        val before = store.read(id)
        if (before.state == "ABSENT") return@withContext before
        val result = withTimeoutOrNull(if (id.startsWith("android_")) 60_000L else 10_000L) { execute(script) } ?: InstallerCommandResult(-2, "")
        val summary = when (result.exitCode) {
            0 -> result.output.lineSequence().firstOrNull().orEmpty().filter { it.isLetterOrDigit() || it in " ._-+" }.take(96)
            -2 -> "TIMEOUT"
            -3 -> "ROOT_REQUIRED"
            127 -> "COMMAND_MISSING"
            else -> "EXIT_${result.exitCode}"
        }
        store.record(id, result.exitCode == 0, summary)
        store.read(id)
    }
}
