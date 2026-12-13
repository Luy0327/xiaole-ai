package ai.xiaole.app.ui.state

import android.app.Application
import android.net.Uri
import ai.xiaole.app.agent.terminal.BuildArtifactReport
import ai.xiaole.app.agent.terminal.files.FileToolBackend
import ai.xiaole.app.agent.terminal.files.FileToolStat
import ai.xiaole.app.agent.terminal.files.FileToolKind
import ai.xiaole.app.agent.terminal.files.LocalFileToolBackend
import org.junit.Assert.assertArrayEquals
import ai.xiaole.app.agent.terminal.TerminalPrivateStorage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WorkspaceFileStoreTest {
    @Test fun documentProviderRevocationDiscardsCachedCopyAndAllowsRetry() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val workspace = TerminalPrivateStorage.workspace(context.filesDir).apply { mkdirs() }
        val store = WorkspaceFileStore(context)
        val source = File(workspace, "app.apk").apply { writeText("abc") }
        val uri = Uri.parse("content://fixture/document/export")
        val resolver = shadowOf(context.contentResolver)
        val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val other = File(context.cacheDir, "export-other.apk").apply { writeText("untouched") }
        resolver.registerOutputStream(uri, object : ByteArrayOutputStream() {
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                throw SecurityException("revoked")
            }
        })
        val failure = runCatching { store.exportFile(source.name, uri, sha, 3) }.exceptionOrNull()
        assertTrue(failure is SecurityException)
        assertEquals("untouched", other.readText())
        assertEquals(listOf(other), context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("export-") })
        val output = ByteArrayOutputStream()
        resolver.registerOutputStream(uri, output)
        store.exportFile(source.name, uri, sha, 3)
        assertArrayEquals(source.readBytes(), output.toByteArray())
    }

    @Test fun chrootWithoutAccessNeverFallsBackToSameNamedPrivateArtifact() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val workspace = TerminalPrivateStorage.workspace(context.filesDir).apply { mkdirs() }
        File(workspace, "app.apk").writeText("private")
        val target = File(context.cacheDir, "target.apk").apply { writeText("keep") }
        val store = WorkspaceFileStore(context, chroot = true) { error("backend opened without access") }
        val error = runCatching { store.exportFile("app.apk", Uri.fromFile(target)) }.exceptionOrNull()
        assertEquals("ROOT_REQUIRED", error?.message)
        assertEquals("keep", target.readText())
    }

    @Test fun mismatchedReportedSizeRejectsExportBeforeOpeningDestination() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val workspace = TerminalPrivateStorage.workspace(context.filesDir).apply { mkdirs() }
        File(workspace, "app.apk").writeText("abc")
        File(workspace, BuildArtifactReport.FILE_NAME).writeText("""{
            "jobId":"0123456789abcdef0123456789abcdef","outcome":"succeeded","exitCode":0,
            "artifacts":[{"path":"/workspace/app.apk","kind":"apk","size":999,
            "sha256":"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            "manifest":true,"targetAbis":[]}]}
        """.trimIndent())
        val store = WorkspaceFileStore(context)
        val artifact = store.buildReport().artifacts.single()
        val target = File(context.cacheDir, "target.apk").apply { writeText("keep") }
        val error = runCatching {
            store.exportFile(artifact.path, Uri.fromFile(target), artifact.sha256, artifact.size)
        }.exceptionOrNull()
        assertEquals("WORKSPACE_FILE_CHANGED", error?.message)
        assertEquals("keep", target.readText())
    }

    @Test fun realGradleReportExportsItsSignedNativeApkWhenProvided() = runBlocking {
        val directory = System.getenv("XIAOLE_EXPORT_FIXTURE")
        org.junit.Assume.assumeNotNull(directory)
        val fixture = File(requireNotNull(directory))
        val context = RuntimeEnvironment.getApplication()
        val workspace = TerminalPrivateStorage.workspace(context.filesDir).apply { mkdirs() }
        val name = BuildArtifactReport.FILE_NAME
        File(fixture, name).copyTo(File(workspace, name))
        val store = WorkspaceFileStore(context)
        val artifact = store.buildReport().artifacts.single()
        assertTrue(artifact.signatureVerified && artifact.alignmentVerified)
        assertEquals(listOf("arm64-v8a"), artifact.targetAbis)
        val apk = File(fixture, artifact.path)
        assertEquals(apk.length(), artifact.size)
        apk.copyTo(File(workspace, artifact.path))
        val destination = Files.createTempFile(fixture.toPath(), "exported-", ".apk").toFile()
        store.exportFile(artifact.path, Uri.fromFile(destination), artifact.sha256, artifact.size)
        assertArrayEquals(apk.readBytes(), destination.readBytes())
        println("Exported native APK: $destination")
    }

    @Test fun quotedPathExportsButLinkOutsideWorkspaceLeavesDestinationIntact() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val workspace = TerminalPrivateStorage.workspace(context.filesDir).apply { mkdirs() }
        val store = WorkspaceFileStore(context)
        val source = File(workspace, "工程 'A B'/构建.apk").apply { parentFile!!.mkdirs(); writeText("abc") }
        val target = File(context.cacheDir, "copy.apk")
        val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        store.exportFile(source.relativeTo(workspace).path, Uri.fromFile(target), sha, 3)
        assertEquals("abc", target.readText())
        Files.createSymbolicLink(File(workspace, "link.apk").toPath(), target.toPath())
        val failure = runCatching { store.exportFile("link.apk", Uri.fromFile(target), sha, 3) }.exceptionOrNull()
        assertEquals("WORKSPACE_PATH_OUTSIDE_ROOT", failure?.message)
        assertEquals("abc", target.readText())
    }

    @Test fun verifiedExportRejectsChangedContentBeforeOpeningDestination() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val workspace = TerminalPrivateStorage.workspace(context.filesDir).apply { mkdirs() }
        val source = File(workspace, "example.apk").apply { writeText("abc") }
        val destination = File(context.cacheDir, "for-export.apk")
        val store = WorkspaceFileStore(context)
        val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        store.exportFile(source.name, Uri.fromFile(destination), sha, 3)
        assertEquals("abc", destination.readText())
        source.writeText("abd")
        val failure = runCatching { store.exportFile(source.name, Uri.fromFile(destination), sha, 3) }.exceptionOrNull()
        assertEquals("WORKSPACE_FILE_CHANGED", failure?.message)
        assertEquals("abc", destination.readText())
    }
    @Test
    fun exportUsesThePrivilegedBackendForAnAppUnreadableArtifact() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val bytes = ByteArray(70_000) { (it % 256).toByte() }
        var reads = 0
        val store = WorkspaceFileStore(context) { root ->
            object : FileToolBackend by LocalFileToolBackend(root) {
                override val identity = "root"
                override fun stat(path: String) = FileToolStat(path, "root.bin", FileToolKind.FILE, bytes.size.toLong(), "revision")
                override fun readBytes(path: String, offset: Long, limit: Int): ByteArray {
                    reads++
                    return bytes.copyOfRange(offset.toInt(), minOf(bytes.size, offset.toInt() + limit))
                }
            }
        }
        val destination = File(context.cacheDir, "export.bin")
        store.exportFile("root.bin", Uri.fromFile(destination))
        assertArrayEquals(bytes, destination.readBytes())
        assertTrue(reads > 1)
    }

    @Test
    fun freshWorkspaceCanBeListedWithoutRuntimeInitialization() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val store = WorkspaceFileStore(context)

        assertTrue(store.list("").isEmpty())
        assertTrue(TerminalPrivateStorage.workspace(context.filesDir).isDirectory)
    }

    @Test
    fun existingWorkspaceFilesRemainVisible() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val legacy = File(context.filesDir, "terminal/workspace").apply { mkdirs() }
        File(legacy, "saved.txt").writeText("saved")

        val entries = WorkspaceFileStore(context).list("")

        assertEquals(listOf("saved.txt"), entries.map { it.path })
        assertEquals("saved", File(legacy, "saved.txt").readText())
    }
}
