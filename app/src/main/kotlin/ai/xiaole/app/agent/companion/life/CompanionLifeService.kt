/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.life

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.companion.CompanionDayPlan
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
import ai.xiaole.app.data.repository.companion.CompanionJournal
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import ai.xiaole.app.data.repository.companion.CompanionLifeState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 角色生活状态的推进与提示块生成。
 *
 * 时间推进是确定性的：睡眠时段恢复精力，清醒时段缓慢消耗；不依赖模型，
 * 因此断网或没有 Provider 时角色状态仍然连续。日程只在当天为空时播种，
 * 用户或后续模型改动过的日程不会被覆盖。
 */
internal class CompanionLifeService(
    private val repository: CompanionLifeRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val growth: CompanionGrowthRepository? = null,
) {
    data class Snapshot(
        val state: CompanionLifeState,
        val plans: List<CompanionDayPlan>,
        val diary: CompanionJournal?,
        val dream: CompanionJournal?,
        val today: LocalDate,
    )

    suspend fun ensureToday(owner: MemoryOwnerKey, now: Long = clock()): Snapshot {
        val today = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone)
        val advanced = advance(repository.ensureState(owner), now)
        val persisted = if (advanced != repository.state(owner)) {
            repository.saveState(advanced)
        } else {
            advanced
        }
        val existing = repository.plans(owner, today)
        val plans = if (existing.isEmpty()) {
            repository.replacePlans(owner, today, seedPlans(owner, today).map { it to "planned" })
        } else {
            existing
        }
        return Snapshot(
            state = persisted,
            plans = plans,
            diary = repository.journals(owner, KIND_DIARY, 1).firstOrNull(),
            dream = repository.journals(owner, KIND_DREAM, 1).firstOrNull(),
            today = today,
        )
    }

    suspend fun completePlan(owner: MemoryOwnerKey, date: LocalDate, planId: String): Snapshot {
        val target = repository.plans(owner, date).firstOrNull { it.planId == planId }
        if (target != null) {
            val completing = target.status != "done"
            repository.updatePlanStatus(
                owner = owner,
                date = date,
                planId = planId,
                status = if (completing) "done" else "planned",
            )
            if (completing) growth?.recordPlanCompleted(owner, target.title)
        }
        return ensureToday(owner)
    }

    internal fun advance(state: CompanionLifeState, now: Long): CompanionLifeState {
        val elapsedMinutes = ((now - state.updatedAt).coerceAtLeast(0L) / 60_000L).toInt()
        if (elapsedMinutes == 0) return state
        val localHour = LocalTime.ofInstant(Instant.ofEpochMilli(now), zone).hour
        val sleeping = isSleeping(localHour)
        // 每 10 分钟作为一个推进步，避免长时间离线后数值跳变过大。
        val steps = (elapsedMinutes / 10).coerceAtMost(MAX_STEPS)
        if (steps == 0) return state.copy(updatedAt = now)
        var energy = state.energy
        var mood = state.mood
        var fatigue = state.fatigue
        repeat(steps) {
            if (sleeping) {
                energy = (energy + 1).coerceAtMost(100)
                fatigue = (fatigue - 2).coerceAtLeast(0)
            } else {
                energy = (energy - 1).coerceAtLeast(0)
                fatigue = (fatigue + 1).coerceAtMost(100)
            }
            if (fatigue > 70) mood = (mood - 1).coerceAtLeast(0)
            if (energy > 70) mood = (mood + 1).coerceAtMost(100)
            if (energy < 20) mood = (mood - 1).coerceAtLeast(0)
        }
        // 心情缓慢回到基线，除非明显疲惫或精力充足。
        mood = if (fatigue in 30..70 && energy in 30..70) {
            mood + if (mood < 60) 1 else if (mood > 60) -1 else 0
        } else {
            mood
        }
        val wokeAt = when {
            state.sleepState == SLEEPING && !sleeping -> now
            else -> state.wokeAt
        }
        return state.copy(
            energy = energy,
            mood = mood,
            fatigue = fatigue,
            sleepState = if (sleeping) SLEEPING else AWAKE,
            wokeAt = wokeAt,
            updatedAt = now,
        )
    }

    internal fun seedPlans(owner: MemoryOwnerKey, date: LocalDate): List<String> {
        val seed = (owner.value.hashCode() * 31 + date.toEpochDay().toInt()) and Int.MAX_VALUE
        val routines = if (owner.value == MemoryOwnerKey.Assistant.value) {
            ASSISTANT_ROUTINES
        } else {
            CHARACTER_ROUTINES
        }
        val start = seed % routines.size
        return List(PLAN_COUNT) { index -> routines[(start + index) % routines.size] }
    }

    fun buildPromptBlock(snapshot: Snapshot): String {
        val state = snapshot.state
        val builder = StringBuilder()
        builder.append("<role_life>\n")
        builder.append("date=").append(snapshot.today).append('\n')
        builder.append("energy=").append(state.energy)
        builder.append(" mood=").append(state.mood)
        builder.append(" sleep=").append(state.sleepState)
        builder.append(" fatigue=").append(state.fatigue).append('\n')
        toneGuidance(state)?.let { builder.append("tone=").append(it).append('\n') }
        if (snapshot.plans.isNotEmpty()) {
            builder.append("today:\n")
            snapshot.plans.take(MAX_PROMPT_PLANS).forEach { plan ->
                builder.append("- ").append(escape(plan.title))
                if (plan.status == "done") builder.append(" (done)")
                builder.append('\n')
            }
        }
        snapshot.diary?.let {
            builder.append("diary: ").append(escape(it.content.take(MAX_JOURNAL_CHARS))).append('\n')
        }
        snapshot.dream?.let {
            builder.append("dream: ").append(escape(it.content.take(MAX_JOURNAL_CHARS))).append('\n')
        }
        builder.append("</role_life>")
        return builder.toString()
    }

    private fun toneGuidance(state: CompanionLifeState): String? = when {
        state.sleepState == CompanionLifeService.SLEEPING -> "正在睡觉，回复可以短而含糊"
        state.energy < 30 -> "精力低，语气慢一点，少铺陈"
        state.fatigue > 70 -> "有点累，别写太长"
        state.mood < 35 -> "情绪低，先接住对方，少讲道理"
        state.mood > 75 && state.energy > 60 -> "状态不错，语气可以轻快一点"
        else -> null
    }

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\n", " ")

    companion object {
        const val KIND_DIARY = "diary"
        const val KIND_DREAM = "dream"
        const val AWAKE = "awake"
        const val SLEEPING = "sleeping"

        private const val MAX_STEPS = 144
        private const val PLAN_COUNT = 5
        private const val MAX_PROMPT_PLANS = 6
        private const val MAX_JOURNAL_CHARS = 400

        private val ASSISTANT_ROUTINES = listOf(
            "起床，拉开窗帘",
            "给自己泡一杯茶",
            "整理今天的待办",
            "安静地读一会儿书",
            "准备一顿简单的午饭",
            "在窗边发一会儿呆",
            "整理房间",
            "写下今天的心情",
            "散步，看看天气",
            "晚上放松，早点休息",
        )

        private val CHARACTER_ROUTINES = listOf(
            "赖床，听一会儿窗外的声音",
            "慢慢吃早餐",
            "整理房间和书桌",
            "出门散步",
            "读几页书或写点东西",
            "准备午饭",
            "午后小憩",
            "做点喜欢的小事",
            "看夕阳或天气",
            "写日记",
            "晚上放松",
        )

        fun isSleeping(hour: Int): Boolean = hour >= 23 || hour < 7
    }
}
