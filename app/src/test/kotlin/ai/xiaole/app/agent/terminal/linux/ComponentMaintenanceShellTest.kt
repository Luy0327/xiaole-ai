package ai.xiaole.app.agent.terminal.linux

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ComponentMaintenanceShellTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun componentPackageCommandUsesCurrentScriptInsteadOfAnOldRootfsHelper() {
        val sources = temporary.newFile("old-environment-sources").apply { writeText("deb https://custom.invalid/debian trixie main\n") }
        val commands = temporary.newFolder("commands")
        executable(commands, "apt-get", "exit 0")
        executable(commands, "dpkg", "exit 0")
        val result = run(
            linuxComponentPackageInstallCommand(ai.xiaole.app.agent.terminal.LinuxDistribution.DEBIAN, listOf("libatomic1"))
                .replace("/etc/apt/sources.list", sources.absolutePath),
            commands,
        )
        assertEquals(result.second, 0, result.first)
        assertEquals("deb https://custom.invalid/debian trixie main\n", sources.readText())
        assertTrue(result.second, result.first == 0)
    }

    @Test
    fun candidateNpmAndNpxUseCandidateNodeBeforeActivation() {
        val version = temporary.newFolder("candidate node")
        val bin = File(version, "bin").apply { mkdirs() }
        executable(bin, "node", "printf 'v26.8.1\\n'")
        executable(bin, "npm", "[ \"\u0024(command -v node)\" = \"${bin.absolutePath}/node\" ] || exit 91\nnode --version")
        executable(bin, "npx", "[ \"\u0024(command -v node)\" = \"${bin.absolutePath}/node\" ] || exit 92\nnode --version")
        val commands = temporary.newFolder("commands")
        executable(commands, "node", "exit 93")

        val result = run(managedToolVerificationCommand(ManagedLinuxTool.NODE, version.absolutePath), commands)

        assertEquals(result.second, 0, result.first)
        assertEquals(listOf("v26.8.1", "v26.8.1", "v26.8.1"), result.second.trim().lines())
    }

    @Test
    fun apkWrapperUsesItsResolvedVersionInsteadOfCurrent() {
        val version = temporary.newFolder("version with space")
        val bin = File(version, "bin").apply { mkdirs() }
        File(version, "lib").mkdirs()
        val wrapper = File(bin, "apktool").apply {
            writeText(LinuxApkAnalysisInstaller.APKTOOL_WRAPPER)
            setExecutable(true)
        }
        val entry = File(temporary.root, "apktool")
        Files.createSymbolicLink(entry.toPath(), wrapper.toPath())
        val commands = temporary.newFolder("commands")
        executable(commands, "java", "printf '%s\\n' \"\u0024@\"")

        val result = run("\"${entry.absolutePath}\" --version", commands)

        assertEquals(result.second, 0, result.first)
        assertEquals(listOf("-jar", "${version.absolutePath}/lib/apktool.jar", "--version"), result.second.trim().lines())
    }

    @Test
    fun debianMaintenancePreservesCustomSourcesEvenWhenUpdateFails() {
        val sources = temporary.newFile("sources.list").apply {
            writeText("# user's mirror\ndeb https://custom.invalid/debian trixie main\n")
        }
        val before = sources.readBytes()
        val commands = temporary.newFolder("commands")
        executable(commands, "apt-get", "exit 1")
        executable(commands, "dpkg", "exit 0")
        val script = DebianEnvironmentInstaller.aptMirrorScript().replace("/etc/apt/sources.list", sources.absolutePath)

        val result = run(script + "\n", commands, "install", "libatomic1")

        assertEquals(1, result.first)
        assertEquals(before.toList(), sources.readBytes().toList())
    }

    @Test
    fun alpineMaintenancePreservesCustomRepositories() {
        val repositories = temporary.newFile("repositories").apply {
            writeText("https://custom.invalid/alpine/v3.24/main\n")
        }
        val before = repositories.readBytes()
        val commands = temporary.newFolder("commands")
        executable(commands, "apk", "exit 0")
        val script = AlpineEnvironmentInstaller.apkMirrorScript().replace("/etc/apk/repositories", repositories.absolutePath)

        val result = run(script, commands, "install", "openssh")

        assertEquals(result.second, 0, result.first)
        assertEquals(before.toList(), repositories.readBytes().toList())
    }

    private fun executable(directory: File, name: String, body: String) = File(directory, name).apply {
        writeText("#!/bin/sh\n$body\n")
        check(setExecutable(true))
    }

    private fun run(script: String, commands: File, vararg arguments: String): Pair<Int, String> {
        val builder = ProcessBuilder(listOf("sh", "-c", script, "maintenance-test") + arguments).redirectErrorStream(true)
        builder.environment()["PATH"] = "${commands.absolutePath}:${builder.environment()["PATH"]}"
        val process = builder.start()
        val output = process.inputStream.bufferedReader().readText()
        return process.waitFor() to output
    }
}
