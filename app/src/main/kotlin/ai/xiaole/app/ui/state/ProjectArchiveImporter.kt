package ai.xiaole.app.ui.state

import android.content.Context
import android.net.Uri
import ai.xiaole.app.agent.terminal.linux.AndroidToolchainArchive
import ai.xiaole.app.agent.terminal.TerminalPrivateStorage
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object ProjectArchiveImporter {
    private const val LIMIT = 2L * 1024 * 1024 * 1024

    suspend fun importZip(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val root = TerminalPrivateStorage.workspace(context.filesDir).apply { mkdirs() }
        val raw = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "project.zip"
        val name = raw.substringBeforeLast('.').trim()
        require(name.isNotBlank() && name !in setOf(".", "..") && '/' !in name && '\\' !in name)
        val dest = File(root, name)
        require(!dest.exists()) { "PROJECT_EXISTS" }
        val temp = Files.createTempDirectory(context.cacheDir.toPath(), "project-").toFile()
        try {
            val zip = File(temp, "project.zip")
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                zip.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var bytes = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        bytes += n
                        require(bytes <= LIMIT)
                        output.write(buffer, 0, n)
                    }
                }
            }
            val project = File(temp, "project")
            AndroidToolchainArchive.extract(zip, project, LIMIT)
            ensureActive()
            Files.move(project.toPath(), dest.toPath())
            name
        } finally { temp.deleteRecursively() }
    }
}
