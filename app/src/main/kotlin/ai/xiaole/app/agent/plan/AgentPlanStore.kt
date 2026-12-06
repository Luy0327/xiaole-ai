package ai.xiaole.app.agent.plan

import org.json.JSONArray
import org.json.JSONObject

internal enum class AgentPlanStatus(val wire: String) {
    PENDING("pending"),
    IN_PROGRESS("in_progress"),
    COMPLETED("completed"),
    ;

    companion object {
        fun fromWire(value: String): AgentPlanStatus? = entries.firstOrNull { it.wire == value.trim().lowercase() }
    }
}

internal data class AgentPlanStep(val step: String, val status: AgentPlanStatus)

internal data class AgentPlan(val steps: List<AgentPlanStep>, val explanation: String?) {
    fun toJson(): JSONObject = JSONObject()
        .put("plan", JSONArray().also { array ->
            steps.forEach { step ->
                array.put(JSONObject().put("step", step.step).put("status", step.status.wire))
            }
        })
        .apply { explanation?.let { put("explanation", it) } }

    /** 压缩摘要后的计划块；保持简短，避免挤占摘要预算。 */
    fun reminderBlock(): String = buildString {
        appendLine("<current_plan>")
        steps.forEach { step ->
            appendLine(
                when (step.status) {
                    AgentPlanStatus.COMPLETED -> "[x] "
                    AgentPlanStatus.IN_PROGRESS -> "[>] "
                    AgentPlanStatus.PENDING -> "[ ] "
                } + step.step,
            )
        }
        append("</current_plan>")
    }
}

internal class AgentPlanValidationException(val code: String, message: String) : Exception(message)

/**
 * 每次 run 一份计划状态。计划只是工作记忆：不持久化，重启后由历史里的 `update_plan` 结果重建理解。
 * 压缩后由 [reminderBlock] 重新注入摘要，避免长任务在折叠历史后丢掉进度。
 */
internal class AgentPlanStore {
    private val lock = Any()
    private var plan: AgentPlan? = null

    fun update(args: JSONObject): JSONObject {
        val raw = args.optJSONArray("plan")
            ?: throw AgentPlanValidationException("INVALID_ARGUMENT", "plan 必须是数组")
        if (raw.length() > MAX_STEPS) {
            throw AgentPlanValidationException("INVALID_ARGUMENT", "计划最多 $MAX_STEPS 步")
        }
        val steps = ArrayList<AgentPlanStep>(raw.length())
        var inProgress = 0
        for (index in 0 until raw.length()) {
            val item = raw.optJSONObject(index)
                ?: throw AgentPlanValidationException("INVALID_ARGUMENT", "计划第 ${index + 1} 项必须是对象")
            val text = item.optString("step").trim()
            if (text.isEmpty()) {
                throw AgentPlanValidationException("INVALID_ARGUMENT", "计划第 ${index + 1} 项缺少 step")
            }
            if (text.length > MAX_STEP_CHARS) {
                throw AgentPlanValidationException("INVALID_ARGUMENT", "计划第 ${index + 1} 项超过 $MAX_STEP_CHARS 字符")
            }
            val status = AgentPlanStatus.fromWire(item.optString("status"))
                ?: throw AgentPlanValidationException(
                    "INVALID_ARGUMENT",
                    "计划第 ${index + 1} 项 status 必须是 pending、in_progress 或 completed",
                )
            if (status == AgentPlanStatus.IN_PROGRESS) inProgress++
            steps += AgentPlanStep(text, status)
        }
        if (inProgress > 1) {
            throw AgentPlanValidationException("INVALID_ARGUMENT", "同时最多只能有一项 in_progress")
        }
        val explanation = args.optString("explanation").trim().takeIf(String::isNotEmpty)?.also {
            if (it.length > MAX_EXPLANATION_CHARS) {
                throw AgentPlanValidationException(
                    "INVALID_ARGUMENT",
                    "explanation 超过 $MAX_EXPLANATION_CHARS 字符",
                )
            }
        }
        val next = AgentPlan(steps, explanation)
        synchronized(lock) { plan = next }
        return JSONObject()
            .put("ok", true)
            .put("tool", "update_plan")
            .put("plan", next.toJson().getJSONArray("plan"))
            .apply { explanation?.let { put("explanation", it) } }
    }

    fun current(): AgentPlan? = synchronized(lock) { plan }

    fun reminderBlock(): String? = synchronized(lock) {
        plan?.takeIf { it.steps.isNotEmpty() }?.reminderBlock()
    }

    fun clear() = synchronized(lock) { plan = null }

    private companion object {
        const val MAX_STEPS = 20
        const val MAX_STEP_CHARS = 300
        const val MAX_EXPLANATION_CHARS = 500
    }
}
