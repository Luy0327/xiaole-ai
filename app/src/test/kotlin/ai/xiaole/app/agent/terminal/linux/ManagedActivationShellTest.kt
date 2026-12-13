package ai.xiaole.app.agent.terminal.linux

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ManagedActivationShellTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun switchingExistingCurrentSymlinkReplacesLinkAndLeavesOldVersionUntouched() {
        val root = temporary.newFolder("guest")
        val old = File(root, "opt/xiaole/node/v1").apply { mkdirs() }
        val next = File(root, "opt/xiaole/node/v2").apply { mkdirs() }
        File(root, "usr/local/bin").mkdirs()
        val current = File(old.parentFile, "current")
        Files.createSymbolicLink(current.toPath(), old.toPath())

        val result = runCommand(root, "node", "/opt/xiaole/node/current", "/opt/xiaole/node/v2")

        assertEquals(result.second, 0, result.first)
        assertEquals(next.canonicalPath, current.canonicalPath)
        assertTrue(old.isDirectory)
        assertFalse(File(old, "current.next").exists())
    }

    @Test
    fun unownedUvWrapperIsPreservedAndPreventsCurrentSwitch() {
        val root = temporary.newFolder("guest")
        val old = File(root, "opt/xiaole/uv/v1").apply { mkdirs() }
        File(root, "opt/xiaole/uv/v2").mkdirs()
        val wrapper = File(root, "usr/local/bin/uv").apply { parentFile!!.mkdirs(); writeText("user wrapper\n") }
        val current = File(old.parentFile, "current")
        Files.createSymbolicLink(current.toPath(), old.toPath())

        val result = runCommand(root, "uv", "/opt/xiaole/uv/current", "/opt/xiaole/uv/v2")

        assertTrue(result.second, result.first != 0)
        assertEquals("user wrapper\n", wrapper.readText())
        assertEquals(old.canonicalPath, current.canonicalPath)
    }

    @Test
    fun ownedNpmSymlinkCanBeReboundEvenWhenItsExecutableResolvesThroughLib() {
        val root = temporary.newFolder("guest")
        val old = File(root, "opt/xiaole/node/v1").apply { mkdirs() }
        File(root, "opt/xiaole/node/v2").mkdirs()
        val npmCli = File(old, "lib/node_modules/npm/bin/npm-cli.js").apply { parentFile!!.mkdirs(); writeText("old npm") }
        val npm = File(old, "bin/npm").apply { parentFile!!.mkdirs() }
        Files.createSymbolicLink(npm.toPath(), npmCli.toPath())
        val binding = File(root, "usr/local/bin/npm").apply { parentFile!!.mkdirs() }
        Files.createSymbolicLink(binding.toPath(), npm.toPath())
        val current = File(old.parentFile, "current")
        Files.createSymbolicLink(current.toPath(), old.toPath())

        val result = runCommand(root, "node", "/opt/xiaole/node/current", "/opt/xiaole/node/v2")

        assertEquals(result.second, 0, result.first)
        assertEquals("../../../opt/xiaole/node/current/bin/npm", Files.readSymbolicLink(binding.toPath()).toString())
        assertEquals("old npm", npmCli.readText())
    }

    @Test
    fun guestActivationWorksWithStandardLinuxUtilitiesWithoutAndroidBusybox() {
        val root = temporary.newFolder("guest")
        File(root, "opt/xiaole/node/v2").mkdirs()
        File(root, "usr/local/bin").mkdirs()
        val result = runCommand(root, "node", "/opt/xiaole/node/current", "/opt/xiaole/node/v2", provideBusybox = false)

        assertEquals(result.second, 0, result.first)
        assertEquals(File(root, "opt/xiaole/node/v2").canonicalPath, File(root, "opt/xiaole/node/current").canonicalPath)
    }

    @Test
    fun restorationReplacesCurrentSymlinkWithoutWritingIntoFailedVersion() {
        val root = temporary.newFolder("guest")
        val old = File(root, "opt/xiaole/node/v1").apply { mkdirs() }
        val next = File(root, "opt/xiaole/node/v2").apply { mkdirs() }
        File(root, "usr/local/bin").mkdirs()
        val current = File(old.parentFile, "current")
        Files.createSymbolicLink(current.toPath(), next.toPath())
        val result = runCommand(root, "node", "/opt/xiaole/node/current", "/opt/xiaole/node/v1", restore = true)

        assertEquals(result.second, 0, result.first)
        assertEquals(old.canonicalPath, current.canonicalPath)
        assertTrue(next.listFiles()!!.isEmpty())
    }

    @Test
    fun firstInstallRollbackRestoresBindingsThatExistedBeforeActivation() {
        val root = temporary.newFolder("guest")
        val version = File(root, "opt/xiaole/uv/v2").apply { mkdirs() }
        File(version, "uv").writeText("binary")
        val bin = File(root, "usr/local/bin").apply { mkdirs() }
        val userWrapper = File(bin, "uv").apply { writeText("user executable\n") }

        val result = runCommand(root, "uv", "/opt/xiaole/uv/current", "/opt/xiaole/uv/v2")
        assertTrue(result.second, result.first != 0)
        assertEquals("user executable\n", userWrapper.readText())
        assertFalse(File(version.parentFile, "current").exists())
    }

    @Test
    fun inspectionRecognizesLegacyCurrentDirectoryForRollback() {
        val root = temporary.newFolder("guest")
        File(root, "opt/xiaole/apk-analysis/current").mkdirs()
        val result = runCommand(root, "apk-analysis", "/opt/xiaole/apk-analysis/current", "", inspect = true)

        assertEquals(result.second, 0, result.first)
        assertEquals("__XIAOLE_LEGACY_DIRECTORY__", result.second.trim())
    }

    private fun runCommand(root: File, component: String, current: String, version: String, provideBusybox: Boolean = true, restore: Boolean = false, inspect: Boolean = false): Pair<Int, String> {
        val companion = ManagedComponentActivation.Companion
        val method = if (inspect) companion.javaClass.getDeclaredMethod("inspectionCommand", String::class.java, String::class.java)
            else companion.javaClass.getDeclaredMethod(if (restore) "restorationCommand" else "activationCommand", String::class.java, String::class.java, String::class.java)
        method.apply { isAccessible = true }
        val command = if (inspect) method.invoke(companion, component, current) else method.invoke(companion, component, current, version)
        val script = (command as String)
            .replace("/opt/xiaole", "${root.absolutePath}/opt/xiaole")
            .replace("/usr/local/bin", "${root.absolutePath}/usr/local/bin")
            .replace("../../..${root.absolutePath}/opt/xiaole", "../../../opt/xiaole")
        val executables = File(temporary.root, "executables").apply { mkdirs() }
        File(executables, "busybox").apply {
            writeText(if (provideBusybox) "#!/bin/sh\nexec \"\u0024@\"\n" else "#!/bin/sh\nexit 127\n")
            setExecutable(true)
        }
        val builder = ProcessBuilder("sh", "-c", script).redirectErrorStream(true)
        builder.environment()["PATH"] = "${executables.absolutePath}:${builder.environment()["PATH"]}"
        val process = builder.start()
        val output = process.inputStream.bufferedReader().readText()
        return process.waitFor() to output
    }
}
