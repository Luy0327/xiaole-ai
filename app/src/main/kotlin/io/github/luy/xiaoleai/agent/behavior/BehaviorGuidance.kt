package io.github.luy.xiaoleai.agent.behavior

import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode

/** 把用户选择的行为模式与资源模式写成约束文本，随普通对话的系统上下文发送。 */
internal object BehaviorGuidance {
    fun build(settings: AgentBehaviorSettings): String = buildString {
        appendLine("行为模式：${behaviorLabel(settings.behaviorMode)}。${behaviorRule(settings.behaviorMode)}")
        appendLine("资源模式：${resourceLabel(settings.resourceMode)}。${resourceRule(settings.resourceMode)}")
        append("无论哪种模式：删除用户数据、支付、发布、扩大权限和高风险安装都要先确认；发送消息、修改已有项目和调用其他设备遵循单独授权；隐私对话不进入长期记忆、学习和跨设备同步。")
    }

    private fun behaviorLabel(mode: AgentBehaviorMode): String = when (mode) {
        AgentBehaviorMode.ASSISTANT -> "助手"
        AgentBehaviorMode.PARTNER -> "伙伴"
        AgentBehaviorMode.AUTONOMOUS -> "自主"
    }

    private fun behaviorRule(mode: AgentBehaviorMode): String = when (mode) {
        AgentBehaviorMode.ASSISTANT -> "只完成用户当前明确要求的事，不主动继续或扩展任务。"
        AgentBehaviorMode.PARTNER -> "完成当前任务后可以提出可行的下一步建议，但不擅自继续；对用户已设定的目标可以主动提醒进度。"
        AgentBehaviorMode.AUTONOMOUS -> "在用户已设定的目标和授权范围内，可以主动继续目标、检索、总结、创建文件和测试；超出授权的动作先询问。"
    }

    private fun resourceLabel(mode: AgentResourceMode): String = when (mode) {
        AgentResourceMode.ECONOMY -> "节能"
        AgentResourceMode.DAILY -> "日常"
        AgentResourceMode.AUTONOMOUS -> "自主"
    }

    private fun resourceRule(mode: AgentResourceMode): String = when (mode) {
        AgentResourceMode.ECONOMY -> "尽量少的模型回合、子代理和后台操作，优先最短路径完成当前要求。"
        AgentResourceMode.DAILY -> "在明确需要时使用子代理与工具，保持适度，不做无关的扩展操作。"
        AgentResourceMode.AUTONOMOUS -> "允许在授权范围内多步自主推进和并行子任务，仍受用户设定的目标与预算约束。"
    }
}
