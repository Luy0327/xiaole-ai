package ai.xiaole.app.agent.runtime

/**
 * Chat Task 稳定身份（design_draft §5.1.1 R27/R28）。
 *
 * 一条持久化用户消息只对应一个 Chat Task；同一消息的重跑/编辑提交沿用同一 Task ID，
 * 各次执行的 runId 仍各自唯一；用户发送新消息（内容相同也算）创建新 Task。
 * 旧记录缺少关联时按 (conversationId, runId) 退化为单 Run Task，不按文本相似度猜测合并。
 */
internal object ChatTaskId {

    /** 稳定公式：`chat:<conversationId>:<originUserMessageId>`。 */
    fun of(conversationId: String, originUserMessageId: String): String =
        "chat:$conversationId:$originUserMessageId"

    /** 旧记录回退键：每个 Run 独立成 Task。与消息公式天然不冲突（前缀不同）。 */
    fun legacyFallback(conversationId: String, runId: String): String =
        "chat-legacy:$conversationId:$runId"
}
