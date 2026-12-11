package ai.xiaole.app.agent.plugin.dsh

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DshPluginRuntimeFactoryTest {
    @Test
    fun runtimePathsStayInsideWorkspaceAndUseStableGuestHome() {
        val workspace = File("/data/user/0/example/files/workspace")

        val hostHome = DshPluginRuntimePaths.hostHome(workspace)
        val guestHome = DshPluginRuntimePaths.GUEST_HOME
        val guestProfile = DshPluginRuntimePaths.guestProfile("web")

        assertEquals(File(workspace, ".xiaole-dsh"), hostHome)
        assertEquals("/workspace/.xiaole-dsh", guestHome)
        assertEquals("/workspace/.xiaole-dsh/profiles/web", guestProfile)
        assertTrue(guestProfile.startsWith(guestHome))
    }
}
