package io.github.luy.xiaoleai.agent.work

import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.model.provider.AgentModelClient
import io.github.luy.xiaoleai.core.AppStrings
import io.github.luy.xiaoleai.data.model.WorkFile
import io.github.luy.xiaoleai.data.model.WorkFiles
import io.github.luy.xiaoleai.data.repository.WorkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * 执行 `show_work`：校验文件 → 写入作品库（新建作品或追加版本）→ 把作品标识和版本号交给模型。
 *
 * 版本保存的是完整文件清单；旧版本保留。作品数据由播放器按作品隔离保存，不在本工具里写入。
 */
internal class WorkToolExecutor(
    private val conversationId: String?,
) {
    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrNull()
            ?: return invalid("arguments must be a JSON object with title and files")
        val rawFiles = args.optJSONArray("files") ?: return invalid("files is required")
        if (rawFiles.length() == 0) return invalid("files must contain at least ${WorkFiles.ENTRY_FILE}")
        if (rawFiles.length() > WorkFiles.MAX_FILES) {
            return invalid("files must contain at most ${WorkFiles.MAX_FILES} files")
        }
        val files = ArrayList<WorkFile>(rawFiles.length())
        for (index in 0 until rawFiles.length()) {
            val item = rawFiles.optJSONObject(index)
                ?: return invalid("files[$index] must be an object with path and content")
            val content = item.optString("content")
            if (content.length > WorkToolCatalog.MAX_FILE_CHARS) {
                return invalid("files[$index].content exceeds ${WorkToolCatalog.MAX_FILE_CHARS} characters")
            }
            files += WorkFile(path = item.optString("path"), content = content)
        }
        val title = runCatching { WorkFiles.normalizeTitle(args.optString("title")) }
            .getOrElse { return invalid(it.message ?: "invalid title") }
        val normalized = runCatching { WorkFiles.normalize(files) }
            .getOrElse { return invalid(it.message ?: "invalid files") }
        val workId = args.optString("work_id").trim().takeIf { it.isNotEmpty() }

        val saved = runCatching {
            runBlocking(Dispatchers.IO) {
                if (workId == null) {
                    val work = WorkRepository.createWork(
                        title = title,
                        files = normalized,
                        conversationId = conversationId,
                    )
                    val version = WorkRepository.versions(work.id).firstOrNull()?.version ?: 1
                    SavedWork(work.id, work.title, version, work.currentVersionId.orEmpty())
                } else {
                    val version = WorkRepository.appendVersion(
                        workId = workId,
                        files = normalized,
                        title = title,
                    ) ?: return@runBlocking null
                    SavedWork(workId, title, version.version, version.id)
                }
            }
        }.getOrElse { error -> return failed(error) } ?: return notFound()

        val json = JSONObject()
            .put("ok", true)
            .put("code", "WORK_SHOWN")
            .put("work_id", saved.id)
            .put("title", saved.title)
            .put("version", saved.version)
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
                    "To revise it later, call show_work again with work_id \"${saved.id}\" and the complete file list of the new version.",
            )
        return AgentModelClient.ToolResult(
            content = json.toString(),
            command = WorkCardSnapshot(saved.id, saved.versionId, saved.version).encode(),
        )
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

    private data class SavedWork(val id: String, val title: String, val version: Int, val versionId: String)
}
