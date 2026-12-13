package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ComponentPackageExecutionTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun debianRepairUsesCurrentSourceProtectionInsteadOfOldInstalledHelper() = checkRepair(LinuxDistribution.DEBIAN)
    @Test fun alpineRepairUsesCurrentSourceProtectionInsteadOfOldInstalledHelper() = checkRepair(LinuxDistribution.ALPINE)

    private fun checkRepair(distribution: LinuxDistribution) = runBlocking {
        val root = temporary.newFolder("rootfs")
        File(root, LinuxEnvironmentPaths.READY_MARKER).writeText("version=fixture\n")
        File(root, AlpineEnvironmentPaths.COMMON_TOOLS_MARKER).writeText("toolset=1\n")
        val commands = temporary.newFolder("commands")
        for (name in listOf("apt-get", "dpkg", "apk")) executable(File(commands, name), "exit 0")
        val sentinel = File(temporary.root, "old-helper-ran")
        val oldHelper = File(commands, "old-helper")
        executable(oldHelper, "printf invoked > '${sentinel.absolutePath}'; exit 0")
        val sources = temporary.newFile("sources").apply { writeText("# custom user's repository\nhttps://custom.invalid/mirror\n") }
        val before = sources.readText()
        val emptySources = temporary.newFolder("sources.list.d")
        var packageCalls = 0
        val installer = LinuxPackageProfileInstaller(
            RuntimeEnvironment.getApplication(), distribution, LinuxPackageProfiles.SSH, root.absolutePath,
            runCommand = { command, _, _, _ ->
                if ("install" !in command || command.startsWith("set -e\n")) InstallerCommandResult(0, "")
                else {
                    packageCalls++
                    val script = command.replace("/usr/local/bin/xiaole-apt", oldHelper.absolutePath)
                        .replace("/usr/local/bin/xiaole-apk", oldHelper.absolutePath)
                        .replace("/etc/apt/sources.list.d", emptySources.absolutePath)
                        .replace("/etc/apt/sources.list", sources.absolutePath)
                        .replace("/etc/apk/repositories", sources.absolutePath)
                    val builder = ProcessBuilder("sh", "-c", script).redirectErrorStream(true)
                    builder.environment()["PATH"] = "${commands.absolutePath}:${builder.environment()["PATH"]}"
                    val process = builder.start()
                    val output = process.inputStream.bufferedReader().readText()
                    InstallerCommandResult(process.waitFor(), output)
                }
            },
        )

        assertEquals(PackageProfileInstallResult.Installed, installer.install(EnvironmentInstallOperation.REPAIR))
        assertEquals(1, packageCalls)
        assertFalse("Repair must execute the current protected script, not the previously installed helper", sentinel.exists())
        assertEquals(before, sources.readText())
    }

    private fun executable(file: File, body: String) {
        file.writeText("#!/bin/sh\n$body\n")
        check(file.setExecutable(true))
    }
}
