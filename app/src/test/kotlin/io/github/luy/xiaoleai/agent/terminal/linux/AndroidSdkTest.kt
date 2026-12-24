package io.github.luy.xiaoleai.agent.terminal.linux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AndroidSdkTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun projectInsideWorkspaceMapsToLinuxWorkspace() {
        assertEquals(
            "/workspace/demo",
            AndroidSdk.linuxProjectPath("/data/app/files/workspace/demo", "/data/app/files/workspace", false),
        )
        assertEquals(
            "/workspace",
            AndroidSdk.linuxProjectPath("/data/app/files/workspace/", "/data/app/files/workspace", false),
        )
    }

    @Test
    fun sharedStorageOnlyMapsWhenMounted() {
        assertEquals(
            "/storage/emulated/0/AndroidIDEProjects/demo",
            AndroidSdk.linuxProjectPath("/sdcard/AndroidIDEProjects/demo", "/data/app/files/workspace", true),
        )
        assertNull(AndroidSdk.linuxProjectPath("/sdcard/AndroidIDEProjects/demo", "/data/app/files/workspace", false))
        assertNull(AndroidSdk.linuxProjectPath("/data/user/0/other", "/data/app/files/workspace", true))
        assertNull(AndroidSdk.linuxProjectPath("/data/app/files/workspace-other", "/data/app/files/workspace", true))
    }

    @Test
    fun gradleTaskRejectsShellCharacters() {
        assertEquals(":app:assembleDebug", AndroidSdk.gradleTask(" :app:assembleDebug "))
        assertNull(AndroidSdk.gradleTask("assembleDebug; rm -rf /"))
        assertNull(AndroidSdk.gradleTask(""))
    }

    @Test
    fun gradleArgsSplitsOnWhitespaceAndRejectsControlCharacters() {
        assertEquals(listOf("--stacktrace", "-Pfoo=bar"), AndroidSdk.gradleArgs(" --stacktrace  -Pfoo=bar "))
        assertEquals(emptyList<String>(), AndroidSdk.gradleArgs(""))
        assertNull(AndroidSdk.gradleArgs("ok\u0007bad"))
    }

    @Test
    fun buildCommandPinsSdkJdkAndProjectDirectory() {
        val command = AndroidSdk.buildCommand("/workspace/demo", "assembleDebug", listOf("--stacktrace"))
        assertTrue(command.startsWith("cd '/workspace/demo' || exit 1; "))
        assertTrue(command.contains("ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk"))
        assertTrue(command.contains("ls -d /usr/lib/jvm/java-21*"))
        assertTrue(command.contains("export JAVA_HOME=\"\$eta_java_home\""))
        assertTrue(command.contains("sh ./gradlew '--no-daemon' 'assembleDebug' '--stacktrace'"))
    }

    @Test
    fun buildCommandFallsBackToBundledGradleWithoutWrapper() {
        val command = AndroidSdk.buildCommand("/workspace/demo", "assembleDebug", emptyList(), useWrapper = false)
        assertTrue(command.contains("'/opt/gradle/gradle-8.14.3/bin/gradle' '--no-daemon' 'assembleDebug'"))
        assertFalse(command.contains("./gradlew"))
    }

    @Test
    fun gradlePresentLooksForBundledDistribution() {
        val rootfs = temporary.newFolder("gradle-rootfs")
        assertFalse(AndroidSdk.gradlePresent(rootfs))
        val gradle = File(rootfs, "opt/gradle/gradle-8.14.3/bin/gradle").apply {
            parentFile?.mkdirs()
            writeText("gradle")
        }
        assertTrue(gradle.isFile)
        assertTrue(AndroidSdk.gradlePresent(rootfs))
    }

    @Test
    fun sdkPackagesValidateAndBuildInstallCommand() {
        assertEquals(
            listOf("platforms;android-37.2", "build-tools;37.0.0"),
            AndroidSdk.sdkPackages(" platforms;android-37.2  build-tools;37.0.0 "),
        )
        assertNull(AndroidSdk.sdkPackages(""))
        assertNull(AndroidSdk.sdkPackages("platforms;android-37.2;rm -rf /"))
        assertNull(AndroidSdk.sdkPackages("one two three four five six seven eight nine"))
        val command = AndroidSdk.sdkInstallCommand(listOf("platforms;android-37.2", "build-tools;37.0.0"))
        assertTrue(
            command.contains(
                "/opt/android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=/opt/android-sdk " +
                    "'platforms;android-37.2' 'build-tools;37.0.0'",
            ),
        )
    }

    @Test
    fun installedPlatformsAndBuildToolsListDirectories() {
        val rootfs = temporary.newFolder("installed-rootfs")
        File(rootfs, "opt/android-sdk/platforms/android-36").mkdirs()
        File(rootfs, "opt/android-sdk/platforms/.tmp").mkdirs()
        File(rootfs, "opt/android-sdk/platforms/android-37.2").mkdirs()
        File(rootfs, "opt/android-sdk/build-tools/36.0.0").mkdirs()
        File(rootfs, "opt/android-sdk/build-tools/37.0.0").mkdirs()
        val tmpFile = File(rootfs, "opt/android-sdk/platforms/android-99")
        assertEquals(listOf("android-36", "android-37.2"), AndroidSdk.installedPlatforms(rootfs))
        // 同名普通文件不算平台目录。
        tmpFile.writeText("x")
        assertEquals(listOf("android-36", "android-37.2"), AndroidSdk.installedPlatforms(rootfs))
        assertEquals(listOf("36.0.0", "37.0.0"), AndroidSdk.installedBuildTools(rootfs))
    }

    @Test
    fun missingComponentsDetectPartialSdk() {
        val rootfs = temporary.newFolder("rootfs")
        val sdk = AndroidSdk.rootDir(rootfs)
        File(sdk, "platform-tools").mkdirs()
        File(sdk, "platform-tools/adb").writeText("adb")
        assertFalse(AndroidSdk.installed(rootfs))
        AndroidSdk.REQUIRED_COMPONENTS.forEach { component ->
            val file = File(sdk, component)
            file.parentFile?.mkdirs()
            file.writeText("ok")
        }
        assertTrue(AndroidSdk.installed(rootfs))
        assertEquals(emptyList<String>(), AndroidSdk.missingComponents(rootfs))
    }

    @Test
    fun javaPresentFindsJdk21Directory() {
        val rootfs = temporary.newFolder("java-rootfs")
        assertFalse(AndroidSdk.javaPresent(rootfs))
        val bin = File(rootfs, "usr/lib/jvm/java-21-openjdk-arm64/bin").apply { mkdirs() }
        File(bin, "java").writeText("java")
        assertTrue(AndroidSdk.javaPresent(rootfs))
    }

    @Test
    fun findApksListsOnlyBuildOutputsNewestFirst() {
        val project = temporary.newFolder("project")
        val first = File(project, "app/build/outputs/apk/debug/app-debug.apk").apply {
            parentFile?.mkdirs()
            writeText("old")
            setLastModified(1_000)
        }
        val second = File(project, "app/build/outputs/apk/release/app-release-unsigned.apk").apply {
            parentFile?.mkdirs()
            writeText("new")
            setLastModified(2_000)
        }
        // 中间产物与隐藏目录里的 APK 不应出现在结果中。
        File(project, "app/build/intermediates/apk/debug/fake.apk").apply {
            parentFile?.mkdirs()
            writeText("fake")
        }
        File(project, ".cache/build/outputs/apk/debug/hidden.apk").apply {
            parentFile?.mkdirs()
            writeText("hidden")
        }
        val apks = AndroidSdk.findApks(project)
        assertEquals(listOf(second.absolutePath, first.absolutePath), apks.map { it.path })
    }
}
