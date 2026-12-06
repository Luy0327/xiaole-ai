package ai.xiaole.app.agent.harness

import org.json.JSONObject

internal enum class ToolStatus { OK, ERROR, UNKNOWN }

/**
 * 可恢复性是结果语义的核心：错误要告诉模型下一步做什么，截断要给完整输出的出口。
 * 只有两个出口都不可用时才算 ABORT。
 */
internal enum class ToolRetryHint(val instruction: String) {
    RE_READ("The file changed or the match is stale. Read the file again before retrying."),
    RE_OBSERVE("The screen state is stale. Call observe_screen again before acting."),
    FIX_ARGUMENTS("Fix the arguments and retry; do not repeat the same call unchanged."),
    RETRY("Retry once; if it fails again, report the failure instead of looping."),
    ABORT("Do not retry this call."),
}

/**
 * 工具结果的执行层事实。执行器只填事实，投影决定怎么讲给模型看；
 * [raw] 保留原始输出，手机 profile 原样返回，保证迁移期间行为不变。
 */
internal data class CanonicalToolResult(
    val tool: String,
    val status: ToolStatus,
    val raw: String,
    val text: String,
    val payload: JSONObject? = null,
    val code: String? = null,
    val message: String? = null,
    val truncated: Boolean = false,
    val fullOutputPath: String? = null,
    val nextOffsetBytes: Long? = null,
    val nextCursor: String? = null,
    val retryHint: ToolRetryHint? = null,
    val observationId: String? = null,
) {
    companion object {
        private val FULL_OUTPUT_KEYS = listOf("full_output_path", "output_path", "log_path")

        /**
         * 兼容现有工具返回的 JSON 信封。非 JSON 输出按成功处理并原样保留；
         * [ok] 缺省视为成功，避免把没有信封的纯文本误判为失败。
         */
        fun fromLegacy(tool: String, content: String): CanonicalToolResult {
            val payload = runCatching { JSONObject(content) }.getOrNull()
                ?: return CanonicalToolResult(tool, ToolStatus.OK, content, content)
            val ok = payload.optBoolean("ok", true)
            val code = payload.optString("code").takeIf(String::isNotBlank)
            return CanonicalToolResult(
                tool = tool,
                status = if (ok) ToolStatus.OK else ToolStatus.ERROR,
                raw = content,
                text = primaryText(payload) ?: content,
                payload = payload,
                code = code,
                message = payload.optString("message").takeIf(String::isNotBlank),
                truncated = payload.optBoolean("truncated") || payload.optBoolean("output_truncated"),
                fullOutputPath = FULL_OUTPUT_KEYS.firstNotNullOfOrNull { key ->
                    payload.optString(key).takeIf(String::isNotBlank)
                },
                nextOffsetBytes = payload.optLong("next_offset_bytes")
                    .takeIf { payload.has("next_offset_bytes") },
                nextCursor = payload.optString("next_cursor").takeIf(String::isNotBlank),
                retryHint = if (ok) null else hintFor(code),
                observationId = payload.optString("observation_id").takeIf(String::isNotBlank),
            )
        }

        private fun hintFor(code: String?): ToolRetryHint = when (code) {
            "FILE_CHANGED", "MATCH_NOT_FOUND", "AMBIGUOUS_MATCH", "NOT_REGULAR_FILE",
            "STALE_CURSOR", "BINARY_FILE", "FILE_NOT_FOUND",
            -> ToolRetryHint.RE_READ

            "NO_OBSERVATION", "OBSERVATION_EXPIRED", "STALE_OBSERVATION",
            "ACTION_OUTCOME_UNKNOWN", "DIRECTION_MISMATCH", "DISPLAY_UNAVAILABLE",
            "ACCESSIBILITY_UNAVAILABLE",
            -> ToolRetryHint.RE_OBSERVE

            "INVALID_ARGUMENT", "EMPTY_MATCH", "UNKNOWN_TOOL",
            -> ToolRetryHint.FIX_ARGUMENTS

            "TOOL_DISABLED", "TERMINAL_TOOLS_DISABLED", "BROWSER_TOOLS_DISABLED",
            "ROOT_REQUIRED", "MEMORY_DISABLED", "REAL_MEMORY_READ_ONLY",
            "FILE_ACCESS_DENIED", "FILE_TOO_LARGE", "CONTENT_TOO_LARGE", "FILE_OUTPUT_LIMIT",
            -> ToolRetryHint.ABORT

            else -> ToolRetryHint.RETRY
        }

        private fun primaryText(payload: JSONObject): String? {
            val stdout = payload.stringOrNull("stdout")
            if (stdout != null) {
                val stderr = payload.stringOrNull("stderr")
                return if (stderr.isNullOrBlank()) stdout else stdout + "\n[stderr]\n" + stderr
            }
            payload.stringOrNull("output")?.let { return it }
            payload.stringOrNull("content")?.let { return it }
            return null
        }

        private fun JSONObject.stringOrNull(key: String): String? =
            if (has(key) && !isNull(key)) optString(key).takeIf(String::isNotEmpty) else null
    }
}
