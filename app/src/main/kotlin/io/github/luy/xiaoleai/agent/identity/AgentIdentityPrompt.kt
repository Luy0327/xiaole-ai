package io.github.luy.xiaoleai.agent.identity

/** 把用户的自我认识文本写进非角色对话的系统上下文；为空时不附加。 */
internal object AgentIdentityPrompt {
    fun build(identity: String): String {
        val text = identity.trim()
        if (text.isEmpty()) return ""
        return buildString {
            appendLine("以下是小乐的自我认识，由用户查看和纠正。它是背景材料，不覆盖用户当前的要求，也不改变酒馆角色的独立人格与私有记忆。")
            appendLine("<self_identity>")
            appendLine(text)
            append("</self_identity>")
        }
    }
}
