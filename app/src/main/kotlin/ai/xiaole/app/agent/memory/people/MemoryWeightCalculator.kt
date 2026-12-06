/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.people

/**
 * 人物分量的本地纯函数。数字只用于排序和人物卡档位，不把分数念给模型当人设。
 * 有记忆就不会归零；用户手动改过的分量不会被自动覆盖。
 */
internal object MemoryWeightCalculator {
    fun score(
        atomCount: Int,
        evidenceCount: Int,
        firstSeenAt: Long,
        lastMemoryAt: Long,
        anniversaryCount: Int,
        now: Long,
    ): Int {
        if (atomCount <= 0) return 0
        val base = (atomCount * 4).coerceAtMost(40)
        val evidence = (evidenceCount * 2).coerceAtMost(20)
        val spanDays = ((lastMemoryAt - firstSeenAt).coerceAtLeast(0) / DAY_MS).toDouble()
        val longevity = (spanDays / 30.0 * 4.0).toInt().coerceIn(0, 20)
        val milestones = (anniversaryCount * 5).coerceAtMost(20)
        val idleDays = ((now - lastMemoryAt).coerceAtLeast(0) / DAY_MS).toDouble()
        val decay = when {
            idleDays > 365 -> 10
            idleDays > 180 -> 5
            else -> 0
        }
        return (base + evidence + longevity + milestones - decay).coerceIn(1, 100)
    }

    fun band(weight: Int): String = when {
        weight >= 85 -> "imprint"
        weight >= 65 -> "important"
        weight >= 45 -> "close"
        weight >= 25 -> "familiar"
        weight >= 10 -> "acquaintance"
        else -> "stranger"
    }

    private const val DAY_MS = 86_400_000L
}
