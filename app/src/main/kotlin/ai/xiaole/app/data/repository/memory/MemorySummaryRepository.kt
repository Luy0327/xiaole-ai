/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.agent.memory.assertions.MemoryAssertion
import ai.xiaole.app.agent.memory.assertions.MemorySummaryDraft
import ai.xiaole.app.agent.memory.core.MemoryOperation
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemorySummaryEntity
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class MemorySummarySaveResult(
    val summary: MemorySummaryEntity,
    val committed: Int,
    val pending: Int,
    val rejected: Int,
)

internal class MemorySummaryRepository(
    private val database: XiaoleDatabase,
    private val memory: MemoryRepository,
    private val relationship: CompanionRelationshipRepository? = null,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val growth: CompanionGrowthRepository? = null,
    private val people: MemoryPersonRepository? = null,
) {
    suspend fun saveDraft(
        owner: MemoryOwnerKey,
        conversationId: String,
        windowStart: Long,
        windowEnd: Long,
        draft: MemorySummaryDraft,
        model: String = "",
    ): MemorySummarySaveResult {
        val summaryId = "summary-" + UUID.randomUUID()
        val now = clock()
        var summary = MemorySummaryEntity(
            summaryId = summaryId,
            ownerKey = owner.value,
            conversationId = conversationId,
            windowStart = windowStart,
            windowEnd = windowEnd,
            state = "pending",
            content = draft.content,
            assertionsJson = JSONArray().apply { draft.assertions.forEach { put(it.toJson()) } }.toString(),
            model = model,
            createdAt = now,
            updatedAt = now,
        )
        database.memoryDao().upsertSummary(summary)
        var committed = 0
        var pending = 0
        var rejected = 0
        for ((index, assertion) in draft.assertions.withIndex()) {
            if (assertion.canonicalKey.isNotBlank() &&
                memory.activeAtomByCanonicalKey(owner, assertion.canonicalKey) != null
            ) {
                // 同一断言已作为活跃事实存在，阶段总结重复产出时不重复写入。
                committed++
                continue
            }
            val result = runCatching {
                memory.write(
                    MemoryWriteRequest(
                        owner = owner,
                        subject = assertion.subject,
                        predicate = assertion.dimension,
                        objectText = assertion.value,
                        representation = "${assertion.subject} ${assertion.dimension}：${assertion.value}",
                        confidence = assertion.confidence,
                        importance = (assertion.confidence * 100).toInt().coerceIn(0, 100),
                        singleValue = assertion.singleValue,
                        factKey = assertion.canonicalKey.takeIf { assertion.singleValue },
                        operation = MemoryOperation.ADD,
                        operationKey = "summary:$summaryId:$index",
                        sourceIds = assertion.evidenceSourceIds,
                        memoryKind = "assertion",
                        dimension = assertion.dimension,
                        canonicalKey = assertion.canonicalKey,
                        salience = assertion.confidence,
                    ),
                )
            }.getOrElse {
                summary = summary.copy(state = "failed", errorCode = "summary_write_failed", updatedAt = clock())
                database.memoryDao().upsertSummary(summary)
                return MemorySummarySaveResult(summary, committed, pending, rejected + 1)
            }
            when (result) {
                is MemoryWriteResult.Committed, is MemoryWriteResult.Replayed -> committed++
                is MemoryWriteResult.Pending -> pending++
                is MemoryWriteResult.Rejected -> rejected++
            }
        }
        persistAnniversary(owner, draft)
        runCatching { people?.refreshWeight(owner) }
        summary = summary.copy(state = if (rejected == 0) "ready" else "partial", updatedAt = clock())
        database.memoryDao().upsertSummary(summary)
        return MemorySummarySaveResult(summary, committed, pending, rejected)
    }

    suspend fun recentSummaries(owner: MemoryOwnerKey, limit: Int = 20): List<MemorySummaryEntity> =
        database.memoryDao().summariesForOwner(owner.value, limit.coerceIn(1, 100))

    private suspend fun persistAnniversary(owner: MemoryOwnerKey, draft: MemorySummaryDraft) {
        val candidate = draft.anniversaries.firstOrNull() ?: return
        val repository = relationship ?: return
        val source = database.memoryDao()
            .sourcesByIds(candidate.evidenceSourceIds)
            .firstOrNull { it.ownerKey == owner.value && it.speaker == "user" }
            ?: return
        val occurred = LocalDate.ofInstant(Instant.ofEpochMilli(source.occurredAt ?: return), zone)
        runCatching {
            val result = repository.addAnniversary(
                owner = owner,
                label = candidate.label,
                month = occurred.monthValue,
                day = occurred.dayOfMonth,
                confidence = candidate.confidence,
                evidence = source.content.take(320),
            )
            if (result == ai.xiaole.app.data.repository.companion.AnniversaryAddResult.ADDED) {
                growth?.recordAnniversary(owner, candidate.label)
            }
        }
    }

    companion object {
        fun get(context: android.content.Context): MemorySummaryRepository =
            MemorySummaryRepository(
                XiaoleDatabase.get(context.applicationContext),
                MemoryRepository.get(context.applicationContext),
                CompanionRelationshipRepository.get(context.applicationContext),
                growth = CompanionGrowthRepository.get(context.applicationContext),
                people = MemoryPersonRepository.get(context.applicationContext),
            )
    }
}

private fun MemoryAssertion.toJson(): JSONObject = JSONObject()
    .put("subject", subject)
    .put("dimension", dimension)
    .put("value", value)
    .put("polarity", polarity)
    .put("confidence", confidence)
    .put("single_value", singleValue)
    .put("evidence_source_ids", JSONArray(evidenceSourceIds))
    .put("canonical_key", canonicalKey)
    .put("epistemic_stance", epistemicStance)
