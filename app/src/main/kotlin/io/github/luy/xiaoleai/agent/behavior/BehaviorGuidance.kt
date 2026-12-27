package io.github.luy.xiaoleai.agent.behavior

import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentTaskMode

/** 把用户选择的行为模式与资源模式写成约束文本，随普通对话的系统上下文发送。 */
internal object BehaviorGuidance {
    fun build(settings: AgentBehaviorSettings): String = buildString {
        appendLine("行为模式：${behaviorLabel(settings.behaviorMode)}。${behaviorRule(settings.behaviorMode)}")
        appendLine("执行方式：${taskLabel(settings.taskMode)}。${taskRule(settings.taskMode)}")
        appendLine("资源模式：${resourceLabel(settings.resourceMode)}。${resourceRule(settings.resourceMode)}")
        appendLine("根据任务进展自行安排模型回合和子代理并发。资源模式不改变授权范围和完成标准，不能因为节约资源而提前结束未完成的任务。")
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
        AgentResourceMode.UNLIMITED -> "无限"
    }

    private fun resourceRule(mode: AgentResourceMode): String = when (mode) {
        AgentResourceMode.ECONOMY -> "优先使用较少的模型回合和子代理，走最短路径完成当前要求。"
        AgentResourceMode.DAILY -> "按任务需要使用模型回合和子代理，保持适度，不做无关扩展。"
        AgentResourceMode.UNLIMITED -> "以完成和验证任务为先，需要时可继续深入或并行处理，不预设回合或并发配额。"
    }

    private fun taskLabel(mode: AgentTaskMode): String = when (mode) {
        AgentTaskMode.GOAL -> "目标"
        AgentTaskMode.DEFAULT -> "默认"
        AgentTaskMode.PLAN -> "规则"
    }

    private fun taskRule(mode: AgentTaskMode): String = when (mode) {
        AgentTaskMode.GOAL -> "按当前会话目标持续核对完成条件；目标完成、受阻或用户暂停后停止。"
        AgentTaskMode.DEFAULT -> "完成当前请求后结束，不把普通消息自动变成持续目标。"
        AgentTaskMode.PLAN -> "先用任务列表拆成可核验步骤，再按计划自动推进并更新步骤状态。"
    }
}
