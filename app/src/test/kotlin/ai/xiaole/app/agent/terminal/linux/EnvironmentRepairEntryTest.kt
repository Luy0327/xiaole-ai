package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment

@RunWith(ArchiveDependencyTestRunner::class)
class EnvironmentRepairEntryTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun newNodeVersionUsesStableGlobalPrefixWithoutChangingUserConfigOrOldVersion() = runBlocking {
        val root = temporary.newFolder("node-rootfs")
        val old = File(root, "opt/xiaole/node/old/lib/node_modules/keep").apply { mkdirs() }
        File(old, "package.json").writeText("user package")
        val userConfig = File(root, "root/.npmrc").apply { parentFile!!.mkdirs(); writeText("prefix=/user/chosen\n") }
        val archive = temporary.newFile("node.tar.xz")
        val source = temporary.newFolder("archive-source")
        for ((path, content) in listOf("bin/node" to "node", "lib/node_modules/npm/npmrc" to "registry=https://registry.npmjs.org/\n")) {
            File(source, "node-fixture/$path").apply { parentFile!!.mkdirs(); writeText(content) }
        }
        val tar = ProcessBuilder("tar", "-cJf", archive.absolutePath, "-C", source.absolutePath, "node-fixture").redirectErrorStream(true).start()
        val tarOutput = tar.inputStream.bufferedReader().readText()
        assertEquals(tarOutput, 0, tar.waitFor())
        val artifact = requireNotNull(PinnedLinuxToolArtifacts.artifactFor(ManagedLinuxTool.NODE, LinuxDistribution.DEBIAN, listOf("arm64-v8a")))
        val installer = PinnedLinuxToolInstaller(RuntimeEnvironment.getApplication())
        val prepare = installer.javaClass.getDeclaredMethod("prepareRootlessVersion", ManagedLinuxTool::class.java, VerifiedArtifact::class.java,
            File::class.java, File::class.java, File::class.java, kotlin.coroutines.Continuation::class.java).apply { isAccessible = true }
        val target = File(root, "opt/xiaole/node/new")
        val prepared = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Boolean> { continuation ->
            prepare.invoke(installer, ManagedLinuxTool.NODE, artifact, archive, target, root, continuation)
        }

