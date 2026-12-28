package io.github.luy.xiaoleai.agent.work

import android.content.Context
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.imagegen.GeneratedImageStore
import io.github.luy.xiaoleai.agent.model.provider.AgentModelClient
import io.github.luy.xiaoleai.core.AppStrings
import io.github.luy.xiaoleai.data.model.WorkAppendResult
import io.github.luy.xiaoleai.data.model.WorkAsset
import io.github.luy.xiaoleai.data.model.WorkFile
import io.github.luy.xiaoleai.data.model.WorkFiles
import io.github.luy.xiaoleai.data.model.WorkItem
import io.github.luy.xiaoleai.data.model.WorkKind
import io.github.luy.xiaoleai.data.model.WorkPayload
import io.github.luy.xiaoleai.data.model.WorkVersion
import io.github.luy.xiaoleai.data.repository.WorkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * 执行 `show_work`：校验文件 → 写入作品库（新建作品或追加版本）→ 把作品标识和版本号交给模型。
 *
 * 版本保存的是完整文件清单；旧版本保留。作品数据由播放器按作品隔离保存，不在本工具里写入。
 */
internal class WorkToolExecutor(
    private val conversationId: String?,
    private val context: Context? = null,
    private val cancelled: () -> Boolean = { false },
) {
    fun handles(name: String): Boolean = name in WorkToolCatalog.names

    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult = when (call.name) {
        WorkToolCatalog.LIST_TOOL_NAME -> list(call)
        WorkToolCatalog.READ_TOOL_NAME -> read(call)
        WorkToolCatalog.CHECK_TOOL_NAME -> check(call)
        else -> show(call)
    }

    private fun list(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrDefault(JSONObject())
        val limit = args.optInt("limit", 50).coerceIn(1, 100)
        val works = runCatching {
            runBlocking(Dispatchers.IO) { WorkRepository.summaries(limit) }
        }.getOrElse { error -> return failed(error) }
        val array = JSONArray()
        works.forEach { work ->
            array.put(
                JSONObject()
                    .put("work_id", work.id)
                    .put("title", work.title)
                    .put("current_version", work.currentVersion ?: 0)
                    .put("kind", work.category.wire),
            )
        }
        val json = JSONObject()
            .put("ok", true)
            .put("code", "WORK_LIST")
            .put("works", array)
            .put(
                "message",
                AppStrings.get(R.string.maple_work_list_result, "共 %1\$d 个作品", works.size),
            )
            .put("next", "Call work_read with a work_id to read the current files before revising it.")
        return AgentModelClient.ToolResult(json.toString())
    }

    private fun read(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrNull()
            ?: return invalid("arguments must be a JSON object with work_id")
        val workId = args.optString("work_id").trim()
        if (workId.isEmpty()) return invalid("work_id is required")
        val versionNumber = args.optInt("version", 0).takeIf { it > 0 }
        val loaded = runCatching { loadWorkVersion(workId, versionNumber) }
            .getOrElse { error -> return failed(error) } ?: return missing()
        val (work, version) = loaded
        val files = JSONArray()
        version.files.forEach { file ->
            files.put(JSONObject().put("path", file.path).put("content", file.content))
        }
        val json = JSONObject()
            .put("ok", true)
            .put("code", "WORK_READ")
            .put("work_id", work.id)
            .put("title", version.title)
            .put("version", version.version)
            .put("version_id", version.id)
            .put("kind", version.kind.wire)
            .put("text", version.text)
            .put("files", files)
            .put("assets", assetsJson(version.assets))
            .put(
                "message",
                AppStrings.get(
                    R.string.maple_work_read_result,
                    "已读取作品《%1\$s》第 %2\$d 版",
                    version.title,
                    version.version,
                ),
            )
            .put(
                "next",
                "To change the work, call show_work with this work_id and base_version, keeping the files, text and assets that should stay as they are.",
            )
        return AgentModelClient.ToolResult(json.toString())
    }

    private fun check(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrNull()
            ?: return invalid("arguments must be a JSON object with work_id")
        val workId = args.optString("work_id").trim()
        if (workId.isEmpty()) return invalid("work_id is required")
        val versionNumber = args.optInt("version", 0).takeIf { it > 0 }
        val script = args.optString("script").takeIf { it.isNotBlank() }
        if (script != null && script.length > WorkToolCatalog.MAX_SCRIPT_CHARS) {
            return invalid("script must be at most ${WorkToolCatalog.MAX_SCRIPT_CHARS} characters")
        }
        val waitMs = args.optInt("wait_ms", 500).coerceIn(0, WorkToolCatalog.MAX_WAIT_MS)
        val loaded = runCatching { loadWorkVersion(workId, versionNumber) }
            .getOrElse { error -> return failed(error) } ?: return missing()
        val (work, version) = loaded
        if (version.kind !in setOf(WorkKind.APP, WorkKind.GAME, WorkKind.TOOL)) {
            return invalid("check_work only supports app, game and tool works")
        }
        val ctx = context ?: return checkUnavailable("no application context")
        val seedData = runCatching {
            runBlocking(Dispatchers.IO) { WorkRepository.data(work.id) }
        }.getOrDefault(emptyMap())
        val outcome = runCatching {
            WorkChecker(ctx, cancelled).check(work.id, version, waitMs, script, seedData)
        }.getOrElse { error -> return checkUnavailable(error.message ?: error.javaClass.simpleName) }
        return when (outcome) {
            is WorkCheckOutcome.Unavailable -> checkUnavailable(outcome.reason)
            is WorkCheckOutcome.Loaded -> {
                val scriptResult = outcome.script
                val scriptOk = scriptResult == null || scriptResult.optBoolean("ok", true)
                val ok = outcome.errors.isEmpty() && scriptOk
                val report = JSONObject()
                    .put("ok", ok)
                    .put("code", if (ok) "WORK_CHECKED" else "WORK_CHECK_FAILED")
                    .put("work_id", work.id)
                    .put("title", version.title)
                    .put("version", version.version)
                    .put("page", outcome.report.optJSONObject("page") ?: JSONObject())
                    .put("errors", JSONArray(outcome.errors))
                if (scriptResult != null) report.put("script", scriptResult)
                report.put(
                    "message",
                    AppStrings.get(
                        if (ok) R.string.maple_work_check_result else R.string.maple_work_check_failed_result,
                        "已检查作品《%1\$s》第 %2\$d 版",
                        version.title,
                        version.version,
                    ),
                )
                report.put(
                    "next",
                    if (ok) {
                        "The work loaded and the check found no errors. Inspect the attached screenshot and page report before telling the user it is ready. " +
                            "The check does not prove every interaction; tricky controls can be exercised with script in another check_work call."
                    } else {
                        "The check found problems. Fix them in show_work with the complete new file list, then check again. " +
                            "The screenshot shows what the user would have seen."
                    },
                )
                AgentModelClient.ToolResult(report.toString(), images = listOfNotNull(outcome.screenshot))
            }
        }
    }

    private fun loadWorkVersion(workId: String, versionNumber: Int?): Pair<WorkItem, WorkVersion>? =
        runBlocking(Dispatchers.IO) {
            val work = WorkRepository.work(workId) ?: return@runBlocking null
            val version = if (versionNumber != null) {
                WorkRepository.versionByNumber(workId, versionNumber)
            } else {
                work.currentVersionId?.let { WorkRepository.version(it) }
                    ?: WorkRepository.versions(workId).firstOrNull()
            }
            if (version == null) null else work to version
        }

    private fun missing(): AgentModelClient.ToolResult = failedResult(
        code = "WORK_NOT_FOUND",
        message = AppStrings.get(R.string.maple_work_result_missing, "作品或版本不存在。"),
        next = "Call works_list to see available works and their current versions.",
    )

    private fun checkUnavailable(reason: String): AgentModelClient.ToolResult {
        val json = JSONObject()
            .put("ok", false)
            .put("code", "WORK_CHECK_UNAVAILABLE")
            .put("message", AppStrings.get(R.string.maple_work_check_unavailable, "本机未完成作品运行检查"))
            .put(
                "next",
                "No screenshot or runtime result was produced; this is not evidence of a bug in the work. " +
                    "Do not change code because of this; continue in text or try again later.",
            )
        if (reason.isNotBlank()) json.put("detail", reason.take(300))
        return AgentModelClient.ToolResult(json.toString())
    }

    private fun show(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrNull()
            ?: return invalid("arguments must be a JSON object with title and content")
        val rawFiles = args.optJSONArray("files")
        val files = ArrayList<WorkFile>(rawFiles?.length() ?: 0)
        if (rawFiles != null && rawFiles.length() > WorkFiles.MAX_FILES) {
            return invalid("files must contain at most ${WorkFiles.MAX_FILES} files")
        }
        val filesArray = rawFiles ?: JSONArray()
        for (index in 0 until (rawFiles?.length() ?: 0)) {
            val item = filesArray.optJSONObject(index)
                ?: return invalid("files[$index] must be an object with path and content")
            val content = item.optString("content")
            if (content.length > WorkToolCatalog.MAX_FILE_CHARS) {
                return invalid("files[$index].content exceeds ${WorkToolCatalog.MAX_FILE_CHARS} characters")
            }
            files += WorkFile(path = item.optString("path"), content = content)
        }
        val title = runCatching { WorkFiles.normalizeTitle(args.optString("title")) }
            .getOrElse { return invalid(it.message ?: "invalid title") }
        val kind = WorkKind.fromWire(args.optString("kind").ifBlank { WorkKind.APP.wire })
        val assets = runCatching { parseAssets(args.optJSONArray("assets")) }
            .getOrElse { return invalid(it.message ?: "invalid assets") }
        val payload = runCatching {
            WorkFiles.normalizePayload(
                WorkPayload(
                    kind = kind.wire,
                    text = args.optString("text"),
                    files = files,
                    assets = assets,
                ),
            )
        }.getOrElse { return invalid(it.message ?: "invalid work content") }
        val workId = args.optString("work_id").trim().takeIf { it.isNotEmpty() }
        val baseVersion = if (workId != null) {
            if (!args.has("base_version")) return baseRequired()
            args.optInt("base_version", 0).takeIf { it > 0 }
                ?: return invalid("base_version must be a positive integer")
        } else {
            null
        }

        val outcome = runCatching {
            runBlocking(Dispatchers.IO) {
                if (workId == null) {
                    val work = WorkRepository.createWorkPayload(
                        title = title,
                        payload = payload,
                        conversationId = conversationId,
                    )
                    val savedVersion = WorkRepository.versions(work.id).firstOrNull()
                    ShowOutcome.Shown(
                        SavedWork(
                            work.id,
                            work.title,
                            savedVersion?.version ?: 1,
                            work.currentVersionId.orEmpty(),
                            savedVersion?.kind?.wire ?: payload.workKind.wire,
                        ),
                    )
                } else {
                    when (val result = WorkRepository.appendPayloadChecked(
                        workId = workId,
                        expectedBaseVersion = baseVersion,
                        payload = payload,
                        title = title,
                    )) {
                        is WorkAppendResult.Appended -> ShowOutcome.Shown(
                            SavedWork(workId, title, result.version.version, result.version.id, result.version.kind.wire),
                        )
                        is WorkAppendResult.Conflict -> ShowOutcome.Conflict(result.currentVersion)
                        WorkAppendResult.NotFound -> ShowOutcome.NotFound
                    }
                }
            }
        }.getOrElse { error -> return failed(error) }
        val saved = when (outcome) {
            ShowOutcome.NotFound -> return notFound()
            is ShowOutcome.Conflict -> return conflict(outcome.currentVersion, title, payload, baseVersion ?: 0)
            is ShowOutcome.Shown -> outcome.saved
        }

        val json = JSONObject()
            .put("ok", true)
            .put("code", "WORK_SHOWN")
            .put("work_id", saved.id)
            .put("title", saved.title)
            .put("version", saved.version)
            .put("kind", saved.kind)
            .put(
                "message",
                AppStrings.get(
                    R.string.maple_work_result_shown,
                    "已显示作品《%1\$s》第 %2\$d 版",
                    saved.title,
                    saved.version,
                ),
            )
            .put(
                "next",
                "The work card is shown. Continue in text using the work title; do not paste the files. " +
                    "To revise it later, call show_work again with work_id \"${saved.id}\", base_version ${saved.version} and the complete files, text and assets of the new version.",
            )
        return AgentModelClient.ToolResult(
            content = json.toString(),
            command = WorkCardSnapshot(saved.id, saved.versionId, saved.version).encode(),
        )
    }

    private fun baseRequired(): AgentModelClient.ToolResult = failedResult(
        code = "WORK_BASE_REQUIRED",
        message = AppStrings.get(
            R.string.maple_work_base_required,
            "作品修改未保存：请用 base_version 指明这次修改基于哪一版",
        ),
        next = "Call work_read with this work_id to get the current version number, merge your changes into its files, " +
            "then call show_work again with base_version = that version number and the complete file list.",
    )

    /** 版本冲突：当前作品不写入候选，候选文件另存为一个独立作品，两份成果都保留。 */
    private fun conflict(
        currentVersion: Int,
        title: String,
        payload: WorkPayload,
        baseVersion: Int,
    ): AgentModelClient.ToolResult {
        val copy = runCatching {
            runBlocking(Dispatchers.IO) {
                WorkRepository.createWorkPayload(
                    title = AppStrings.get(
                        R.string.maple_work_conflict_copy_title,
                        "%1\$s（基于第%2\$d版的修改）",
                        title.take(90),
                        baseVersion,
                    ),
                    payload = payload,
                    conversationId = conversationId,
                )
            }
        }.getOrNull()
        val json = JSONObject()
            .put("ok", false)
            .put("code", "WORK_VERSION_CONFLICT")
            .put("current_version", currentVersion)
            .put(
                "message",
                AppStrings.get(
                    R.string.maple_work_version_conflict,
                    "作品已有新版本（第 %1\$d 版），这次修改没有覆盖它，已另存为新作品",
                    currentVersion,
                ),
            )
            .put(
                "next",
                "Read the current version with work_read, merge your changes into the latest files, and call show_work " +
                    "with base_version = $currentVersion. The conflicting files were kept as a separate work" +
                    (copy?.let { " (work_id \"${it.id}\", title \"${it.title}\")" } ?: ""),
            )
        if (copy != null) {
            json.put("conflict_work_id", copy.id)
            json.put("conflict_work_title", copy.title)
        }
        return AgentModelClient.ToolResult(json.toString())
    }

    private fun invalid(reason: String): AgentModelClient.ToolResult = failedResult(
        code = "WORK_INVALID",
        message = AppStrings.get(R.string.maple_work_result_invalid, "作品未保存：%1\$s", reason),
        next = "Nothing was saved. Fix the files and call show_work again with the complete file list.",
    )

    private fun notFound(): AgentModelClient.ToolResult = failedResult(
        code = "WORK_NOT_FOUND",
        message = AppStrings.get(R.string.maple_work_result_not_found, "作品不存在，未保存新版本"),
        next = "No work was saved. Call show_work without work_id to create a new work, or pass a work_id from a previous show_work result.",
    )

    private fun failed(error: Throwable): AgentModelClient.ToolResult = failedResult(
        code = "WORK_SAVE_FAILED",
        message = AppStrings.get(
            R.string.maple_work_result_failed,
            "作品保存失败：%1\$s",
            error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName,
        ),
        next = "Nothing was saved. Retry show_work with the same complete file list.",
    )

    private fun failedResult(code: String, message: String, next: String): AgentModelClient.ToolResult =
        AgentModelClient.ToolResult(
            JSONObject()
                .put("ok", false)
                .put("code", code)
                .put("message", message)
                .put("next", next)
                .toString(),
        )

    private fun parseAssets(rawAssets: JSONArray?): List<WorkAsset> {
        if (rawAssets == null) return emptyList()
        require(rawAssets.length() <= WorkFiles.MAX_ASSETS) { "assets must contain at most ${WorkFiles.MAX_ASSETS} items" }
        return buildList(rawAssets.length()) {
            for (index in 0 until rawAssets.length()) {
                val item = rawAssets.optJSONObject(index)
                    ?: throw IllegalArgumentException("assets[$index] must be an object")
                val id = item.optString("id").trim()
                var path = item.optString("path").trim()
                var mimeType = item.optString("mime_type").trim()
                if (id.startsWith("img_", ignoreCase = true) && path.isEmpty()) {
                    val record = context?.let { GeneratedImageStore.findById(it, id) }
                        ?: throw IllegalArgumentException("找不到生成图片资产：$id")
                    path = record.filePath
                    if (mimeType.isEmpty()) mimeType = record.mimeType
                }
                add(
                    WorkAsset(
                        id = id,
                        path = path,
                        mimeType = mimeType,
                        caption = item.optString("caption").trim(),
                    ),
                )
            }
        }
    }

    private fun assetsJson(assets: List<WorkAsset>): JSONArray = JSONArray().also { array ->
        assets.forEach { asset ->
            array.put(
                JSONObject()
                    .put("id", asset.id)
                    .put("path", asset.path)
                    .put("mime_type", asset.mimeType)
                    .put("caption", asset.caption),
            )
        }
    }

    private data class SavedWork(
        val id: String,
        val title: String,
        val version: Int,
        val versionId: String,
        val kind: String,
    )

    private sealed interface ShowOutcome {
        data class Shown(val saved: SavedWork) : ShowOutcome
        data class Conflict(val currentVersion: Int) : ShowOutcome
        data object NotFound : ShowOutcome
    }
}
