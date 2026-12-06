package ai.xiaole.app.agent.model

import org.json.JSONArray

/**
 * 微压缩：不生成摘要，只把较早的工具输出折叠成占位文本。
 *
 * 与整段摘要互补：先丢最占空间、最容易重新取得的内容（工具结果），保留最近若干轮完整上下文；
 * 消息本身不删除，`tool_call_id` 配对不变，因此不会破坏 Provider 协议或 signed tool context。
 * 当前计划 (`update_plan`) 的结果不折叠，避免长任务在两次压缩之间丢掉进度。
 */
internal object AgentMicroCompactor {
    const val KEEP_USER_TURNS = 4
    const val FOLDED_TEXT =
        "[早前工具输出已折叠以节省上下文；需要时重新调用工具，或用 conversation_history 检索原文]"
    private const val MIN_FOLD_CHARS = 300

    fun prune(messages: JSONArray, systemCount: Int, keepUserTurns: Int = KEEP_USER_TURNS): Int {
        val cut = cutIndex(messages, systemCount, keepUserTurns) ?: return 0
        var folded = 0
        for (index in systemCount until cut) {
            val message = messages.optJSONObject(index) ?: continue
            if (message.optString("role") != "tool") continue
            val content = message.optString("content")
            if (content.length <= MIN_FOLD_CHARS) continue
            if (content == FOLDED_TEXT) continue
            if (content.contains("\"tool\":\"update_plan\"") || content.contains("\"tool\": \"update_plan\"")) continue
            message.put("content", FOLDED_TEXT)
            message.put("_xiaole_folded", true)
            folded++
        }
        return folded
    }

    /** 最近的 [keepUserTurns] 个用户轮次保持完整；返回更早历史之后的下标。 */
    private fun cutIndex(messages: JSONArray, systemCount: Int, keepUserTurns: Int): Int? {
        if (keepUserTurns <= 0) return messages.length()
        var seen = 0
        for (index in messages.length() - 1 downTo systemCount) {
            val message = messages.optJSONObject(index) ?: continue
            if (message.optString("role") != "user") continue
            if (message.optBoolean("_xiaole_observation") || message.optBoolean("_xiaole_context_notice")) continue
            seen++
            if (seen == keepUserTurns) return index
        }
        return null
    }
}
