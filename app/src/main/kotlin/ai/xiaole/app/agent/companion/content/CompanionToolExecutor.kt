/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.content

import ai.xiaole.app.agent.companion.life.CompanionLifeService
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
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
    private val growth: CompanionGrowthRepository? = null,
    private val random: () -> Int = { (0 until 3).random() },
) {
    suspend fun execute(toolName: String, args: JSONObject): String = when (toolName) {
        "companion_life" -> readLife()
        "companion_plan" -> updatePlan(args)
        "companion_journal" -> writeJournal(args)
        "companion_together" -> together(args)
        "companion_game" -> game(args)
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

    private suspend fun together(args: JSONObject): String {
        val activity = args.optString("activity").trim()
        if (activity !in TOGETHER_ACTIVITIES) return error("TOGETHER_ACTIVITY_INVALID", "未知的活动类型")
        val note = args.optString("note").trim().take(200)
        val label = TOGETHER_LABELS.getValue(activity)
        val summary = if (note.isEmpty()) "一起$label" else "一起$label：$note"
        growth?.add(contextInfo.owner, CompanionGrowthRepository.KIND_TOGETHER, summary, importance = 30)
        return JSONObject().put("ok", true).put("activity", activity).put("summary", summary).toString()
    }

    private suspend fun game(args: JSONObject): String {
        val move = args.optString("move").trim()
        if (move !in GAME_MOVES) return error("GAME_MOVE_INVALID", "只能出 rock、paper 或 scissors")
        val roleMove = GAME_MOVES[random().coerceIn(0, GAME_MOVES.lastIndex)]
        val outcome = when {
            move == roleMove -> "draw"
            beats(move, roleMove) -> "win"
            else -> "lose"
        }
        growth?.add(
            contextInfo.owner,
            CompanionGrowthRepository.KIND_GAME,
            "和用户玩了一局猜拳：${moveLabel(move)} 对 ${moveLabel(roleMove)}，$outcome",
            importance = 15,
        )
        return JSONObject()
            .put("ok", true)
            .put("user_move", move)
            .put("role_move", roleMove)
            .put("outcome", outcome)
            .toString()
    }

    private fun beats(left: String, right: String): Boolean =
        (left == "rock" && right == "scissors") ||
            (left == "scissors" && right == "paper") ||
            (left == "paper" && right == "rock")

    private fun moveLabel(move: String): String = when (move) {
        "rock" -> "石头"
        "paper" -> "布"
        else -> "剪刀"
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
        private val TOGETHER_ACTIVITIES = setOf("listen_music", "walk", "read", "watch", "cook", "chat")
        private val TOGETHER_LABELS = mapOf(
            "listen_music" to "听歌",
            "walk" to "散步",
            "read" to "看书",
            "watch" to "看片",
            "cook" to "做饭",
            "chat" to "聊天",
        )
        private val GAME_MOVES = listOf("rock", "paper", "scissors")
        private const val MAX_PLANS = 12
        private const val MAX_DIARY = 2_000
        private const val MAX_DREAM = 800
    }
}
