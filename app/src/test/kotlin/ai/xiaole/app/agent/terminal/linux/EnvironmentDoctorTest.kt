package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.coroutines.runBlocking

class EnvironmentDoctorTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun pythonProbeExecutesImportsWithValidPythonQuoting() = runBlocking {
        val store = EnvironmentCapabilityStore(File(temporary.root, "probe-state"))
        val key = store.resolveKey(LinuxDistribution.DEBIAN, LinuxExecutionBackend.PROOT, "/app/terminal-user/proot/debian/rootfs")
        val bin = temporary.newFolder("bin")
        File(bin, "uv").apply { writeText("#!/bin/sh\nprintf 'uv 0.12.7\\n'\n"); setExecutable(true) }
        val doctor = EnvironmentDoctor(store, execute = { _, _, command, _ ->
            val builder = ProcessBuilder("sh", "-c", command).redirectErrorStream(true)
            builder.environment()["PATH"] = "${bin.absolutePath}:${builder.environment()["PATH"]}"
            val process = builder.start()
            val output = process.inputStream.bufferedReader().readText()
            InstallerCommandResult(process.waitFor(), output)
        })

        val result = doctor.check(key, setOf(EnvironmentDoctor.PYTHON)).components.single()
        assertTrue(result.checks.single().summary, result.checkState == ComponentCheckState.PASSED)
    }

    @Test
    fun checksOnlyRequestedComponentsUsingTheBoundKeyAndIdentity() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "state"))
        val key = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/data/user/0/app/files/terminal-user/proot/debian/rootfs",
        )
        val invocations = mutableListOf<DoctorInvocation>()
        val doctor = EnvironmentDoctor(
            store = store,
            execute = { executionKey, identity, command, timeoutSeconds ->
                invocations += DoctorInvocation(executionKey, identity, command, timeoutSeconds)
                InstallerCommandResult(0, "SHELL_TOKEN=do-not-store\nXIAOLE_VERSION:12.3.4\n")
            },
            rootAvailable = { false },
            clock = { 100L + invocations.size },
        )

        val snapshot = runCheck(doctor, key, setOf("base", "python"))

        assertEquals(2, invocations.size)
        assertTrue(invocations.all { it.key == key && it.identity == "user" })
        assertTrue(invocations.all { it.timeoutSeconds in 1L..10L })
        assertTrue(invocations.all { it.command.contains("${'$'}") || it.command.isNotBlank() })
        assertEquals(setOf("base", "python"), snapshot.components.map { it.componentId }.toSet())
        assertTrue(snapshot.components.all { it.checkState == ComponentCheckState.PASSED })
        assertTrue(snapshot.components.all { it.installState == ComponentInstallState.INSTALLED })
        assertTrue(snapshot.components.all { it.checkedAt != null })
        assertNull(snapshot.component("base").version)
        assertEquals("12.3.4", snapshot.component("python").version)
        assertTrue(snapshot.components.all { !it.checks.single().summary.contains("do-not-store") })
        assertEquals(snapshot, store.read(key))
    }

    @Test
    fun missingCliFailsOnlyOnExplicitCheckAndDoesNotMutateUnrequestedComponents() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "state"))
        val key = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/data/user/0/app/files/terminal-user/proot/debian/rootfs",
        )
        store.write(
            EnvironmentSnapshot(
                key = key,
                components = listOf(
                    ComponentCapability(
                        componentId = "base",
                        revision = 1,
                        version = "debian-13",
                        installState = ComponentInstallState.INSTALLED,
                        checkState = ComponentCheckState.NOT_CHECKED,
                    ),
                ),
                capturedAt = 10L,
            ),
        )
        var executorCalls = 0
        val doctor = EnvironmentDoctor(
            store = store,
            execute = { _, _, _, _ ->
                executorCalls++
                InstallerCommandResult(127, "API_TOKEN=do-not-store\nmissing:python3\n")
            },
            rootAvailable = { false },
            clock = { 200L },
        )

        val before = store.read(key)
        assertEquals(0, executorCalls)
        assertEquals(ComponentCheckState.NOT_CHECKED, before.component("base").checkState)
        val after = runCheck(doctor, key, setOf("python"))

        assertEquals(1, executorCalls)
        assertEquals(ComponentCheckState.NOT_CHECKED, after.component("base").checkState)
        assertEquals(ComponentCheckState.FAILED, after.component("python").checkState)
        assertEquals("COMPONENT_MISSING", after.component("python").reasonCode)
        assertFalse(after.component("python").checks.single().passed)
        assertFalse(after.component("python").checks.single().summary.contains("do-not-store"))
    }

    @Test
    fun doctorRefreshesTheComponentRevisionInsteadOfKeepingAnOldMarkerRevision() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "revision-state"))
        val key = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/data/user/0/app/files/terminal-user/proot/debian/rootfs",
        )
        store.write(EnvironmentSnapshot(
            key = key,
            components = listOf(ComponentCapability(
                componentId = "node",
                revision = LinuxPackageProfiles.NODE.revision - 1,
                version = "old",
                installState = ComponentInstallState.INSTALLED,
                checkState = ComponentCheckState.PASSED,
                checkedAt = 10L,
                checks = listOf(CapabilityCheck("node.runtime", true, null, "node starts")),
            )),
            capturedAt = 10L,
        ))
        val doctor = EnvironmentDoctor(
            store = store,
            execute = { _, _, _, _ -> InstallerCommandResult(0, "XIAOLE_VERSION:20.12.1\n") },
            rootAvailable = { false },
            clock = { 20L },
        )

        val snapshot = runCheck(doctor, key, setOf("node"))

        assertEquals(LinuxPackageProfiles.NODE.revision, snapshot.component("node").revision)
        assertEquals("20.12.1", snapshot.component("node").version)
    }

    @Test
    fun rootRevocationReturnsAReasonAndNeverFallsBackToProot() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "state"))
        val key = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.CHROOT,
            "/data/data/app/files/terminal/debian/rootfs",
        )
        var executorCalls = 0
        val doctor = EnvironmentDoctor(
            store = store,
            execute = { _, _, _, _ ->
                executorCalls++
                InstallerCommandResult(0, "unexpected fallback")
            },
            rootAvailable = { false },
        )

        val snapshot = runCheck(doctor, key, setOf("base"))
        val base = snapshot.component("base")

        assertEquals(0, executorCalls)
        assertEquals(ComponentCheckState.FAILED, base.checkState)
        assertEquals("ROOT_UNAVAILABLE", base.reasonCode)
        assertTrue(snapshot.key.backend == LinuxExecutionBackend.CHROOT)
        assertFalse(base.checks.single().passed)
    }

    @Test
    fun componentTimeoutIsRecordedAndSubsequentChecksContinueWithinTotalBudget() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "state"))
        val key = store.resolveKey(
            LinuxDistribution.ALPINE,
            LinuxExecutionBackend.PROOT,
            "/data/user/0/app/files/terminal-user/proot/alpine/rootfs",
        )
        val checkedCommands = mutableListOf<String>()
        val doctor = EnvironmentDoctor(
            store = store,
            execute = { _, _, command, _ ->
                checkedCommands += command
                if (checkedCommands.size == 1) InstallerCommandResult(-2, "timed out")
                else InstallerCommandResult(0, "XIAOLE_VERSION:ok\n")
            },
            rootAvailable = { false },
            clock = { checkedCommands.size * 100L },
            totalBudgetMillis = 1_000,
        )

        val snapshot = runCheck(doctor, key, linkedSetOf("base", "common_tools"))

        assertEquals(2, checkedCommands.size)
        assertEquals(ComponentCheckState.FAILED, snapshot.component("base").checkState)
        assertEquals("CHECK_TIMEOUT", snapshot.component("base").reasonCode)
        assertEquals(ComponentCheckState.PASSED, snapshot.component("common_tools").checkState)
    }

    @Test
    fun totalBudgetStopsStartingMoreCommandsAndRecordsRemainingItems() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "total-budget"))
        val key = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/data/user/0/app/files/terminal-user/proot/debian/rootfs",
        )
        var elapsedNanos = 0L
        var executorCalls = 0
        val doctor = EnvironmentDoctor(
            store = store,
            execute = { _, _, _, _ ->
                executorCalls++
                elapsedNanos = 1_100_000_000L
                InstallerCommandResult(0, "XIAOLE_VERSION:verified\\n")
            },
            rootAvailable = { false },
            clock = { 300L },
            totalBudgetMillis = 1_000,
            monotonicNanos = { elapsedNanos },
        )

        val snapshot = runCheck(doctor, key, linkedSetOf("base", "python"))

        assertEquals(1, executorCalls)
        assertEquals(ComponentCheckState.PASSED, snapshot.component("base").checkState)
        assertEquals(ComponentCheckState.FAILED, snapshot.component("python").checkState)
        assertEquals(EnvironmentDoctor.TOTAL_TIMEOUT, snapshot.component("python").reasonCode)
    }

    @Test
    fun checkTableUsesNonListeningSshAndRealToolVersionCommands() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "state"))
        val key = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/data/user/0/app/files/terminal-user/proot/debian/rootfs",
        )
        val commands = mutableListOf<String>()
        val doctor = EnvironmentDoctor(
            store = store,
            execute = { _, _, command, _ ->
                commands += command
                InstallerCommandResult(0, "XIAOLE_VERSION:1.2.3\n")
            },
            rootAvailable = { false },
        )

        val snapshot = runCheck(doctor, key, setOf("base", "common_tools", "python", "node", "ssh", "apk_analysis"))

        assertEquals(EnvironmentDoctor.COMPONENT_IDS, snapshot.components.map { it.componentId }.toSet())
        assertTrue(commands.any { it.contains("python3 -c") })
        assertTrue(commands.any { it.contains("node --version") && it.contains("npm --version") })
        assertTrue(commands.any { it.contains("ssh -G localhost") })
        assertFalse(commands.any { it.contains("sshd") && (it.contains("-p") || it.contains("listen")) })
        assertTrue(commands.any { it.contains("jadx --version") && it.contains("apktool --version") })
        assertTrue(commands.all { !it.contains("apt-get install") && !it.contains("apk add") })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownComponentIds() {
        val doctor = EnvironmentDoctor(
            store = EnvironmentCapabilityStore(File(temporary.root, "state")),
            execute = { _, _, _, _ -> InstallerCommandResult(0, "") },
            rootAvailable = { true },
        )
        val key = EnvironmentKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/data/user/0/app/files/terminal-user/proot/debian/rootfs",
            "fixed-install",
        )

        runCheck(doctor, key, setOf("retired-component"))
    }

    private fun runCheck(doctor: EnvironmentDoctor, key: EnvironmentKey, components: Set<String>): EnvironmentSnapshot =
        runBlocking { doctor.check(key, components) }

    private data class DoctorInvocation(
        val key: EnvironmentKey,
        val identity: String,
        val command: String,
        val timeoutSeconds: Long,
    )

    private fun EnvironmentSnapshot.component(id: String): ComponentCapability =
        requireNotNull(components.firstOrNull { it.componentId == id })
}
