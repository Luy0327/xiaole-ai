package io.github.luy.xiaoleai.agent.work

import io.github.luy.xiaoleai.data.model.WorkFile
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 作品导出：把某个版本的全部文件打成 ZIP，文件路径即 ZIP 内路径。 */
internal object WorkExporter {
    fun zip(files: List<WorkFile>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for (file in files) {
                zip.putNextEntry(ZipEntry(file.path))
                zip.write(file.content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun defaultFileName(title: String, version: Int): String {
        val safe = title.trim().map { ch ->
            if (ch in "\\/:*?\"<>|" || ch.isISOControl()) '_' else ch
        }.joinToString("").take(60).ifBlank { "work" }
        return "$safe-v$version.zip"
    }
}
