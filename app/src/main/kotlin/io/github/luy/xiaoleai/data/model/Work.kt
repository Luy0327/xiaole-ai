package io.github.luy.xiaoleai.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 作品里的一个文件。首批通用运行格式是 HTML、CSS 和 JavaScript。 */
@Serializable
internal data class WorkFile(
    val path: String,
    val content: String,
)

internal data class WorkItem(
    val id: String,
    val title: String,
    val conversationId: String?,
    val currentVersionId: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

internal data class WorkSummary(
    val id: String,
    val title: String,
    val currentVersion: Int?,
    val updatedAt: Long,
    val category: WorkCategory,
)

/** 作品库用于筛选与封面展示的轻量类型；由标题和当前版本文件推导，不另建平行元数据。 */
internal enum class WorkCategory(val wire: String) {
    APP("app"),
    GAME("game"),
    TOOL("tool"),
    OTHER("other"),
    ;

    companion object {
        private val game = Regex("""\b(game|pong|snake|2048)\b|游戏|遊戲|跳跃|跳躍|跑酷""", RegexOption.IGNORE_CASE)
        private val tool = Regex("""\b(tool|todo|calculator)\b|工具|记账|記帳|待办|待辦|计算器|計算器""", RegexOption.IGNORE_CASE)
        private val app = Regex("""\b(app|dashboard|website)\b|应用|應用|仪表盘|儀表板|网页|網頁""", RegexOption.IGNORE_CASE)

        fun detect(title: String, filesJson: String?): WorkCategory =
            match(title) ?: filesJson?.let(::match) ?: OTHER

        private fun match(text: String): WorkCategory? = when {
            game.containsMatchIn(text) -> GAME
            tool.containsMatchIn(text) -> TOOL
            app.containsMatchIn(text) -> APP
            else -> null
        }
    }
}

internal sealed interface WorkAppendResult {
    data class Appended(val version: WorkVersion) : WorkAppendResult
    data class Conflict(val currentVersion: Int) : WorkAppendResult
    data object NotFound : WorkAppendResult
}

internal data class WorkVersion(
    val id: String,
    val workId: String,
    val version: Int,
    val title: String,
    val files: List<WorkFile>,
    val sourceMessageId: String?,
    val createdAt: Long,
)

/** 作品与版本的校验和文件清单序列化；版本内容以 `work_versions.files_json` 保存。 */
internal object WorkFiles {
    /** 打开作品时的入口文件。 */
    const val ENTRY_FILE = "index.html"
    const val MAX_TITLE_CHARS = 120
    const val MAX_PATH_CHARS = 200
    const val MAX_FILES = 64
    const val MAX_TOTAL_CHARS = 2_000_000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun normalizeTitle(raw: String): String {
        val title = raw.trim().replace(Regex("\\s+"), " ")
        require(title.isNotEmpty()) { "作品标题不能为空" }
        require(title.length <= MAX_TITLE_CHARS) { "作品标题最多 $MAX_TITLE_CHARS 个字符" }
        return title
    }

    /** 校验并规范化文件清单：路径安全、不重复、有入口 `index.html`，总量有上限。 */
    fun normalize(files: List<WorkFile>): List<WorkFile> {
        require(files.isNotEmpty()) { "作品至少需要一个文件" }
        require(files.size <= MAX_FILES) { "作品最多 $MAX_FILES 个文件" }
        val seen = HashSet<String>()
        val normalized = ArrayList<WorkFile>(files.size)
        var totalChars = 0
        for (file in files) {
            val path = normalizePath(file.path)
            require(seen.add(path)) { "作品文件重复：$path" }
            require(file.content.isNotBlank() || path != ENTRY_FILE) { "入口文件 index.html 不能为空" }
            totalChars += file.content.length
            require(totalChars <= MAX_TOTAL_CHARS) { "作品内容总长度超过上限" }
            normalized += WorkFile(path, file.content)
        }
        require(seen.contains(ENTRY_FILE)) { "作品缺少入口文件 $ENTRY_FILE" }
        return normalized
    }

    private fun normalizePath(raw: String): String {
        val path = raw.trim().replace('\\', '/').removePrefix("./")
        require(path.isNotEmpty()) { "作品文件路径不能为空" }
        require(path.length <= MAX_PATH_CHARS) { "作品文件路径最多 $MAX_PATH_CHARS 个字符" }
        require(!path.startsWith('/')) { "作品文件路径必须是相对路径" }
        require(path.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
            "作品文件路径不能包含空段、. 或 .."
        }
        return path
    }

    fun encode(files: List<WorkFile>): String = json.encodeToString(files)

    fun decode(raw: String): List<WorkFile> = json.decodeFromString(raw)

    fun normalizeDataKey(raw: String): String {
        val key = raw.trim()
        require(key.isNotEmpty()) { "作品数据键不能为空" }
        require(key.length <= 128) { "作品数据键最多 128 个字符" }
        return key
    }
}
