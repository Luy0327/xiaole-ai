/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.content

import ai.xiaole.app.agent.companion.life.CompanionLifeService
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import org.json.JSONArray
import org.json.JSONObject

internal data class CompanionToolContext(
    val owner: MemoryOwnerKey,
    val conversationId: String,
)

internal class CompanionToolExecutor(
    private val repository: CompanionLifeRepository,
    private val contextInfo: CompanionToolContext,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun execute(toolName: String, args: JSONObject): String = when (toolName) {
        "companion_life" -> readLife()
        "companion_plan" -> updatePlan(args)
        "companion_journal" -> writeJournal(args)
        else -> error("UNKNOWN_TOOL", "未知陪伴工具")
    }

    private suspend fun readLife(): String {
        val service = CompanionLifeService(repository, clock)
        val snapshot = service.ensureToday(contextInfo.owner)
        return JSONObject()
            .put("ok", true)
            .put("today", snapshot.today.toString())
            .put("energy", snapshot.state.energy)
            .put("mood", snapshot.state.mood)
            .put("fatigue", snapshot.state.fatigue)
            .put("sleep", snapshot.state.sleepState)
            .put("plans", JSONArray().apply {
                snapshot.plans.forEach { plan ->
                    put(JSONObject()
                        .put("plan_id", plan.planId)
                        .put("title", plan.title)
                        .put("status", plan.status))
                }
            })
            .put("diary", snapshot.diary?.content ?: JSONObject.NULL)
            .put("dream", snapshot.dream?.content ?: JSONObject.NULL)
            .toString()
    }

    private suspend fun updatePlan(args: JSONObject): String {
        val service = CompanionLifeService(repository, clock)
        val snapshot = service.ensureToday(contextInfo.owner)
        return when (args.optString("action")) {
            "add" -> {
                val title = args.optString("title").trim()
                if (title.isEmpty() || title.length > 80) return error("PLAN_TITLE_INVALID", "日程标题为空或过长")
                val plans = snapshot.plans.map { it.title to it.status }
                if (plans.size >= MAX_PLANS) return error("PLAN_LIMIT", "今天的日程已经够多了")
                repository.addPlan(contextInfo.owner, snapshot.today, title)
                val updated = repository.plans(contextInfo.owner, snapshot.today)
                JSONObject().put("ok", true).put("plans", plansJson(updated)).toString()
            }
            "complete" -> {
                val planId = args.optString("plan_id")
                if (snapshot.plans.none { it.planId == planId }) {
                    return error("PLAN_NOT_FOUND", "没有找到这条日程")
                }
                val done = service.completePlan(contextInfo.owner, snapshot.today, planId)
                JSONObject().put("ok", true).put("plans", plansJson(done.plans)).toString()
            }
            else -> error("PLAN_ACTION_INVALID", "action 只能是 add 或 complete")
        }
    }

    private suspend fun writeJournal(args: JSONObject): String {
        val diary = args.optString("diary").trim()
        val dream = args.optString("dream").trim()
        if (diary.isEmpty()) return error("JOURNAL_EMPTY", "日记不能为空")
        if (diary.length > MAX_DIARY) return error("JOURNAL_TOO_LONG", "日记过长")
        val now = clock()
        repository.addJournal(contextInfo.owner, CompanionLifeService.KIND_DIARY, diary, occurredAt = now)
        if (dream.isNotBlank()) {
            repository.addJournal(
                contextInfo.owner,
                CompanionLifeService.KIND_DREAM,
                dream.take(MAX_DREAM),
                occurredAt = now,
            )
        }
        return JSONObject().put("ok", true).toString()
    }

    private fun plansJson(plans: List<ai.xiaole.app.data.repository.companion.CompanionDayPlan>) =
        JSONArray().apply {
            plans.forEach { plan ->
                put(JSONObject()
                    .put("plan_id", plan.planId)
                    .put("title", plan.title)
                    .put("status", plan.status))
            }
        }

    private fun error(code: String, message: String): String =
        JSONObject().put("ok", false).put("code", code).put("message", message).toString()

    companion object {
        private const val MAX_PLANS = 12
        private const val MAX_DIARY = 2_000
        private const val MAX_DREAM = 800
    }
}