        assertTrue(prepared)
        assertEquals(listOf("registry=https://registry.npmjs.org/", "prefix=/usr/local"), File(target, "lib/node_modules/npm/npmrc").readLines().filter(String::isNotBlank))
        assertEquals("prefix=/user/chosen\n", userConfig.readText())
        assertEquals("user package", File(old, "package.json").readText())
    }

    @Test
    fun systemDependenciesAreInstalledBeforeManagedToolPreflight() = runBlocking {
        val root = temporary.newFolder("dependencies")
        File(root, LinuxEnvironmentPaths.READY_MARKER).writeText("version=13\n")
        File(root, AlpineEnvironmentPaths.COMMON_TOOLS_MARKER).writeText("toolset=1\n")
        var dependenciesReady = false
        var preflightRan = false
        val installer = LinuxPackageProfileInstaller(
            RuntimeEnvironment.getApplication(), LinuxDistribution.DEBIAN, LinuxPackageProfiles.NODE, root.absolutePath,
            runCommand = { command, _, _, _ ->
                if (!command.startsWith("set -e\n") && "libatomic1" in command) dependenciesReady = true
                InstallerCommandResult(0, "")
            },
            installTool = { _, _, _, _, _, _, _ ->
                preflightRan = true
                dependenciesReady
            },
        )

        assertEquals(PackageProfileInstallResult.Installed, installer.install())
        assertTrue(preflightRan)
    }

    @Test
    fun managedToolActivationIsReportedBeforeTransactionAndKeptUntilSetupCompletes() = runBlocking {
        val root = temporary.newFolder("activation-progress")
        File(root, LinuxEnvironmentPaths.READY_MARKER).writeText("version=13\n")
        File(root, AlpineEnvironmentPaths.COMMON_TOOLS_MARKER).writeText("toolset=1\n")
        val states = mutableListOf<String>()
        val installer = LinuxPackageProfileInstaller(
            RuntimeEnvironment.getApplication(), LinuxDistribution.DEBIAN, LinuxPackageProfiles.NODE, root.absolutePath,
            runCommand = { command, _, _, _ ->
                if (command.startsWith("set -e\n")) {
                    assertEquals("ACTIVATING", states.last())
                }
                InstallerCommandResult(0, "")
            },
            installTool = { _, _, _, _, _, beforeActivation, progress ->
                progress(0, 100)
                progress(100, 100)
                beforeActivation()
                assertEquals("Activation must be persisted before switching current", "ACTIVATING", states.last())
                true
            },
        )

        assertEquals(PackageProfileInstallResult.Installed, installer.install { states += it.stage.name })
        assertEquals("COMPLETE", states.last())
    }

    @Test
    fun profileRepairBypassesReadyMarkerWithoutDeletingIt() = runBlocking {
        val root = temporary.newFolder("rootfs")
        val profile = LinuxPackageProfiles.NODE
        val marker = File(root, profile.markerName).apply { writeText("profile=${profile.revision}\n") }
        val installer = LinuxPackageProfileInstaller(RuntimeEnvironment.getApplication(), LinuxDistribution.DEBIAN, profile, root.absolutePath)

        assertEquals(PackageProfileInstallResult.AlreadyReady, installer.install())
        assertEquals(PackageProfileInstallResult.EnvironmentNotReady, installer.install(operation = EnvironmentInstallOperation.REPAIR))
        assertEquals("profile=${profile.revision}\n", marker.readText())
    }

    @Test
    fun apkRepairChecksDependenciesEvenWhenOldMarkerClaimsReady() = runBlocking {
        val root = temporary.newFolder("rootfs")
        val marker = File(root, AlpineEnvironmentPaths.APK_ANALYSIS_MARKER).apply { writeText("profile=${AlpineEnvironmentPaths.APK_ANALYSIS_REVISION}\n") }
        val installer = LinuxApkAnalysisInstaller(RuntimeEnvironment.getApplication(), LinuxDistribution.DEBIAN, rootfsPathOverride = root.absolutePath)

        assertEquals(ApkAnalysisInstallResult.AlreadyReady, installer.install())
        assertEquals(ApkAnalysisInstallResult.EnvironmentNotReady, installer.install(operation = EnvironmentInstallOperation.REPAIR))
        assertTrue(marker.isFile)
    }

    @Test
    fun stagingCopyFailureDoesNotPublishAnIncompleteImmutableVersion() = runBlocking {
        val root = File(temporary.root, "terminal-user/proot/debian/rootfs").apply { mkdirs() }
        val staging = temporary.newFolder("staging")
        File(staging, "lib").mkdirs()
        File(staging, "lib/apktool.jar").writeText("partial archive")
        val installer = LinuxApkAnalysisInstaller(RuntimeEnvironment.getApplication(), LinuxDistribution.DEBIAN, rootfsPathOverride = root.absolutePath)
        val method = installer.javaClass.declaredMethods.single { it.name == "prepareVersionDirectory" }.apply { isAccessible = true }
        val candidate = "/opt/xiaole/apk-analysis/test-version"
        val result = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Boolean> { continuation ->
            method.invoke(installer, root, staging, candidate, continuation)
        }
        assertEquals(false, result)
        assertEquals(false, File(root, candidate.removePrefix("/")).exists())
    }

    @Test
    fun repairPreparesFreshVersionWithoutMutatingAnExistingVersion() = runBlocking {
        val root = File(temporary.root, "terminal-user/proot/debian/rootfs").apply { mkdirs() }
        val existing = File(root, "opt/xiaole/apk-analysis/test-version").apply { mkdirs() }
        File(existing, "keep.txt").writeText("running build uses this version")
        val staging = temporary.newFolder("staging")
        for (path in listOf("jadx/bin/jadx", "bin/java", "bin/apktool", "bin/smali", "bin/baksmali")) {
            File(staging, path).apply { parentFile!!.mkdirs(); writeText("#!/bin/sh\nexit 0\n") }
        }
        val installer = LinuxApkAnalysisInstaller(RuntimeEnvironment.getApplication(), LinuxDistribution.DEBIAN, rootfsPathOverride = root.absolutePath)
        val method = installer.javaClass.declaredMethods.single { it.name == "prepareVersionDirectory" }.apply { isAccessible = true }
        val candidate = "/opt/xiaole/apk-analysis/test-version-repair"
        val result = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Boolean> { continuation ->
            method.invoke(installer, root, staging, candidate, continuation)
        }
        assertTrue(result)
        assertEquals("running build uses this version", File(existing, "keep.txt").readText())
        assertTrue(File(root, "opt/xiaole/apk-analysis/test-version-repair/bin/apktool").canExecute())
    }
}
