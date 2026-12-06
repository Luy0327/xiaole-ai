package ai.xiaole.app.agent.harness

import org.json.JSONArray
import org.json.JSONObject

/**
 * 工具结果的模型可见格式。
 *
 * 唯一的例外是新工具的文本化输出：`apply_patch` 与 `update_plan` 的结果是给模型读的状态摘要，
 * 不是给程序解析的信封。既有文件与终端工具继续返回原有 JSON 合同，避免破坏手机提示里的字段约定。
 */
internal object ToolResultProjector {
    private val TEXT_TOOLS = setOf("apply_patch", "update_plan")

    fun project(tool: String, content: String): String =
        if (tool in TEXT_TOOLS) {
            TextToolResultProjection.format(CanonicalToolResult.fromLegacy(tool, content))
        } else {
            content
        }
}

internal object TextToolResultProjection {
    fun format(result: CanonicalToolResult): String {
        if (result.payload == null) return result.raw
        // 命令以非零退出码结束时 ok=false，但 stdout/exit_code 仍是有效结果。
        val commandFailure = result.status != ToolStatus.OK &&
            result.code == null && result.payload?.has("stdout") == true
        val body = if (result.status != ToolStatus.OK && !commandFailure) {
            errorText(result)
        } else {
            when (result.tool) {
                "apply_patch" -> patchSummary(result.payload)
                "update_plan" -> planSummary(result.payload)
                else -> result.text
            }.trimEnd()
        }
        return buildString {
            append(body)
            if (result.truncated) {
                if (isNotEmpty()) append('\n')
                append(truncationFooter(result))
            }
        }
    }

    private fun errorText(result: CanonicalToolResult): String = buildString {
        append("Error: ")
        append(result.message ?: result.code ?: "tool failed")
        if (result.code != null && result.message != null) append(" [").append(result.code).append(']')
        if (result.status == ToolStatus.UNKNOWN) append(" (outcome unknown; re-check state before retrying)")
        result.retryHint?.let { append('\n').append("Hint: ").append(it.instruction) }
    }

    private fun truncationFooter(result: CanonicalToolResult): String {
        result.fullOutputPath?.let { return "<output truncated; full output: $it>" }
        result.nextOffsetBytes?.let { return "<output truncated; continue with offset_bytes=$it>" }
        result.nextCursor?.let { return "<output truncated; continue with cursor=$it>" }
        return "<output truncated>"
    }

    private fun patchSummary(payload: JSONObject?): String {
        val data = payload ?: return ""
        val files = data.optJSONArray("files") ?: return data.optString("message")
        val head = "Applied ${data.optInt("operations", files.length())} file operation(s)."
        val entries = (0 until files.length()).mapNotNull { index ->
            val file = files.optJSONObject(index) ?: return@mapNotNull null
            buildString {
                append(file.optString("action")).append(' ').append(file.optString("path"))
                val added = file.optInt("added_lines", 0)
                val removed = file.optInt("removed_lines", 0)
                if (added != 0 || removed != 0) append(" (+").append(added).append(" -").append(removed).append(')')
            }
        }
        return (listOf(head) + entries).joinToString("\n")
    }

    private fun planSummary(payload: JSONObject?): String {
        val data = payload ?: return ""
        val steps = data.optJSONArray("plan") ?: return data.optString("message")
        if (steps.length() == 0) return "Plan cleared."
        val rendered = (0 until steps.length()).mapNotNull { index ->
            val step = steps.optJSONObject(index) ?: return@mapNotNull null
            val mark = when (step.optString("status")) {
                "completed" -> "[x]"
                "in_progress" -> "[>]"
                else -> "[ ]"
            }
            "$mark ${step.optString("step")}"
        }
        val explanation = data.optString("explanation").takeIf(String::isNotBlank)
        return buildString {
            append("Plan updated:\n")
            append(rendered.joinToString("\n"))
            explanation?.let { append("\n").append(it) }
        }
    }
}
