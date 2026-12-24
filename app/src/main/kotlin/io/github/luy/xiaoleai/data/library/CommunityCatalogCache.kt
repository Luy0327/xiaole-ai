package io.github.luy.xiaoleai.data.library

import java.io.File
import kotlinx.serialization.encodeToString

internal class CommunityCatalogCache(
    private val directory: File,
) {
    private val indexFile = File(directory, INDEX_FILE)
    private val temporaryFile = File(directory, TEMPORARY_FILE)

    fun read(): CommunityCatalogIndex? = runCatching {
        if (!indexFile.isFile) return null
        CommunityCatalogManifestParser.parseIndex(indexFile.readText())
    }.getOrNull()

    fun write(index: CommunityCatalogIndex): Boolean {
        if (CommunityCatalogManifestParser.validateIndex(index).isNotEmpty()) return false
        return runCatching {
            directory.mkdirs()
            temporaryFile.writeText(CommunityCatalogJson.encodeToString(index))
            val moved = temporaryFile.renameTo(indexFile) ||
                ((!indexFile.exists() || indexFile.delete()) && temporaryFile.renameTo(indexFile))
            check(moved)
            true
        }.getOrElse {
            temporaryFile.delete()
            false
        }
    }

    companion object {
        const val INDEX_FILE = "index.json"
        private const val TEMPORARY_FILE = "index.json.tmp"
    }
}
