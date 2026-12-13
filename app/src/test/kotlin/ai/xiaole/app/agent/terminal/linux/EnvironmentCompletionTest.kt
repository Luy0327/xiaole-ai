package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.coroutines.runBlocking

class EnvironmentCompletionTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun markerAloneDoesNotPassAndRevisionInvalidatesCheck() {
        val root = folder.newFolder("rootfs")
        val marker = File(root, LinuxEnvironmentPaths.READY_MARKER).apply { writeText("installed") }
        val store = EnvironmentCapabilityStore(root, LinuxDistribution.DEBIAN)
        assertEquals("NOT_CHECKED", store.read("base").state)
        store.record("base", true, "ok")
        assertEquals("PASSED", store.read("base").state)
        assertEquals("NOT_CHECKED", EnvironmentCapabilityStore(root, LinuxDistribution.ALPINE).read("base").state)
        marker.writeText("replaced environment")
        assertNotEquals("PASSED", store.read("base").state)
    }

    @Test fun doctorRunsOnlyRequestedChecksAndRecordsRemovedTool() = runBlocking {
        val root = folder.newFolder("rootfs")
        File(root, LinuxEnvironmentPaths.READY_MARKER).writeText("ok")
        File(root, LinuxPackageProfiles.NODE.markerName).writeText("profile=2")
        val store = EnvironmentCapabilityStore(root, LinuxDistribution.DEBIAN)
        var exit = 0
        val doctor = EnvironmentDoctor(store) { command ->
            assertTrue(command.contains("node --version"))
            InstallerCommandResult(exit, "v26.8.1")
        }
        assertEquals("PASSED", doctor.check("node").state)
        exit = 127
        assertEquals("FAILED", doctor.check("node").state)
        assertEquals("NOT_CHECKED", store.read("base").state)
    }

    @Test fun nativePackagesAreDebianOnly() {
        val profile = LinuxPackageProfiles.NATIVE_DEPENDENCIES
        assertFalse(profile.specs.containsKey(LinuxDistribution.ALPINE))
        assertTrue(profile.spec(LinuxDistribution.DEBIAN).packages.containsAll(listOf("python3-dev", "build-essential", "ninja-build")))
    }
}
