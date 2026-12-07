/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.assertions

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import ai.xiaole.app.data.repository.memory.MemorySummaryRepository
import ai.xiaole.app.data.repository.memory.MemorySummarySaveResult
import ai.xiaole.app.data.db.memory.MemorySummaryEntity

internal class MemorySummaryService(
    private val database: XiaoleDatabase,
    private val sources: MemorySourceRepository,
    private val summaries: MemorySummaryRepository,
    private val runner: MemorySummaryRunner,
    private val modelCall: suspend (String) -> String?,
) {
    suspend fun summarizeConversation(
        owner: MemoryOwnerKey,
        conversationId: String,
        model: String,
    ): MemorySummarySaveResult? {
        sources.captureConversation(conversationId)
        // 失败窗口不能算作已处理，否则这次总结会永久跳过；ready/partial/pending 视为已完成。
        val last = database.memoryDao()
            .summaries(owner.value, conversationId)
            .firstOrNull { it.state != "failed" }
            ?.windowEnd
        val eligible = database.memoryDao().sourcesForConversation(conversationId)
            .filter { it.ownerKey == owner.value && (it.occurredAt ?: 0L) > (last ?: 0L) }
            .take(MAX_SOURCES)
        if (eligible.isEmpty()) return null
        val windowStart = checkNotNull(eligible.first().occurredAt)
        val windowEnd = checkNotNull(eligible.last().occurredAt)
        return runner.summarize(
            owner = owner,
            conversationId = conversationId,
            windowStart = windowStart,
            windowEnd = windowEnd,
            sources = eligible,
            model = model,
            modelCall = { prompt -> modelCall(prompt) ?: error("memory model unavailable") },
        )
    }

    suspend fun pendingSummary(
        owner: MemoryOwnerKey,
        conversationId: String,
    ): MemorySummaryEntity? = database.memoryDao().summaries(owner.value, conversationId)
        .firstOrNull { it.state == "pending" || it.state == "partial" || it.state == "failed" }

    companion object {
        private const val MAX_SOURCES = 32

        fun get(context: android.content.Context): MemorySummaryService {
            val appContext = context.applicationContext
            val database = XiaoleDatabase.get(appContext)
            val sourceRepository = MemorySourceRepository.get(appContext)
            val summaryRepository = MemorySummaryRepository.get(appContext)
            val runner = MemorySummaryRunner(summaryRepository)
            val model = MemorySummaryModel()
            return MemorySummaryService(database, sourceRepository, summaryRepository, runner, model::complete)
        }
    }
}
