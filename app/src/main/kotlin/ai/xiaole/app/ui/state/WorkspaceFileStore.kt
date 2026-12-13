package ai.xiaole.app.ui.state

import android.content.Context
import android.net.Uri
import ai.xiaole.app.agent.device.AgentFileReferenceGateway
import ai.xiaole.app.agent.device.RootAccess
import ai.xiaole.app.agent.terminal.BuildArtifactReport
import ai.xiaole.app.agent.terminal.files.FileToolBackend
import ai.xiaole.app.agent.terminal.files.FileToolKind
import ai.xiaole.app.agent.terminal.files.LocalFileToolBackend
import ai.xiaole.app.agent.terminal.files.ShellFileToolBackend
import ai.xiaole.app.agent.terminal.ShellProcessSupervisor
import ai.xiaole.app.agent.terminal.TerminalPrivateStorage
import ai.xiaole.app.agent.terminal.TerminalRuntime
import ai.xiaole.app.agent.terminal.runOneShotShell
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class WorkspaceEntry(val path: String, val name: String, val directory: Boolean, val size: Long)

internal class WorkspaceFileStore(
    context: Context,
    private val chroot: Boolean = false,
    private val backendFor: (File) -> FileToolBackend = ::workspaceBackend,
) {
    private val appContext = context.applicationContext
    private val root = if (chroot) File(TerminalRuntime.ROOT_WORKSPACE_PATH) else TerminalPrivateStorage.workspace(appContext.filesDir).canonicalFile

    private fun backend(): FileToolBackend {
        check(!chroot || RootAccess.isGranted) { "ROOT_REQUIRED" }
        return backendFor(root).also { check(!chroot || it.identity == "root") { "ROOT_REQUIRED" } }
    }

    suspend fun list(path: String): List<WorkspaceEntry> = withContext(Dispatchers.IO) {
        if (!chroot && !root.mkdirs() && !root.isDirectory) throw java.io.IOException("WORKSPACE_DIRECTORY_UNAVAILABLE")
        val backend = backend()
        val directory = resolve(backend, path)
        val entries = mutableListOf<WorkspaceEntry>()
        var offset = 0
        var revision: String? = null
        do {
            ensureActive()
            val page = backend.list(directory, offset, 200, revision)
            revision = page.revision
            page.entries.forEach { entry ->
                val target = if (entry.kind == FileToolKind.SYMLINK) backend.stat(backend.resolve(entry.path)) else entry
                if (File(target.path).toPath().startsWith(root.toPath()) && target.kind in setOf(FileToolKind.FILE, FileToolKind.DIRECTORY)) {
                    entries += WorkspaceEntry(File(entry.path).relativeTo(root).path, entry.name,
                        target.kind == FileToolKind.DIRECTORY, target.sizeBytes)
                }
            }
            if (!page.hasMore) break
            check(page.nextOffset > offset) { "WORKSPACE_INVALID_PAGE" }
            offset = page.nextOffset
        } while (true)
        entries.sortedWith(compareByDescending<WorkspaceEntry> { it.directory }.thenBy { it.name.lowercase() })
    }

    suspend fun importFile(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        AgentFileReferenceGateway.importDocumentUri(appContext, uri) is AgentFileReferenceGateway.Resolution.Success
    }

    suspend fun buildReport(): BuildArtifactReport = withContext(Dispatchers.IO) {
        val backend = backend()
        val source = resolve(backend, BuildArtifactReport.FILE_NAME)
        val stat = backend.stat(source)
        require(stat.kind == FileToolKind.FILE && stat.sizeBytes in 1..BuildArtifactReport.MAX_BYTES.toLong())
        val data = java.io.ByteArrayOutputStream()
        while (data.size() < stat.sizeBytes) {
            ensureActive()
            val bytes = backend.readBytes(source, data.size().toLong(), minOf(16384, stat.sizeBytes.toInt() - data.size()))
            check(bytes.isNotEmpty()) { "WORKSPACE_FILE_CHANGED" }
            data.write(bytes)
        }
        check(backend.stat(source).revision == stat.revision) { "WORKSPACE_FILE_CHANGED" }
        BuildArtifactReport.parse(data.toString("UTF-8"))
    }

    suspend fun exportFile(
        path: String,
        destination: Uri,
        expectedSha256: String? = null,
        expectedSize: Long? = null,
    ) = withContext(Dispatchers.IO) {
        require((expectedSha256 == null) == (expectedSize == null))
        val backend = backend()
        val source = resolve(backend, path)
        val stat = backend.stat(source)
        check(stat.kind == FileToolKind.FILE) { "WORKSPACE_NOT_FILE" }
        check(expectedSize == null || stat.sizeBytes == expectedSize) { "WORKSPACE_FILE_CHANGED" }
        fun openDestination() = appContext.contentResolver.openOutputStream(destination, "wt")
            ?: throw java.io.IOException("EXPORT_UNAVAILABLE")
        suspend fun copySource(output: java.io.OutputStream) {
            val file = File(source)
            if (!chroot && file.canRead()) {
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            } else {
                var offset = 0L
                while (offset < stat.sizeBytes) {
                    ensureActive()
                    check(!chroot || RootAccess.isGranted) { "ROOT_REQUIRED" }
                    val bytes = backend.readBytes(source, offset, minOf(stat.sizeBytes - offset, 16L * 1024).toInt())
                    check(bytes.isNotEmpty()) { "WORKSPACE_FILE_CHANGED" }
                    output.write(bytes)
                    offset += bytes.size
                }
            }
            check(!chroot || RootAccess.isGranted) { "ROOT_REQUIRED" }
            check(resolve(backend, path) == source && backend.stat(source).revision == stat.revision) { "WORKSPACE_FILE_CHANGED" }
        }
        if (expectedSha256 == null) {
            openDestination().use { copySource(it) }
        } else {
            val staged = File.createTempFile("export-", ".apk", appContext.cacheDir)
            try {
                val hash = MessageDigest.getInstance("SHA-256")
                java.security.DigestOutputStream(staged.outputStream(), hash).use { copySource(it) }
                val digest = hash.digest().joinToString("") { "%02x".format(it) }
                check(digest == expectedSha256 && staged.length() == stat.sizeBytes) { "WORKSPACE_FILE_CHANGED" }
                ensureActive()
                openDestination().use { output ->
                    staged.inputStream().use { input ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count == -1) break
                            output.write(buffer, 0, count)
                        }
                    }
                }
            } finally { staged.delete() }
        }
        Unit
    }

    private fun resolve(backend: FileToolBackend, path: String): String = backend.resolve(path).also {
        require(File(it).toPath().normalize().startsWith(root.toPath())) { "WORKSPACE_PATH_OUTSIDE_ROOT" }
    }
}

private fun workspaceBackend(root: File): FileToolBackend {
    if (!RootAccess.isGranted) return LocalFileToolBackend(root)
    val supervisor = ShellProcessSupervisor()
    return ShellFileToolBackend("android", "root", root.path, root.path) { command, input, limit ->
        runOneShotShell(supervisor, "root", command, timeoutSeconds = 20, stdin = input, maxOutputBytes = limit)
    }
}
