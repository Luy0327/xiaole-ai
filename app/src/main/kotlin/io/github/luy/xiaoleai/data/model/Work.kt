package io.github.luy.xiaoleai.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 作品里的一个文本文件；应用项目的源码、文档和配置都可以放在这里。 */
@Serializable
internal data class WorkFile(
    val path: String,
    val content: String,
)

/** 作品引用的非文本资产，例如图片、视频或音频。 */
@Serializable
internal data class WorkAsset(
    val id: String = "",
    val path: String = "",
    val mimeType: String = "",
    val caption: String = "",
)

internal enum class WorkKind(val wire: String) {
    APP("app"),
    ANDROID_APP("android_app"),
    SOURCE_PROJECT("source_project"),
    GAME("game"),
    TOOL("tool"),
    IMAGE("image"),
    VIDEO("video"),
    NOVEL("novel"),
    DOCUMENT("document"),
    AUDIO("audio"),
    OTHER("other"),
    ;

    companion object {
        fun fromWire(raw: String?): WorkKind = entries.firstOrNull { it.wire == raw?.trim()?.lowercase() } ?: OTHER
    }
}

/** 版本的统一内容包。旧版本的 files_json 数组会在读取时自动包装成 app。 */
@Serializable
internal data class WorkPayload(
    val kind: String = WorkKind.APP.wire,
    val text: String = "",
    val files: List<WorkFile> = emptyList(),
    val assets: List<WorkAsset> = emptyList(),
) {
    val workKind: WorkKind get() = WorkKind.fromWire(kind)
}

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

/** 作品库用于筛选与封面展示的轻量类型；优先使用版本内容类型，旧数据再从标题推导。 */
internal enum class WorkCategory(val wire: String) {
    APP("app"),
    GAME("game"),
    TOOL("tool"),
    IMAGE("image"),
    VIDEO("video"),
    NOVEL("novel"),
    DOCUMENT("document"),
    AUDIO("audio"),
    OTHER("other"),
    ;

