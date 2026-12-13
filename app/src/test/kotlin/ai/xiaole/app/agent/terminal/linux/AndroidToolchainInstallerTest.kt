package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AndroidToolchainInstallerTest {
    @get:Rule val folder = TemporaryFolder()
    private val root by lazy { folder.newFolder("terminal-user", "proot", "debian", "rootfs") }
    private val store by lazy { EnvironmentCapabilityStore(root, LinuxDistribution.DEBIAN) }

    @Test fun stageVerifiedArchivesWhenProvided() = runBlocking {
        val directory = System.getenv("XIAOLE_TOOLCHAIN_FIXTURE")
        org.junit.Assume.assumeNotNull(directory)
        val files = AndroidToolchainManifest.artifacts(AndroidToolchainComponent.NATIVE).associate { artifact ->
            val archive = File(directory, artifact.fileName)
            assertTrue(artifact.id, VerifiedArtifactDownloader().verify(artifact, archive))
            artifact.id to archive
        }
        val output = Files.createTempDirectory(File(directory).toPath(), "staged-").toFile()
        AndroidToolchainInstaller.stageSdk(files, output)
        assertTrue(File(output, "sdk/build-tools/37.0.0/aapt2").canExecute())
        assertTrue(File(output, "sdk/cmdline-tools/24.0/bin/sdkmanager").canExecute())
        assertTrue(File(output, "sdk/ndk/${AndroidToolchainManifest.ndkVersion}/toolchains/llvm/prebuilt/linux-arm64/bin/clang++").canExecute())
        val hosts = File(output, "sdk/ndk/${AndroidToolchainManifest.ndkVersion}/toolchains/llvm/prebuilt")
        assertTrue(Files.isSameFile(File(hosts, "linux-arm64/bin/llvm-strip").toPath(), File(hosts, "linux-x86_64/bin/llvm-strip").toPath()))
        println("Staged SDK: $output")
    }

    @Test fun preflightRequiresConsentDependenciesAndSpaceBeforeDownloading() {
        val build = AndroidToolchainComponent.BUILD
        val native = AndroidToolchainComponent.NATIVE
        fun reason(component: AndroidToolchainComponent, accepted: Boolean, space: Long = Long.MAX_VALUE) =
            AndroidToolchainInstaller.blocker(store, component, accepted, "arm64-v8a", 4096, space)
        assertEquals("LICENSE_REQUIRED", reason(build, false))
        assertEquals("TOOLS_REQUIRED", reason(build, true))
        File(root, LinuxEnvironmentPaths.READY_MARKER).writeText("ok")
        File(root, AlpineEnvironmentPaths.COMMON_TOOLS_MARKER).writeText("toolset=1")
        assertEquals("BUILD_REQUIRED", reason(native, true))
        assertEquals("SPACE_REQUIRED", reason(build, true, 1))
        assertNull(reason(build, true))
    }

    @Test fun failedCheckAndCancellationLeavePreviousVersionActive() = runBlocking {
        val home = File(root, "opt/xiaole/android").apply { mkdirs() }
        val bin = File(root, "usr/local/bin").apply { mkdirs() }
        val previous = File(home, "versions/old").apply { mkdirs() }
        val current = File(home, "current")
        Files.createSymbolicLink(current.toPath(), File("versions/old").toPath())
        fun execute(script: String): Int = ProcessBuilder("sh", "-c", script).inheritIO().start().waitFor()
        for (exit in listOf(7, 130, 0)) {
            val version = "test-$exit"
            val staged = File(home, "versions/$version").apply { mkdirs() }
            File(staged, "xiaole-android.py").apply { writeText("#!/bin/sh\nexit $exit\n"); setExecutable(true) }
            val result = execute(AndroidToolchainInstaller.activation(version, false, home.path, bin.path))
            if (exit != 0) {
                assertNotEquals(0, result)
                assertEquals(previous, current.canonicalFile)
            } else {
                assertEquals(0, result)
                assertEquals(staged, current.canonicalFile)
                assertEquals(File(staged, "xiaole-android.py"), File(bin, "xiaole-android").canonicalFile)
            }
            assertTrue(previous.isDirectory)
        }
    }

    @Test fun installationFactsTrackCurrentVersionBackendAndNativeAvailability() {
        File(root, LinuxEnvironmentPaths.READY_MARKER).writeText("ok")
        val home = File(root, "opt/xiaole/android")
        val active = File(home, "versions/v1").apply { mkdirs() }
        Files.createSymbolicLink(File(home, "current").toPath(), File("versions/v1").toPath())
        val record = File(active, "android_build.ready")
        record.writeText("bundle=wrong\nbackend=proot\n")
        assertNotEquals("PASSED", store.read("android_build").state)
        record.writeText("bundle=${AndroidToolchainManifest.bundleId}\nbackend=proot\n")
        store.record("android_build", true, "ok")
        assertEquals("PASSED", store.read("android_build").state)
        assertEquals("ABSENT", store.read("android_native").state)
        record.writeText("bundle=${AndroidToolchainManifest.bundleId}\nbackend=chroot\n")
        assertNotEquals("PASSED", store.read("android_build").state)
    }
}
