package io.github.luy.xiaoleai.agent.evolution

import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.data.model.MemoryRecordStatus
import kotlinx.serialization.Serializable

/** 一次对照实验里的单个样例：构造的记录、取前几条、期望结果。 */
internal data class MemoryRecallSample(
    val id: String,
    val summary: String,
    val records: List<MemoryRecord>,
    val limit: Int,
    val expectedFirstId: String,
    val heldOut: Boolean = false,
)

@Serializable
internal data class MemoryRecallSampleOutcome(
    val sampleId: String,
    val summary: String,
    val heldOut: Boolean,
    val limit: Int,
    val baselineFirstId: String? = null,
    val candidateFirstId: String? = null,
    /** 基线/候选排在第一位的记忆内容摘要（便于界面直接读懂选中了什么）。 */
    val baselineChoice: String = "",
    val candidateChoice: String = "",
    val baselinePassed: Boolean,
    val candidatePassed: Boolean,
)

@Serializable
internal data class MemoryRecallReport(
    val createdAtMs: Long,
    val problem: String,
    val acceptance: String,
    val outcomes: List<MemoryRecallSampleOutcome>,
    val baselinePassed: Boolean,
    val candidatePassed: Boolean,
    /** 候选版通过全部样例，而基线至少在一样例失败。 */
    val candidateBetter: Boolean,
)

/**
 * 记忆召回排序的隔离实验（方案 4.1 的例子）：
 * 用构造的样例在内存副本上运行旧版与候选版，不写入或改动正在使用的记忆。
 * 前两个样例用于复现问题与反例；held-out 样例不参与候选设计。
 */
internal object MemoryRecallExperiment {
    const val PROBLEM =
        "最近的零散工作记忆会把长期有效的事实挤出上下文；临时情景也可能压过长期偏好。"
    const val ACCEPTANCE =
        "长期事实/偏好应排在前面；临时情景不得覆盖长期偏好（反例）；held-out 样例中已验证程序也应被召回。"

    fun run(now: Long = System.currentTimeMillis()): MemoryRecallReport {
        val outcomes = samples().map { sample ->
            val baseline = MemoryRecallRanking.select(sample.records, MemoryRankingPolicy.BASELINE, sample.limit)
            val candidate = MemoryRecallRanking.select(sample.records, MemoryRankingPolicy.CANDIDATE, sample.limit)
            val baselineFirst = baseline.firstOrNull()?.id
            val candidateFirst = candidate.firstOrNull()?.id
            MemoryRecallSampleOutcome(
                sampleId = sample.id,
                summary = sample.summary,
                heldOut = sample.heldOut,
                limit = sample.limit,
                baselineFirstId = baselineFirst,
                candidateFirstId = candidateFirst,
                baselineChoice = choiceLabel(sample, baselineFirst),
                candidateChoice = choiceLabel(sample, candidateFirst),
                baselinePassed = baselineFirst == sample.expectedFirstId,
                candidatePassed = candidateFirst == sample.expectedFirstId,
            )
        }
        val baselinePassed = outcomes.all { it.baselinePassed }
        val candidatePassed = outcomes.all { it.candidatePassed }
        return MemoryRecallReport(
            createdAtMs = now,
            problem = PROBLEM,
            acceptance = ACCEPTANCE,
            outcomes = outcomes,
            baselinePassed = baselinePassed,
            candidatePassed = candidatePassed,
            candidateBetter = candidatePassed && !baselinePassed,
        )
    }

    private fun choiceLabel(sample: MemoryRecallSample, id: String?): String {
        if (id == null) return "—"
        return sample.records.firstOrNull { it.id == id }?.text?.take(40) ?: id
    }

    private fun samples(): List<MemoryRecallSample> = listOf(
        // 复现问题：30 条最近的工作记忆把 6 个月前用户陈述的过敏事实挤出前 8 条。
        MemoryRecallSample(
            id = "recent_noise_hides_fact",
            summary = "近期工作记忆挤掉长期事实",
            records = buildList {
                add(record("fact-allergy", MemoryKind.FACT, MemoryOrigin.USER_STATED, "用户对花生过敏，必须避开花生", 500L))
                repeat(30) { index ->
                    add(record("work-$index", MemoryKind.WORKING, MemoryOrigin.MODEL_INFERRED, "临时步骤 $index", 1_000L + index))
                }
            },
            limit = 8,
            expectedFirstId = "fact-allergy",
        ),
        // 反例：昨天说“今天想吃清淡的”不能覆盖长期口味。
        MemoryRecallSample(
            id = "temporary_episode_counterexample",
            summary = "临时情景不得覆盖长期偏好（反例）",
            records = listOf(
                record("fact-taste-long-term", MemoryKind.FACT, MemoryOrigin.USER_STATED, "用户长期口味：喜欢辣", 100L),
                record("episodic-today-light", MemoryKind.EPISODIC, MemoryOrigin.USER_STATED, "昨天说今天想吃清淡的", 900L),
            ),
            limit = 2,
            expectedFirstId = "fact-taste-long-term",
        ),
        // held-out：不参与候选设计，验证已验证程序也能在噪声中被召回。
        MemoryRecallSample(
            id = "heldout_procedure_among_noise",
            summary = "以 held-out 样例验证程序记忆被召回",
            records = buildList {
                add(record("procedure-export", MemoryKind.PROCEDURE, MemoryOrigin.TOOL_OBSERVED, "导出作品使用 ZIP 并保留旧版本", 200L))
                repeat(12) { index ->
                    add(record("noise-$index", MemoryKind.WORKING, MemoryOrigin.MODEL_INFERRED, "噪声 $index", 2_000L + index))
                }
            },
            limit = 6,
            expectedFirstId = "procedure-export",
            heldOut = true,
        ),
    )

    private fun record(
        id: String,
        kind: MemoryKind,
        origin: MemoryOrigin,
        text: String,
        updatedAtMs: Long,
    ): MemoryRecord = MemoryRecord(
        id = id,
        kind = kind,
        text = text,
        conditions = "",
        origin = origin,
        sourceConversationId = null,
        sourceTaskId = null,
        status = MemoryRecordStatus.ACTIVE,
        revision = 1,
        createdAtMs = updatedAtMs,
        updatedAtMs = updatedAtMs,
    )
}
