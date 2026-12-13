package ai.xiaole.app.agent.terminal.files

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import org.json.JSONArray
import org.json.JSONObject

/**
 * 解析并应用 Codex 风格的补丁：
 *
 * ```
 * *** Begin Patch
 * *** Add File: path
 * +line
 * *** Update File: path
 * *** Move to: other/path
 * @@ optional anchor
 *  context
 * -old
 * +new
 * *** Delete File: path
 * *** End Patch
 * ```
 *
 * 执行仍走 [FileToolBackend]，因此 revision、原子替换与命名空间边界和文件工具一致。
 * 匹配采用顺序游标：同一段上下文在不同位置出现时，后续 hunk 从上一个 hunk 结束后继续找，
 * 不会回退到文件开头命中旧位置。
 */
internal class AgentPatchApplier(
    private val backend: FileToolBackend,
) {
    fun apply(patch: String, expectedRevision: String? = null): String {
        val preflight = PatchPreflight(backend)
        val result = AgentPatchApplier(preflight).prepare(patch, expectedRevision)
        preflight.commit(result.getJSONArray("files"))
        return result.toString()
    }

    private fun prepare(patch: String, expectedRevision: String?): JSONObject {
        val operations = PatchParser.parse(patch)
        val files = JSONArray()
        var created = 0
        var updated = 0
        var deleted = 0
        var moved = 0
        operations.forEach { operation ->
            backend.checkActive()
            when (operation) {
                is PatchOperation.Add -> {
                    val result = addFile(operation)
                    created++
                    files.put(fileResult(operation.path, "add", result.stat.revision, operation.lines.size, 0))
                }
                is PatchOperation.Delete -> {
                    deleteFile(operation, expectedRevision)
                    deleted++
                    files.put(fileResult(operation.path, "delete", null, 0, 0))
                }
                is PatchOperation.Update -> {
                    val result = updateFile(operation, expectedRevision)
                    updated++
                    if (operation.moveTo != null) moved++
                    files.put(
                        fileResult(
                            operation.moveTo ?: operation.path,
                            if (operation.moveTo != null) "move" else "update",
                            result.revision,
                            result.added,
                            result.removed,
                        ),
                    )
                }
            }
        }
        return JSONObject()
            .put("ok", true)
            .put("tool", "apply_patch")
            .put("environment", backend.environment)
            .put("identity", backend.identity)
            .put("operations", operations.size)
            .put("created", created)
            .put("updated", updated)
            .put("deleted", deleted)
            .put("moved", moved)
            .put("files", files)
    }

    private fun addFile(operation: PatchOperation.Add): FileToolWriteResult {
        val resolved = backend.resolve(operation.path)
        val existing = runCatching { backend.stat(resolved) }.getOrNull()
        if (existing != null) throw FileToolException("FILE_EXISTS", "目标已存在，新增文件不会覆盖已有内容：${operation.path}")
        val content = operation.lines.joinToString("\n").let { if (it.isEmpty()) it else it + "\n" }
        return backend.write(resolved, content.toByteArray(Charsets.UTF_8), append = false)
    }

    private fun deleteFile(operation: PatchOperation.Delete, expectedRevision: String?) {
        val resolved = backend.resolve(operation.path)
        val stat = try {
            backend.stat(resolved)
        } catch (_: java.nio.file.NoSuchFileException) {
            throw FileToolException("FILE_NOT_FOUND", "文件不存在：${operation.path}")
        }
        if (stat.kind != FileToolKind.FILE) throw FileToolException("NOT_REGULAR_FILE", "目标不是普通文件：${operation.path}")
        backend.delete(resolved, expectedRevision)
    }

    private data class UpdateWrite(
        val revision: String?,
        val added: Int,
        val removed: Int,
    )

    private fun updateFile(operation: PatchOperation.Update, expectedRevision: String?): UpdateWrite {
        val source = backend.resolve(operation.path)
        val stat = try {
            backend.stat(source)
        } catch (_: java.nio.file.NoSuchFileException) {
            throw FileToolException("FILE_NOT_FOUND", "文件不存在：${operation.path}")
        }
        if (stat.kind != FileToolKind.FILE) throw FileToolException("NOT_REGULAR_FILE", "目标不是普通文件：${operation.path}")
        if (expectedRevision != null && stat.revision != expectedRevision) {
            throw FileToolException("FILE_CHANGED", "文件已变化，请重新读取后再应用补丁")
        }
        if (stat.sizeBytes > MAX_FILE_BYTES) throw FileToolException("FILE_TOO_LARGE", "补丁编辑仅支持不超过 512 KiB 的文本文件")
        val originalBytes = readAll(source, stat.sizeBytes)
        val document = Document.parse(decodeUtf8(originalBytes))
        val lines = document.lines.toMutableList()
        var cursor = 0
        var added = 0
        var removed = 0
        operation.hunks.forEach { hunk ->
            backend.checkActive()
            val position = locate(lines, hunk, cursor)
                ?: throw FileToolException(
                    "MATCH_NOT_FOUND",
                    "补丁上下文未匹配；文件未修改。请重新读取文件并使用原文。",
                )
            val oldLength = hunk.lines.count { it.prefix != '+' }
            val replacement = hunk.lines.mapNotNull { line ->
                if (line.prefix == '-') null else line.text
            }
            lines.subList(position, position + oldLength).clear()
            lines.addAll(position, replacement)
            cursor = position + replacement.size
            added += hunk.lines.count { it.prefix == '+' }
            removed += hunk.lines.count { it.prefix == '-' }
        }
        val content = document.render(lines)
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_FILE_BYTES) throw FileToolException("CONTENT_TOO_LARGE", "补丁结果超过 512 KiB 限制")
        val sha256 = sha256(originalBytes)
        val moveTo = operation.moveTo
        if (moveTo == null) {
            val result = backend.write(
                source,
                bytes,
                append = false,
                expectedRevision = stat.revision,
                expectedSha256 = sha256,
            )
            return UpdateWrite(result.stat.revision, added, removed)
        }
        val destination = backend.resolve(moveTo)
        val existing = runCatching { backend.stat(destination) }.getOrNull()
        if (existing != null) throw FileToolException("FILE_EXISTS", "移动目标已存在：$moveTo")
        val result = backend.write(destination, bytes, append = false)
        backend.delete(source, stat.revision)
        return UpdateWrite(result.stat.revision, added, removed)
    }

    private fun locate(lines: List<String>, hunk: PatchHunk, from: Int): Int? {
        var start = from.coerceIn(0, lines.size)
        if (hunk.header.isNotEmpty()) {
            val anchor = (start until lines.size).firstOrNull { lines[it].trim() == hunk.header.trim() }
                ?: return null
            start = anchor + 1
        }
        for (position in start..lines.size) {
            if (matchesAt(lines, position, hunk)) return position
        }
        return null
    }

    private fun matchesAt(lines: List<String>, position: Int, hunk: PatchHunk): Boolean {
        var offset = 0
        for (line in hunk.lines) {
            backend.checkActive()
            if (line.prefix == '+') continue
            val index = position + offset
            if (index !in lines.indices || lines[index] != line.text) return false
            offset++
        }
        if (hunk.endOfFile && position + offset != lines.size) return false
        return true
    }

    private fun readAll(path: String, size: Long): ByteArray {
        if (size > MAX_FILE_BYTES) throw FileToolException("FILE_TOO_LARGE", "文件超过补丁编辑上限")
        val output = java.io.ByteArrayOutputStream(size.toInt())
        var offset = 0L
        while (offset < size) {
            backend.checkActive()
            val chunk = backend.readBytes(path, offset, minOf(16_384L, size - offset).toInt())
            if (chunk.isEmpty()) break
            output.write(chunk)
            offset += chunk.size
        }
        return output.toByteArray()
    }

    private fun decodeUtf8(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        throw FileToolException("NOT_UTF8_TEXT", "文件不是有效的 UTF-8 文本")
    }

    private fun fileResult(
        path: String,
        action: String,
        revision: String?,
        added: Int,
        removed: Int,
    ): JSONObject = JSONObject()
        .put("path", path)
        .put("action", action)
        .put("revision", revision ?: JSONObject.NULL)
        .put("added_lines", added)
        .put("removed_lines", removed)

    private data class Document(
        val lines: List<String>,
        val eol: String,
        val trailingNewline: Boolean,
    ) {
        fun render(updated: List<String>): String {
            if (updated.isEmpty()) return ""
            val body = updated.joinToString(eol)
            return if (trailingNewline) body + eol else body
        }

        companion object {
            fun parse(text: String): Document {
                val eol = if ("\r\n" in text) "\r\n" else "\n"
                val normalized = text.replace("\r\n", "\n")
                val trailing = normalized.endsWith("\n")
                val body = normalized.removeSuffix("\n")
                val lines = if (body.isEmpty()) emptyList() else body.split('\n')
                return Document(lines, eol, trailing && lines.isNotEmpty())
            }
        }
    }

    private companion object {
        const val MAX_FILE_BYTES = 512 * 1024
        fun sha256(bytes: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

internal sealed interface PatchOperation {
    data class Add(val path: String, val lines: List<String>) : PatchOperation
    data class Delete(val path: String) : PatchOperation
    data class Update(
        val path: String,
        val moveTo: String?,
        val hunks: List<PatchHunk>,
    ) : PatchOperation
}

internal data class PatchHunk(
    val header: String,
    val lines: List<PatchLine>,
    val endOfFile: Boolean = false,
)

internal data class PatchLine(val prefix: Char, val text: String)

/**
 * 只做语法解析，不做文件访问。任何结构问题都在写盘前失败，避免半应用。
 */
internal object PatchParser {
    private const val BEGIN = "*** Begin Patch"
    private const val END = "*** End Patch"
    private const val MAX_PATCH_BYTES = 1024 * 1024
    private const val MAX_OPERATIONS = 64
    private const val MAX_LINES = 200_000

    fun parse(patch: String): List<PatchOperation> {
        if (patch.toByteArray(Charsets.UTF_8).size > MAX_PATCH_BYTES) {
            throw FileToolException("PATCH_TOO_LARGE", "补丁超过 1 MiB 限制")
        }
        val lines = patch.split('\n').map { it.removeSuffix("\r") }
        var index = lines.indexOfFirst { it.isNotBlank() }
        if (index < 0 || lines[index].trim() != BEGIN) {
            throw FileToolException("PATCH_SYNTAX", "补丁必须以 *** Begin Patch 开始")
        }
        index++
        val operations = mutableListOf<PatchOperation>()
        var totalLines = 0
        while (index < lines.size) {
            val line = lines[index]
            when {
                line.trim() == END -> {
                    index++
                    if (lines.drop(index).any { it.isNotBlank() }) {
                        throw FileToolException("PATCH_SYNTAX", "*** End Patch 之后还有内容")
                    }
                    if (operations.isEmpty()) throw FileToolException("PATCH_EMPTY", "补丁不包含任何文件操作")
                    return operations
                }
                line.startsWith("*** Add File:") -> {
                    val path = pathOf(line, "*** Add File:")
                    index++
                    val added = mutableListOf<String>()
                    while (index < lines.size && !isBoundary(lines[index])) {
                        val content = lines[index]
                        val text = when {
                            content.startsWith('+') -> content.substring(1)
                            content.isEmpty() -> ""
                            else -> throw FileToolException(
                                "PATCH_SYNTAX",
                                "新增文件的行必须以 + 开头：${content.take(80)}",
                            )
                        }
                        added += text
                        totalLines++
                        index++
                    }
                    operations += PatchOperation.Add(path, added)
                }
                line.startsWith("*** Delete File:") -> {
                    operations += PatchOperation.Delete(pathOf(line, "*** Delete File:"))
                    index++
                }
                line.startsWith("*** Update File:") -> {
                    val path = pathOf(line, "*** Update File:")
                    index++
                    var moveTo: String? = null
                    if (index < lines.size && lines[index].startsWith("*** Move to:")) {
                        moveTo = pathOf(lines[index], "*** Move to:")
                        index++
                    }
                    val hunks = mutableListOf<PatchHunk>()
                    while (index < lines.size && !isBoundary(lines[index])) {
                        val headerLine = lines[index]
                        if (!headerLine.startsWith("@@")) {
                            throw FileToolException("PATCH_SYNTAX", "更新块必须以 @@ 开头：${headerLine.take(80)}")
                        }
                        val header = headerLine.substring(2).trim()
                        index++
                        val hunkLines = mutableListOf<PatchLine>()
                        var endOfFile = false
                        while (index < lines.size && !isBoundary(lines[index]) && !lines[index].startsWith("@@")) {
                            val raw = lines[index]
                            if (raw.trim() == "*** End of File") {
                                endOfFile = true
                                index++
                                break
                            }
                            val parsed = when {
                                raw.isEmpty() -> PatchLine(' ', "")
                                raw[0] == ' ' || raw[0] == '+' || raw[0] == '-' -> PatchLine(raw[0], raw.substring(1))
                                else -> throw FileToolException(
                                    "PATCH_SYNTAX",
                                    "更新行必须以空格、+ 或 - 开头：${raw.take(80)}",
                                )
                            }
                            hunkLines += parsed
                            totalLines++
                            index++
                        }
                        if (hunkLines.isEmpty() && !endOfFile) {
                            throw FileToolException("PATCH_SYNTAX", "空的更新块")
                        }
                        hunks += PatchHunk(header, hunkLines, endOfFile)
                    }
                    if (hunks.isEmpty() && moveTo == null) {
                        throw FileToolException("PATCH_SYNTAX", "更新操作既没有修改内容也没有移动目标")
                    }
                    operations += PatchOperation.Update(path, moveTo, hunks)
                }
                line.isBlank() -> index++
                else -> throw FileToolException("PATCH_SYNTAX", "未知的补丁头：${line.take(80)}")
            }
            if (operations.size > MAX_OPERATIONS) throw FileToolException("PATCH_TOO_LARGE", "补丁操作数量超过限制")
            if (totalLines > MAX_LINES) throw FileToolException("PATCH_TOO_LARGE", "补丁行数超过限制")
        }
        throw FileToolException("PATCH_SYNTAX", "补丁缺少 *** End Patch")
    }

    private fun isBoundary(line: String): Boolean =
        line.trim() == END ||
            line.startsWith("*** Add File:") ||
            line.startsWith("*** Delete File:") ||
            line.startsWith("*** Update File:")

    private fun pathOf(line: String, prefix: String): String {
        val path = line.removePrefix(prefix).trim()
        if (path.isEmpty() || path.length > 4096 || '\u0000' in path) {
            throw FileToolException("PATCH_SYNTAX", "补丁路径无效：${line.take(80)}")
        }
        return path
    }
}