    companion object {
        private val game = Regex("""\b(game|pong|snake|2048)\b|游戏|遊戲|跳跃|跳躍|跑酷""", RegexOption.IGNORE_CASE)
        private val tool = Regex("""\b(tool|todo|calculator)\b|工具|记账|記帳|待办|待辦|计算器|計算器""", RegexOption.IGNORE_CASE)
        private val app = Regex("""\b(app|dashboard|website)\b|应用|應用|仪表盘|儀表板|网页|網頁""", RegexOption.IGNORE_CASE)
        private val image = Regex("""\b(image|illustration|poster|art)\b|图片|圖片|插画|插畫|海报|海報|绘画|繪畫""", RegexOption.IGNORE_CASE)
        private val video = Regex("""\b(video|animation|film)\b|视频|視頻|动画|動畫|短片""", RegexOption.IGNORE_CASE)
        private val novel = Regex("""\b(novel|story|fiction|screenplay)\b|小说|小說|故事|剧本|劇本""", RegexOption.IGNORE_CASE)
        private val document = Regex("""\b(document|report|paper|spec)\b|文档|文件|报告|報告|说明书|說明書""", RegexOption.IGNORE_CASE)
        private val audio = Regex("""\b(audio|music|song|podcast)\b|音频|音訊|音乐|音樂|歌曲|播客""", RegexOption.IGNORE_CASE)

        fun detect(title: String, filesJson: String?): WorkCategory {
            val kind = filesJson?.let(WorkFiles::kindOrNull)
            val explicit = kind?.let(::fromKind)
            return when {
                explicit != null && explicit != APP -> explicit
                else -> match(title) ?: explicit ?: filesJson?.let(::match) ?: OTHER
            }
        }

        private fun fromKind(kind: WorkKind): WorkCategory = when (kind) {
            WorkKind.APP -> APP
            WorkKind.ANDROID_APP -> APP
            WorkKind.SOURCE_PROJECT -> APP
            WorkKind.GAME -> GAME
            WorkKind.TOOL -> TOOL
            WorkKind.IMAGE -> IMAGE
            WorkKind.VIDEO -> VIDEO
            WorkKind.NOVEL -> NOVEL
            WorkKind.DOCUMENT -> DOCUMENT
            WorkKind.AUDIO -> AUDIO
            WorkKind.OTHER -> OTHER
        }

        private fun match(text: String): WorkCategory? = when {
            game.containsMatchIn(text) -> GAME
            tool.containsMatchIn(text) -> TOOL
            app.containsMatchIn(text) -> APP
            image.containsMatchIn(text) -> IMAGE
            video.containsMatchIn(text) -> VIDEO
            novel.containsMatchIn(text) -> NOVEL
            document.containsMatchIn(text) -> DOCUMENT
            audio.containsMatchIn(text) -> AUDIO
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
    val kind: WorkKind = WorkKind.APP,
    val text: String = "",
    val assets: List<WorkAsset> = emptyList(),
)

/** 作品与版本内容的校验和序列化；版本内容以 `work_versions.files_json` 保存。 */
internal object WorkFiles {
    /** 网页应用打开时的入口文件。 */
    const val ENTRY_FILE = "index.html"
    const val MAX_TITLE_CHARS = 120
    const val MAX_PATH_CHARS = 200
    const val MAX_FILES = 64
    const val MAX_TOTAL_CHARS = 2_000_000
    const val MAX_TEXT_CHARS = 2_000_000
    const val MAX_ASSETS = 32
    const val MAX_ASSET_TEXT_CHARS = 1_024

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

    /** 校验网页应用文件清单：路径安全、不重复、有入口 `index.html`，总量有上限。 */
    fun normalize(files: List<WorkFile>): List<WorkFile> {
        return normalizeFiles(files, requireEntry = true)
    }

    fun normalizePayload(payload: WorkPayload): WorkPayload {
        val kind = payload.workKind
        val files = normalizeFiles(payload.files, requireEntry = kind in setOf(WorkKind.APP, WorkKind.GAME, WorkKind.TOOL))
        val text = payload.text.takeIf { it.isNotBlank() }?.let { value ->
            require(value.length <= MAX_TEXT_CHARS) { "作品正文超过上限" }
            value
        }.orEmpty()
        val assets = payload.assets.map { asset ->
            val id = asset.id.trim()
            val path = asset.path.trim()
            val mimeType = asset.mimeType.trim().take(MAX_ASSET_TEXT_CHARS)
            val caption = asset.caption.trim().take(MAX_ASSET_TEXT_CHARS)
            require(id.isNotEmpty() || path.isNotEmpty()) { "作品资产必须有 id 或 path" }
            require(id.length <= MAX_ASSET_TEXT_CHARS) { "作品资产 id 过长" }
            require(path.length <= MAX_ASSET_TEXT_CHARS) { "作品资产路径过长" }
            WorkAsset(id = id, path = path, mimeType = mimeType, caption = caption)
        }.also { require(it.size <= MAX_ASSETS) { "作品资产最多 $MAX_ASSETS 个" } }
        when (kind) {
            WorkKind.APP, WorkKind.GAME, WorkKind.TOOL -> Unit
            WorkKind.ANDROID_APP -> require(assets.any {
                it.path.endsWith(".apk", ignoreCase = true) ||
                    it.mimeType.equals("application/vnd.android.package-archive", ignoreCase = true)
            }) {
                "原生 Android APP 作品需要一个 APK 文件资产"
            }
            WorkKind.SOURCE_PROJECT -> require(files.isNotEmpty() || assets.isNotEmpty()) {
                "源码项目需要源码文件或项目资产"
            }
            WorkKind.NOVEL, WorkKind.DOCUMENT -> require(text.isNotBlank() || files.isNotEmpty()) {
                "文本作品需要正文或文本文件"
            }
            WorkKind.IMAGE, WorkKind.VIDEO, WorkKind.AUDIO -> require(assets.isNotEmpty() || files.isNotEmpty()) {
                "媒体作品需要资产或文件"
            }
            WorkKind.OTHER -> require(text.isNotBlank() || files.isNotEmpty() || assets.isNotEmpty()) {
                "作品不能没有内容"
            }
        }
        return WorkPayload(kind = kind.wire, text = text, files = files, assets = assets)
    }

    private fun normalizeFiles(files: List<WorkFile>, requireEntry: Boolean): List<WorkFile> {
        if (files.isEmpty()) {
            require(!requireEntry) { "作品至少需要一个文件" }
            return emptyList()
        }
        require(files.size <= MAX_FILES) { "作品最多 $MAX_FILES 个文件" }
        val seen = HashSet<String>()
        val normalized = ArrayList<WorkFile>(files.size)
        var totalChars = 0
        for (file in files) {
            val path = normalizePath(file.path)
            require(seen.add(path)) { "作品文件重复：$path" }
            require(!requireEntry || file.content.isNotBlank() || path != ENTRY_FILE) { "入口文件 index.html 不能为空" }
            totalChars += file.content.length
            require(totalChars <= MAX_TOTAL_CHARS) { "作品内容总长度超过上限" }
            normalized += WorkFile(path, file.content)
        }
        require(!requireEntry || seen.contains(ENTRY_FILE)) { "作品缺少入口文件 $ENTRY_FILE" }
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

    fun encodePayload(payload: WorkPayload): String = json.encodeToString(normalizePayload(payload))

    fun decodePayload(raw: String): WorkPayload {
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            return WorkPayload(files = decode(trimmed))
        }
        return runCatching { json.decodeFromString<WorkPayload>(trimmed) }
            .getOrElse { WorkPayload(files = decode(trimmed)) }
    }

    fun kindOrNull(raw: String): WorkKind? = runCatching { decodePayload(raw).workKind }.getOrNull()

    fun normalizeDataKey(raw: String): String {
        val key = raw.trim()
        require(key.isNotEmpty()) { "作品数据键不能为空" }
        require(key.length <= 128) { "作品数据键最多 128 个字符" }
        return key
    }
}
