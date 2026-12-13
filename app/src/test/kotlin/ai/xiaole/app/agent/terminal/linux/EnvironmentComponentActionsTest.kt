package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvironmentComponentActionsTest {
    private val key = EnvironmentKey(LinuxDistribution.DEBIAN, LinuxExecutionBackend.PROOT, "/app/terminal-user/proot/debian/rootfs", "install-a")
    private val actions = EnvironmentComponentActions()

    @Test
    fun oldMarkerOffersCheckAndRepairWithoutInventingANewVersion() {
        val snapshot = snapshot(component("base"), component("common_tools"), component("node"))
        assertEquals(setOf(EnvironmentComponentAction.CHECK, EnvironmentComponentAction.REPAIR), actions.availableActions(snapshot, "node"))
    }

    @Test
    fun pinnedVersionMismatchOffersUpdateOnlyAfterVersionIsKnown() {
        val snapshot = snapshot(component("base"), component("common_tools"), component("node", version = "1.0.0"))
        assertTrue(EnvironmentComponentAction.UPDATE in actions.availableActions(snapshot, "node"))
    }

    @Test
    fun runningTaskOffersOnlyCancelAndBlocksOtherComponents() {
        val snapshot = snapshot(component("base"), component("common_tools"), component("node"))
        val task = EnvironmentInstallTask("active", EnvironmentInstallRequest(key, "node", EnvironmentInstallOperation.REPAIR), "Node", EnvironmentInstallState.CONFIGURING, 0, null, null, null, 1, 2)
        assertEquals(setOf(EnvironmentComponentAction.CANCEL), actions.availableActions(snapshot, "node", task))
        assertTrue(actions.availableActions(snapshot, "ssh", task).isEmpty())
        assertTrue(actions.availableActions(snapshot.copy(key = key.copy(installationId = "other")), "node", task).isEmpty())
    }

    @Test
    fun missingDependenciesBlockInstallButStillAllowCheckingExistingComponent() {
        assertTrue(actions.availableActions(snapshot(component("base")), "node").isEmpty())
        assertEquals(setOf(EnvironmentComponentAction.CHECK), actions.availableActions(snapshot(component("node")), "node"))
    }

    @Test
    fun rootfsCannotBeReinstalledThroughComponentRepair() {
        assertEquals(setOf(EnvironmentComponentAction.CHECK), actions.availableActions(snapshot(component("base")), "base"))
    }

    @Test
    fun versionComparisonDoesNotOfferDowngradeAsUpdate() {
        val newer = snapshot(component("base"), component("common_tools"), component("node", version = "999.0.0"))
        assertFalse(EnvironmentComponentAction.UPDATE in actions.availableActions(newer, "node"))
    }

    @Test
    fun storageReportsKnownArchiveBytesAndUnknownExpandedSize() {
        val estimate = actions.storageEstimate(key.distribution, "node", listOf("arm64-v8a"))
        assertEquals(32_709_132L, estimate.downloadBytes)
        assertEquals(null, estimate.additionalBytes)
        assertTrue(estimate.measuredAt > 0)
        assertTrue(actions.storageEstimate(key.distribution, "apk_analysis", listOf("arm64-v8a")).downloadBytes > 90_000_000L)
    }

    @Test
    fun repairTargetsAFreshDirectoryWhileInstallKeepsPinnedVersionPath() {
        val first = managedVersionDirectory("node", "26.8.1", EnvironmentInstallOperation.REPAIR)
        val second = managedVersionDirectory("node", "26.8.1", EnvironmentInstallOperation.REPAIR)
        assertTrue(first.startsWith("/opt/xiaole/node/26.8.1-"))
        assertFalse(first == second)
        assertEquals("/opt/xiaole/node/26.8.1", managedVersionDirectory("node", "26.8.1", EnvironmentInstallOperation.INSTALL))
    }

    private fun component(id: String, version: String? = null) = ComponentCapability(
        id, 1, version, ComponentInstallState.INSTALLED, ComponentCheckState.NOT_CHECKED,
    )

    private fun snapshot(vararg components: ComponentCapability) = EnvironmentSnapshot(key, components.toList(), 1)
}
