package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import org.junit.Assert.*
import org.junit.Test

class AndroidToolchainManifestTest {
    @Test fun rejectsUnsupportedHostsAndUnverifiedNativePages() {
        val manifest = AndroidToolchainManifest
        val native = AndroidToolchainComponent.NATIVE
        assertFalse(manifest.supports(native, LinuxDistribution.ALPINE, "arm64-v8a", 4096))
        assertFalse(manifest.supports(native, LinuxDistribution.DEBIAN, "x86_64", 4096))
        assertFalse(manifest.supports(native, LinuxDistribution.DEBIAN, "arm64-v8a", 16384))
        assertTrue(manifest.supports(native, LinuxDistribution.DEBIAN, "arm64-v8a", 4096))
    }

    @Test fun nativeBundleIncludesBaseAndAllDownloadsArePinned() {
        val base = AndroidToolchainManifest.artifacts(AndroidToolchainComponent.BUILD)
        val native = AndroidToolchainManifest.artifacts(AndroidToolchainComponent.NATIVE)
        assertTrue(base.isNotEmpty())
        assertTrue(base.any { it.fileName == "commandlinetools-linux-17093898_latest.zip" })
        assertTrue(native.containsAll(base))
        assertEquals(687475634L, (native - base.toSet()).single().sizeBytes)
        assertEquals(native.size, native.distinctBy { it.fileName }.size)
        native.forEach {
            assertTrue(it.url.startsWith("https://"))
            assertTrue(it.sha256.matches(Regex("[a-f0-9]{64}")))
            assertTrue(it.sizeBytes > 0)
        }
    }
}
