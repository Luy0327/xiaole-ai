package ai.xiaole.app.agent.device

import org.junit.Assert.assertEquals
import org.junit.Test

class RootManagerBackendTest {
    @Test
    fun identifiesKnownManagersAndKeepsGenericSuAsUnknownBackend() {
        assertEquals(RootBackend.BAKASU, rootBackendFromPackages(setOf("com.resukisu.resukisu")))
        assertEquals(RootBackend.KERNELSU, rootBackendFromPackages(setOf("me.weishu.kernelsu")))
        assertEquals(RootBackend.APATCH, rootBackendFromPackages(setOf("me.bmax.apatch")))
        assertEquals(RootBackend.MAGISK, rootBackendFromPackages(setOf("com.topjohnwu.magisk")))
        assertEquals(RootBackend.UNKNOWN, rootBackendFromPackages(emptySet()))
    }
}
