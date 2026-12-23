package io.github.luy.xiaoleai.agent.memory

import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.model.provider.AgentModelClient
import io.github.luy.xiaoleai.core.AppStrings
import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.data.repository.MemoryRecordRepository
import org.json.JSONArray
import org.json.JSONObject

/** 执行 `memory_record_write` 与 `memory_record_list`：读写结构化记忆，来源会话/任务由运行时注入。 */
internal class MemoryRecordToolExecutor(
    private val conversationId: String?,
    private val runId: String?,
) {
    fun handles(name: String): Boolean = name in MemoryRecordToolCatalog.names

    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult = when (call.name) {
        MemoryRecordToolCatalog.LIST_TOOL_NAME -> list(call)
        else -> write(call)
    }

    private fun write(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrNull()
            ?: return invalid("arguments must be a JSON object with action")
        return when (args.optString("action").trim()) {
            "create" -> create(args)
            "correct" -> correct(args)
            "forget" -> forget(args)
            else -> invalid("action must be create, correct or forget")
        }
    }

    private fun create(args: JSONObject): AgentModelClient.ToolResult {
        val kind = MemoryKind.fromWire(args.optString("kind"))
            ?: return invalid("kind is required for create")
        val origin = MemoryOrigin.fromWire(args.optString("origin"))
            ?: return invalid("origin is required for create")
        val record = MemoryRecordRepository.create(
            kind = kind,
            text = args.optString("text"),
            conditions = args.optString("conditions"),
            origin = origin,
            sourceConversationId = conversationId,
            sourceTaskId = runId,
        ) ?: return invalid("text is required for create")
        return success(
            code = "MEMORY_RECORD_CREATED",
            message = AppStrings.get(R.string.maple_memory_record_created, "已记录一条%1\$s记忆", kindLabel(kind)),
            record = record,
            next = "Saved. Its id is in the result; use correct or forget with that id if it later proves wrong or should stop being used.",
        )
    }

    private fun correct(args: JSONObject): AgentModelClient.ToolResult {
        val id = args.optString("id").trim()
        if (id.isEmpty()) return invalid("id is required for correct")
        val origin = args.optString("origin").takeIf { it.isNotBlank() }?.let {
            MemoryOrigin.fromWire(it) ?: return invalid("origin must be user_stated, tool_observed or model_inferred")
        }
        val updated = MemoryRecordRepository.correct(
            id = id,
            text = args.optString("text").takeIf { it.isNotBlank() },
            conditions = args.optString("conditions").takeIf { it.isNotBlank() },
            origin = origin,
        )
        if (updated == null) {
            return if (MemoryRecordRepository.get(id) == null) missing() else invalid("give text, conditions or origin to correct")
        }
        return success(
            code = "MEMORY_RECORD_CORRECTED",
            message = AppStrings.get(R.string.maple_memory_record_corrected, "已纠正这条记忆（第 %1\$d 版）", updated.revision),
            record = updated,
            next = "The revision is bumped. Later reads use the revised content.",
        )
    }

    private fun forget(args: JSONObject): AgentModelClient.ToolResult {
        val id = args.optString("id").trim()
        if (id.isEmpty()) return invalid("id is required for forget")
        val updated = MemoryRecordRepository.forget(id) ?: return missing()
        return success(
            code = "MEMORY_RECORD_FORGOTTEN",
            message = AppStrings.get(R.string.maple_memory_record_forgotten, "已遗忘这条记忆"),
            record = updated,
            next = "It stays in the library as forgotten but is no longer put into task context.",
        )
    }

    private fun list(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrDefault(JSONObject())
        val kindFilter = args.optString("kind").trim().ifEmpty { "all" }
        val statusFilter = args.optString("status").trim().ifEmpty { "active" }
        val query = args.optString("query").trim()
        val limit = args.optInt("limit", 50).coerceIn(1, 100)
        val items = MemoryRecordRepository.all()
            .filter { kindFilter == "all" || it.kind.wire == kindFilter }
            .filter { statusFilter == "all" || it.status.wire == statusFilter }
            .filter { query.isEmpty() || it.text.contains(query, ignoreCase = true) || it.conditions.contains(query, ignoreCase = true) }
            .sortedByDescending { it.updatedAtMs }
            .take(limit)
        val array = JSONArray()
        items.forEach { record -> array.put(recordJson(record)) }
        val json = JSONObject()
            .put("ok", true)
            .put("code", "MEMORY_RECORD_LIST")
            .put("records", array)
            .put("message", AppStrings.get(R.string.maple_memory_record_list_result, "共 %1\$d 条记忆", items.size))
            .put("next", "Treat user_stated as what the user said, tool_observed as observed, model_inferred as a guess. Correct stale entries instead of adding duplicates.")
        return AgentModelClient.ToolResult(json.toString())
    }

    private fun success(
        code: String,
        message: String,
        record: MemoryRecord,
        next: String,
    ): AgentModelClient.ToolResult = AgentModelClient.ToolResult(
        JSONObject()
            .put("ok", true)
            .put("code", code)
            .put("message", message)
            .put("record", recordJson(record))
            .put("next", next)
            .toString(),
    )

    private fun recordJson(record: MemoryRecord): JSONObject = JSONObject()
        .put("id", record.id)
        .put("kind", record.kind.wire)
        .put("text", record.text)
        .put("conditions", record.conditions)
        .put("origin", record.origin.wire)
        .put("status", record.status.wire)
        .put("revision", record.revision)
        .put("updated_at_ms", record.updatedAtMs)

    private fun kindLabel(kind: MemoryKind): String = when (kind) {
        MemoryKind.WORKING -> AppStrings.get(R.string.maple_memory_kind_working, "工作")
        MemoryKind.EPISODIC -> AppStrings.get(R.string.maple_memory_kind_episodic, "情景")
        MemoryKind.FACT -> AppStrings.get(R.string.maple_memory_kind_fact, "事实")
        MemoryKind.KNOWLEDGE -> AppStrings.get(R.string.maple_memory_kind_knowledge, "知识")
        MemoryKind.PROCEDURE -> AppStrings.get(R.string.maple_memory_kind_procedure, "程序")
        MemoryKind.REFLECTION -> AppStrings.get(R.string.maple_memory_kind_reflection, "反思")
        MemoryKind.SELF -> AppStrings.get(R.string.maple_memory_kind_self, "自我")
    }

    private fun invalid(reason: String): AgentModelClient.ToolResult = AgentModelClient.ToolResult(
        JSONObject()
            .put("ok", false)
            .put("code", "MEMORY_RECORD_INVALID")
            .put("message", AppStrings.get(R.string.maple_memory_record_invalid, "记忆未保存：%1\$s", reason))
            .put("next", "Nothing was saved. Fix the arguments and call memory_record_write again, or memory_record_list to get a valid id.")
            .toString(),
    )

    private fun missing(): AgentModelClient.ToolResult = AgentModelClient.ToolResult(
        JSONObject()
            .put("ok", false)
            .put("code", "MEMORY_RECORD_NOT_FOUND")
            .put("message", AppStrings.get(R.string.maple_memory_record_missing, "没有这条记忆"))
            .put("next", "Call memory_record_list to get a valid id.")
            .toString(),
    )
}
