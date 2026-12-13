package ai.xiaole.app.agent.terminal.files

import java.nio.file.NoSuchFileException
import org.json.JSONArray
import org.json.JSONObject

/** Apply the parser's edits to a bounded overlay, then replay the prepared bytes with revision checks. */
internal class PatchPreflight(private val source: FileToolBackend) : FileToolBackend by source {
    private data class Edit(val path: String, val before: String?, val after: String?, val bytes: ByteArray?, val hash: String?)
    private val edits = mutableListOf<Edit>()
    private val overlay = mutableMapOf<String, Edit>()
    private val inputs = mutableMapOf<String, String>()
    private var preparedBytes = 0L

    override fun resolve(path: String): String = source.resolve(path).also { resolved ->
        if (inputs.getOrPut(path) { resolved } != resolved) throw FileToolException("FILE_CHANGED", "文件路径已变化")
    }

    override fun stat(path: String): FileToolStat {
        val edit = overlay[path] ?: return source.stat(path)
        val bytes = edit.bytes ?: throw NoSuchFileException(path)
        return FileToolStat(path, path.substringAfterLast('/'), FileToolKind.FILE, bytes.size.toLong(), requireNotNull(edit.after))
    }

    override fun readBytes(path: String, offset: Long, limit: Int): ByteArray {
        val edit = overlay[path] ?: return source.readBytes(path, offset, limit)
        val bytes = edit.bytes ?: throw NoSuchFileException(path)
        val start = offset.coerceAtMost(bytes.size.toLong()).toInt()
        return bytes.copyOfRange(start, minOf(bytes.size, start + limit))
    }

    override fun write(path: String, bytes: ByteArray, append: Boolean, expectedRevision: String?, expectedSha256: String?): FileToolWriteResult {
        check(!append)
        preparedBytes += bytes.size
        if (preparedBytes > 16 * 1024 * 1024) throw FileToolException("PATCH_TOO_LARGE", "补丁预检结果超过 16 MiB")
        val edit = Edit(path, expectedRevision, "prepared:${edits.size}", bytes, expectedSha256)
        edits.add(edit)
        overlay[path] = edit
        return FileToolWriteResult(stat(path), false)
    }

    override fun delete(path: String, expectedRevision: String?) {
        val revision = stat(path).revision
        if (expectedRevision != null && revision != expectedRevision) throw FileToolException("FILE_CHANGED", "文件已变化")
        val edit = Edit(path, revision, null, null, null)
        edits.add(edit)
        overlay[path] = edit
    }

    fun commit(files: JSONArray) {
        val revisions = mutableMapOf<String, String>()
        val completed = JSONArray()
        for (edit in edits) {
            try {
                source.checkActive()
                fun changed(): Nothing = throw FileToolException("FILE_CHANGED", "文件在预检后变化")
                if (inputs.any { (path, resolved) -> resolved == edit.path && source.resolve(path) != resolved }) changed()
                val expected = edit.before?.let { revisions[it] ?: it }
                if (expected == null) {
                    try {
                        source.stat(edit.path)
                        changed()
                    } catch (_: NoSuchFileException) {
                        // Expected for a new local file.
                    } catch (e: FileToolException) { if (e.code != "FILE_NOT_FOUND") throw e }
                }
                if (edit.bytes == null) source.delete(edit.path, expected)
                else {
                    val written = source.write(edit.path, edit.bytes, false, expected, edit.hash)
                    revisions[requireNotNull(edit.after)] = written.stat.revision
                }
                completed.put(edit.path)
            } catch (e: Exception) {
                val code = (e as? FileToolException)?.code ?: "FILE_IO_ERROR"
                throw FileToolException(code, "补丁提交中断，已完成 ${completed.length()} 项", JSONObject()
                    .put("partial_applied", completed.length() > 0).put("completed_paths", completed).put("failed_path", edit.path))
            }
        }
        for (i in 0 until files.length()) {
            val file = files.getJSONObject(i)
            revisions[file.optString("revision")]?.let { file.put("revision", it) }
        }
    }
}
