/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.proactive

import ai.xiaole.app.agent.companion.life.CompanionLifeService
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.companion.CompanionProactiveLogEntity
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

internal enum class ProactiveKind {
    ANNIVERSARY,
    UNFINISHED,
    MORNING,
    EVENING,
    PLAN,
    REMINISCENCE,
}

internal data class ProactiveContext(
    val lastUserMessage: String? = null,
    val lastUserMessageAt: Long? = null,
    val lastMessageWasUser: Boolean = false,
)

internal data class ProactiveCandidate(
    val kind: ProactiveKind,
    val text: String,
    val source: String,
    val reason: String,
)

internal data class ProactivePolicy(
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val minIntervalMs: Long = 4 * 60 * 60 * 1000L,
    val dailyBudget: Int = 3,
    val wakeGraceMs: Long = 30 * 60 * 1000L,
)

internal sealed interface ProactiveDecision {
    data class Send(val candidate: ProactiveCandidate) : ProactiveDecision
    data class Skip(val reason: String) : ProactiveDecision
}

/**
 * 主动联系候选与闸门。
 *
 * 所有候选都必须来自本地已经存在的生活/关系数据；没有 Provider 也能工作。
 * 发送前统一经过睡眠、免打扰、冷却和每日预算四道闸门，并留下可解释的来源。
 */
internal class CompanionProactiveEngine(
    private val lifeRepository: CompanionLifeRepository,
    private val relationshipRepository: CompanionRelationshipRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val contextProvider: suspend (MemoryOwnerKey) -> ProactiveContext = { ProactiveContext() },
) {
    suspend fun nextCandidate(
        owner: MemoryOwnerKey,
        now: Long = clock(),
        policy: ProactivePolicy = ProactivePolicy(),
        context: ProactiveContext = ProactiveContext(),
    ): ProactiveDecision {
        val local = LocalTime.ofInstant(Instant.ofEpochMilli(now), zone)
        val today = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone)
        val life = CompanionLifeService(lifeRepository, clock = { now }, zone = zone)
            .ensureToday(owner, now)
        if (life.state.sleepState == CompanionLifeService.SLEEPING) {
            return ProactiveDecision.Skip("sleeping")
        }
        if (life.state.wokeAt > 0 && now - life.state.wokeAt < policy.wakeGraceMs) {
            return ProactiveDecision.Skip("wake_grace")
        }
        if (isQuietHour(local.hour, policy)) return ProactiveDecision.Skip("quiet_hours")
        val lastDelivered = relationshipRepository.deliveredLogs(owner, 20)
        val lastAt = lastDelivered.maxOfOrNull { it.deliveredAt } ?: 0L
        if (now - lastAt < policy.minIntervalMs) return ProactiveDecision.Skip("cooldown")
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val deliveredToday = relationshipRepository.deliveredCountSince(owner, dayStart)
        if (deliveredToday >= policy.dailyBudget) return ProactiveDecision.Skip("budget")
        val sentKinds = lastDelivered
            .filter { it.deliveredAt >= dayStart }
            .map { it.kind }
            .toSet()
        val context = contextProvider(owner)
        val candidate = buildCandidate(owner, life, local.hour, today, sentKinds, context, now)
            ?: return ProactiveDecision.Skip("no_candidate")
        val message = selfCheck(candidate) ?: return ProactiveDecision.Skip("self_check")
        return ProactiveDecision.Send(message)
    }

    internal fun unfinishedCandidate(
        context: ProactiveContext,
        sentKinds: Set<String>,
    ): ProactiveCandidate? {
        if (ProactiveKind.UNFINISHED.name.lowercase() in sentKinds) return null
        if (!context.lastMessageWasUser) return null
        val message = context.lastUserMessage?.trim().orEmpty()
        if (message.isEmpty() || message.length < 4) return null
        return ProactiveCandidate(
            kind = ProactiveKind.UNFINISHED,
            text = "刚才那句「${message.take(60)}」还没聊完，你想继续吗？",
            source = "conversation:unfinished",
            reason = "用户消息没有接上后续",
        )
    }

    internal fun selfCheck(candidate: ProactiveCandidate): ProactiveCandidate? {
        val text = candidate.text.trim()
        if (text.isEmpty() || text.length > 600) return null
        if (candidate.reason.isBlank() || candidate.source.isBlank()) return null
        return candidate.copy(text = text)
    }

    suspend fun recordDelivered(
        owner: MemoryOwnerKey,
        candidate: ProactiveCandidate,
        now: Long = clock(),
    ) {
        relationshipRepository.recordProactiveLog(
            CompanionProactiveLogEntity(
                logId = "proactive-" + UUID.randomUUID(),
                ownerKey = owner.value,
                kind = candidate.kind.name.lowercase(),
                text = candidate.text,
                source = candidate.source,
                deliveredAt = now,
                status = "delivered",
                reason = candidate.reason,
            ),
        )
    }

    suspend fun recentLogs(owner: MemoryOwnerKey, limit: Int = 20): List<CompanionProactiveLogEntity> =
        relationshipRepository.recentLogs(owner, limit)

    private suspend fun buildCandidate(
        owner: MemoryOwnerKey,
        life: CompanionLifeService.Snapshot,
        hour: Int,
        today: LocalDate,
        sentKinds: Set<String>,
        context: ProactiveContext,
        now: Long,
    ): ProactiveCandidate? {
        val anniversaries = relationshipRepository.anniversariesToday(owner, today)
        if (anniversaries.isNotEmpty() && ProactiveKind.ANNIVERSARY.name.lowercase() !in sentKinds) {
            val first = anniversaries.first()
            return ProactiveCandidate(
                kind = ProactiveKind.ANNIVERSARY,
                text = "今天是「${first.label}」的纪念日。",
                source = "anniversary:${first.anniversaryId}",
                reason = "今天的纪念日",
            )
        }
        val unfinished = unfinishedCandidate(context, sentKinds)
        if (unfinished != null) return unfinished
        if (hour in 7..10 && ProactiveKind.MORNING.name.lowercase() !in sentKinds) {
            return ProactiveCandidate(
                kind = ProactiveKind.MORNING,
                text = when {
                    life.state.energy < 35 -> "早呀，昨晚是不是没休息好？慢一点也没关系。"
                    life.plans.isNotEmpty() -> "早呀，今天我打算${life.plans.first().title}。你呢？"
                    else -> "早呀，今天想先做什么？"
                },
                source = "life:morning",
                reason = "起床后的问候",
            )
        }
        if (hour in 20..22 && ProactiveKind.EVENING.name.lowercase() !in sentKinds) {
            return ProactiveCandidate(
                kind = ProactiveKind.EVENING,
                text = "今天过得怎么样？我刚刚在整理今天的事。",
                source = "life:evening",
                reason = "晚间关心",
            )
        }
        if (hour in 12..17 && ProactiveKind.PLAN.name.lowercase() !in sentKinds) {
            val pending = life.plans.firstOrNull { it.status != "done" } ?: return null
            return ProactiveCandidate(
                kind = ProactiveKind.PLAN,
                text = "我待会儿准备${pending.title}。你那边忙完了吗？",
                source = "plan:${pending.planId}",
                reason = "今日日程",
            )
        }
        return null
    }

    companion object {
        fun isQuietHour(hour: Int, policy: ProactivePolicy): Boolean =
            if (policy.quietStartHour <= policy.quietEndHour) {
                hour in policy.quietStartHour until policy.quietEndHour
            } else {
                hour >= policy.quietStartHour || hour < policy.quietEndHour
            }
    }
}
