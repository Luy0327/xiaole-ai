package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.linux.AlpineEnvironmentPaths
import ai.xiaole.app.agent.terminal.linux.LinuxEnvironmentPaths
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfiles
import ai.xiaole.app.agent.terminal.linux.loadEnvironmentCapabilitySnapshot
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnvironmentCapabilityStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun legacyInstallationIsRegisteredButNeverMarkedChecked() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "environment-state"))
        val key = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/app/private/proot/debian/rootfs",
        )

        val snapshot = store.registerLegacy(
            key,
            listOf(
                LegacyInstalledComponent(componentId = "base", revision = 3, version = "debian-bookworm"),
                LegacyInstalledComponent(componentId = "python", revision = 2, version = null),
            ),
        )

        assertEquals(ComponentInstallState.INSTALLED, snapshot.component("base").installState)
        assertEquals(ComponentCheckState.NOT_CHECKED, snapshot.component("base").checkState)
        assertEquals("debian-bookworm", snapshot.component("base").version)
        assertNull(snapshot.component("base").checkedAt)
        assertEquals(ComponentInstallState.INSTALLED, snapshot.component("python").installState)
        assertEquals(ComponentCheckState.NOT_CHECKED, snapshot.component("python").checkState)
        assertNull(snapshot.component("python").version)
        assertEquals(ComponentCheckState.NOT_CHECKED, store.read(key).component("python").checkState)
        assertNull(snapshot.recordIssue)
    }

    @Test
    fun backendAndInstallationIdentityDoNotShareChecks() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "environment-state"))
        val prootKey = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/app/private/proot/debian/rootfs",
        )
        val chrootKey = store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.CHROOT,
            "/data/data/app/files/terminal/debian/rootfs",
        )
        val installed = ComponentCapability(
            componentId = "base",
            revision = 3,
            version = "debian-bookworm",
            installState = ComponentInstallState.INSTALLED,
            checkState = ComponentCheckState.PASSED,
            checkedAt = 1234L,
            checks = listOf(CapabilityCheck("shell", true, null, "shell starts")),
        )
        store.write(EnvironmentSnapshot(prootKey, listOf(installed), capturedAt = 1234L))

        assertEquals(ComponentCheckState.PASSED, store.read(prootKey).component("base").checkState)
        assertEquals(emptyList<ComponentCapability>(), store.read(chrootKey).components)
        val replacementKey = store.rotateInstallation(prootKey)
        assertNotEquals(prootKey.installationId, replacementKey.installationId)
        assertEquals(emptyList<ComponentCapability>(), store.read(replacementKey).components)
        assertEquals(ComponentCheckState.PASSED, store.read(prootKey).component("base").checkState)
        assertEquals(replacementKey.installationId, store.resolveKey(
            LinuxDistribution.DEBIAN,
            LinuxExecutionBackend.PROOT,
            "/app/private/proot/debian/rootfs",
        ).installationId)
    }

    @Test
    fun legacyRootfsMarkersAreMigratedAsInstallFactsOnly() {
        val stateDirectory = File(temporary.root, "environment-state")
        val rootfs = File(temporary.root, "files/terminal-user/proot/debian/rootfs").apply { mkdirs() }
        File(rootfs, LinuxEnvironmentPaths.READY_MARKER).writeText("version=13\ndistribution=debian\n")
        File(rootfs, AlpineEnvironmentPaths.COMMON_TOOLS_MARKER).writeText(
            "toolset=${AlpineEnvironmentPaths.TOOLSET_REVISION}\nprofiles=agent\n",
        )
        File(rootfs, LinuxPackageProfiles.PYTHON.markerName).writeText(
            "profile=${LinuxPackageProfiles.PYTHON.revision}\n",
        )

        val snapshot = loadEnvironmentCapabilitySnapshot(
            stateDirectory = stateDirectory,
            distribution = LinuxDistribution.DEBIAN,
            backend = LinuxExecutionBackend.PROOT,
            rootfsPath = rootfs.path,
        )

        assertEquals(ComponentInstallState.INSTALLED, snapshot.component("base").installState)
        assertEquals("13", snapshot.component("base").version)
        assertEquals(ComponentCheckState.NOT_CHECKED, snapshot.component("base").checkState)
        assertEquals(ComponentInstallState.INSTALLED, snapshot.component("common_tools").installState)
        assertEquals(ComponentCheckState.NOT_CHECKED, snapshot.component("common_tools").checkState)
        assertEquals(LinuxPackageProfiles.PYTHON.revision, snapshot.component("python").revision)
        assertNull(snapshot.component("python").checkedAt)
        assertEquals(snapshot, EnvironmentCapabilityStore(stateDirectory).read(snapshot.key))
    }

    @Test
    fun invalidateMarksCheckStaleWithoutDeletingInstallFact() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "environment-state"))
        val key = store.resolveKey(LinuxDistribution.ALPINE, LinuxExecutionBackend.PROOT, "/rootfs")
        store.write(
            EnvironmentSnapshot(
                key,
                listOf(
                    ComponentCapability(
                        componentId = "common_tools",
                        revision = 5,
                        version = "profile-5",
                        installState = ComponentInstallState.INSTALLED,
                        checkState = ComponentCheckState.PASSED,
                        checkedAt = 77L,
                        checks = listOf(CapabilityCheck("common_tools.runtime", true, null, "common tools start")),
                    ),
                ),
                capturedAt = 77L,
            ),
        )

        val snapshot = store.invalidate(key, "common_tools", "INSTALLATION_CHANGED")

        assertEquals(ComponentInstallState.INSTALLED, snapshot.component("common_tools").installState)
        assertEquals(ComponentCheckState.STALE, snapshot.component("common_tools").checkState)
        assertEquals("INSTALLATION_CHANGED", snapshot.component("common_tools").reasonCode)
        assertNull(snapshot.component("common_tools").checkedAt)
    }

    @Test
    fun corruptSnapshotReturnsUnverifiedStateAndCanBeReplaced() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "environment-state"))
        val key = store.resolveKey(LinuxDistribution.DEBIAN, LinuxExecutionBackend.CHROOT, "/rootfs")
        store.recordFile(key).apply {
            parentFile?.mkdirs()
            writeText("{not-json")
        }

        val corrupted = store.read(key)
        assertTrue(corrupted.components.isEmpty())
        assertEquals("CAPABILITY_RECORD_CORRUPT", corrupted.recordIssue)
        assertFalse(corrupted.components.any { it.checkState == ComponentCheckState.PASSED })

        val replacement = corrupted.copy(components = listOf(
            ComponentCapability(
                componentId = "base",
                revision = 1,
                version = "debian",
                installState = ComponentInstallState.INSTALLED,
                checkState = ComponentCheckState.NOT_CHECKED,
            ),
        ), recordIssue = null)
        store.write(replacement)
        assertEquals(ComponentCheckState.NOT_CHECKED, store.read(key).component("base").checkState)
        assertNull(store.read(key).recordIssue)
    }

    @Test
    fun semanticallyInvalidPassedStateIsReadAsCorrupt() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "semantic-state"))
        val key = store.resolveKey(LinuxDistribution.DEBIAN, LinuxExecutionBackend.PROOT, "/data/user/0/app/files/terminal-user/proot/debian/rootfs")
        store.write(EnvironmentSnapshot(
            key,
            listOf(ComponentCapability(
                componentId = "base",
                revision = 1,
                version = "debian-13",
                installState = ComponentInstallState.INSTALLED,
                checkState = ComponentCheckState.NOT_CHECKED,
            )),
            capturedAt = 10L,
        ))
        val record = JSONObject(store.recordFile(key).readText())
        record.getJSONArray("components").getJSONObject(0).put("checkState", ComponentCheckState.PASSED.name)
        store.recordFile(key).writeText(record.toString())

        val snapshot = store.read(key)

        assertEquals(EnvironmentCapabilityStore.RECORD_CORRUPT, snapshot.recordIssue)
        assertTrue(snapshot.components.isEmpty())
    }

    @Test
    fun installationIdentityIsStablePerRootfsAndRotatesExplicitly() {
        val store = EnvironmentCapabilityStore(File(temporary.root, "environment-state"))
        val path = File(temporary.root, "debian/rootfs").path
        val first = store.resolveKey(LinuxDistribution.DEBIAN, LinuxExecutionBackend.PROOT, path)
        val second = store.resolveKey(LinuxDistribution.DEBIAN, LinuxExecutionBackend.PROOT, path)
        val otherPath = store.resolveKey(LinuxDistribution.DEBIAN, LinuxExecutionBackend.PROOT, "$path-copy")

        assertEquals(first.installationId, second.installationId)
        assertNotEquals(first.installationId, otherPath.installationId)
        assertNotEquals(first.installationId, store.rotateInstallation(first).installationId)
    }

    private fun EnvironmentSnapshot.component(id: String): ComponentCapability =
        requireNotNull(components.firstOrNull { it.componentId == id })
}
