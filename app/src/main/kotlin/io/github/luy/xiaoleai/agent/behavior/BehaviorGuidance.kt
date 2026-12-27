package io.github.luy.xiaoleai.agent.behavior

import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentTaskMode

/** 把用户选择的行为模式与资源模式写成约束文本，随普通对话的系统上下文发送。 */
internal object BehaviorGuidance {
    fun build(settings: AgentBehaviorSettings): String = buildString {
        appendLine("行为模式：${behaviorLabel(settings.behaviorMode)}。${behaviorRule(settings.behaviorMode)}")
        appendLine("资源模式：${resourceLabel(settings.resourceMode)}。${resourceRule(settings.resourceMode)}")
        appendLine("任务模式：${taskLabel(settings.taskMode)}。${taskRule(settings.taskMode)}")
        val budget = settings.budget
        appendLine(
            "资源软预算：模型回合建议 ${budget.modelRounds?.toString() ?: "自动"}，同时运行子代理建议 " +
                (budget.maxConcurrentSubagents?.toString() ?: "自动") + "。达到建议值后先评估是否仍有必要继续，不要因预算提示把未完成目标判定为完成。",
        )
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
        AgentResourceMode.ECONOMY -> "优先使用较少的模型回合和子代理，走最短路径完成当前要求。"
        AgentResourceMode.DAILY -> "按任务需要使用模型回合和子代理，保持适度，不做无关扩展。"
        AgentResourceMode.AUTONOMOUS -> "允许在授权范围内自行安排更多模型回合和并行子代理，直到完成、受阻或用户暂停。"
    }

    private fun taskLabel(mode: AgentTaskMode): String = when (mode) {
        AgentTaskMode.GOAL -> "目标"
        AgentTaskMode.DEFAULT -> "默认"
        AgentTaskMode.PLAN -> "规划"
    }

    private fun taskRule(mode: AgentTaskMode): String = when (mode) {
        AgentTaskMode.GOAL -> "把下一条明确任务作为会话目标，持续核对完成条件；目标完成、受阻或用户暂停后停止。"
        AgentTaskMode.DEFAULT -> "完成当前请求后结束，不把普通消息自动变成持续目标。"
        AgentTaskMode.PLAN -> "先用任务列表拆成可核验步骤，再按计划自动推进并更新步骤状态。"
    }
}
