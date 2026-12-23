package io.github.luy.xiaoleai.agent.experience

import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.model.provider.AgentModelClient
import io.github.luy.xiaoleai.core.AppStrings
import io.github.luy.xiaoleai.data.model.ExperienceRecord
import io.github.luy.xiaoleai.data.repository.ExperienceRepository
import org.json.JSONArray
import org.json.JSONObject

/** 执行 `experience_write` 与 `experience_list`：读写经验库，来源任务/会话由运行时注入。 */
internal class ExperienceToolExecutor(
    private val conversationId: String?,
    private val runId: String?,
) {
    fun handles(name: String): Boolean = name in ExperienceToolCatalog.names

    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult = when (call.name) {
        ExperienceToolCatalog.LIST_TOOL_NAME -> list(call)
        else -> write(call)
    }

    private fun write(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrNull()
            ?: return invalid("arguments must be a JSON object with action")
        val action = args.optString("action").trim()
        return when (action) {
            "create" -> create(args)
            "verify" -> verify(args)
            "revoke" -> revoke(args)
            "reuse" -> reuse(args)
            else -> invalid("action must be create, verify, revoke or reuse")
        }
    }

    private fun create(args: JSONObject): AgentModelClient.ToolResult {
        val statement = args.optString("statement")
        if (statement.isBlank()) return invalid("statement is required for create")
        val record = ExperienceRepository.create(
            statement = statement,
            conditions = args.optString("conditions"),
            evidence = args.optString("evidence"),
            source = AppStrings.get(R.string.maple_experience_source_task, "任务复盘"),
            sourceTaskId = runId,
            sourceConversationId = conversationId,
        ) ?: return invalid("statement is required for create")
        return success(
            code = "EXPERIENCE_CREATED",
            message = AppStrings.get(R.string.maple_experience_result_created, "已记录待验证经验：%1\$s", record.statement),
            record = record,
            next = "Saved as a candidate. It is not considered verified until a test or check confirms it; call experience_write with action verify and the id once confirmed.",
        )
    }

    private fun verify(args: JSONObject): AgentModelClient.ToolResult {
        val id = args.optString("id").trim()
        if (id.isEmpty()) return invalid("id is required for verify")
        ExperienceRepository.get(id) ?: return missing()
        val updated = ExperienceRepository.verify(id, args.optString("evidence"))
            ?: return invalid(AppStrings.get(R.string.maple_experience_result_not_verifiable, "这条经验当前不能验证（只有待验证的经验可以）"))
        return success(
            code = "EXPERIENCE_VERIFIED",
            message = AppStrings.get(R.string.maple_experience_result_verified, "经验已验证"),
            record = updated,
            next = "This verified lesson can be reused by later tasks; record each adoption with action reuse.",
        )
    }

    private fun revoke(args: JSONObject): AgentModelClient.ToolResult {
        val id = args.optString("id").trim()
        if (id.isEmpty()) return invalid("id is required for revoke")
        val updated = ExperienceRepository.revoke(id) ?: return missing()
        return success(
            code = "EXPERIENCE_REVOKED",
            message = AppStrings.get(R.string.maple_experience_result_revoked, "经验已撤回"),
            record = updated,
            next = "Later tasks must stop using this lesson.",
        )
    }

    private fun reuse(args: JSONObject): AgentModelClient.ToolResult {
        val id = args.optString("id").trim()
        if (id.isEmpty()) return invalid("id is required for reuse")
        ExperienceRepository.get(id) ?: return missing()
        val updated = ExperienceRepository.recordReuse(id)
            ?: return invalid(AppStrings.get(R.string.maple_experience_result_not_reusable, "只有已验证的经验可以记录复用"))
        return success(
            code = "EXPERIENCE_REUSED",
            message = AppStrings.get(R.string.maple_experience_result_reused, "已记录一次经验复用"),
            record = updated,
            next = "If this experience turns out not to apply, use action revoke with the same id.",
        )
    }

    private fun list(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrDefault(JSONObject())
        val statusFilter = args.optString("status").trim().ifEmpty { "all" }
        val limit = args.optInt("limit", 30).coerceIn(1, 50)
        val items = ExperienceRepository.all()
            .filter { statusFilter == "all" || it.status.wire == statusFilter }
            .sortedByDescending { it.updatedAtMs }
            .take(limit)
        val array = JSONArray()
        items.forEach { record ->
            array.put(
                JSONObject()
                    .put("id", record.id)
                    .put("statement", record.statement)
                    .put("conditions", record.conditions)
                    .put("evidence", record.evidence)
                    .put("status", record.status.wire)
                    .put("reuse_count", record.reuseCount)
                    .put("updated_at_ms", record.updatedAtMs),
            )
        }
        val json = JSONObject()
            .put("ok", true)
            .put("code", "EXPERIENCE_LIST")
            .put("experiences", array)
            .put("message", AppStrings.get(R.string.maple_experience_list_result, "共 %1\$d 条经验", items.size))
            .put("next", "Use a verified experience only within its conditions and record reuse; do not treat candidates as settled.")
        return AgentModelClient.ToolResult(json.toString())
    }

    private fun success(
        code: String,
        message: String,
        record: ExperienceRecord,
        next: String,
    ): AgentModelClient.ToolResult = AgentModelClient.ToolResult(
        content = JSONObject()
            .put("ok", true)
            .put("code", code)
            .put("message", message)
            .put("experience", recordJson(record))
            .put("next", next)
            .toString(),
        command = ExperienceNoticeSnapshot(
            id = record.id,
            status = record.status.wire,
            statement = record.statement,
            conditions = record.conditions,
            reuseCount = record.reuseCount,
            action = code.removePrefix("EXPERIENCE_").lowercase(),
        ).encode(),
    )

    private fun recordJson(record: ExperienceRecord): JSONObject = JSONObject()
        .put("id", record.id)
        .put("statement", record.statement)
        .put("conditions", record.conditions)
        .put("evidence", record.evidence)
        .put("status", record.status.wire)
        .put("reuse_count", record.reuseCount)
        .put("revision", record.revision)
        .put("source", record.source)
        .put("updated_at_ms", record.updatedAtMs)

    private fun invalid(reason: String): AgentModelClient.ToolResult = AgentModelClient.ToolResult(
        JSONObject()
            .put("ok", false)
            .put("code", "EXPERIENCE_INVALID")
            .put("message", AppStrings.get(R.string.maple_experience_result_invalid, "经验记录未保存：%1\$s", reason))
            .put("next", "Nothing was saved. Fix the arguments and call experience_write again.")
            .toString(),
    )

    private fun missing(): AgentModelClient.ToolResult = AgentModelClient.ToolResult(
        JSONObject()
            .put("ok", false)
            .put("code", "EXPERIENCE_NOT_FOUND")
            .put("message", AppStrings.get(R.string.maple_experience_result_missing, "没有这条经验"))
            .put("next", "Call experience_list to get a valid id.")
            .toString(),
    )
}
