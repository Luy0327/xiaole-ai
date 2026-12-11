package ai.xiaole.app.ui.components.pane

/**
 * 辅助栏内容类型（§13 宽屏规范）。
 *
 * 在 Expanded 模式（≥840dp）右侧辅助栏中显示。
 */
internal sealed class AuxiliaryContent {
    /**
     * 工作过程（Agent execution timeline）。
     * 显示 AgentActionReceipt 列表，最近的动作记录。
     */
    data class Process(val taskId: String? = null) : AuxiliaryContent()

    /**
     * 任务详情（Task detail）。
     * 显示任务配置、运行历史、控制按钮。
     */
    data class TaskDetail(val taskId: String, val runId: String? = null) : AuxiliaryContent()

    /**
     * 子代理（Subagents）。
     * 显示子代理配置、模型设置、能力列表。
     */
    data object Subagents : AuxiliaryContent()

    /**
     * 来源（Sources/References）。
     * 显示引用来源、文档链接、citations。
     */
    data class Sources(val conversationId: String? = null) : AuxiliaryContent()
}
