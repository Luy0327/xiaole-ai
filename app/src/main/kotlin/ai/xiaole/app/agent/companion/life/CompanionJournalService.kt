/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.life

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 把一次生活快照写成日记与可选梦境；模型不可用时静默跳过。 */
internal class CompanionJournalService(
    private val repository: CompanionLifeRepository,
    private val modelCall: suspend (String) -> String?,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val growth: CompanionGrowthRepository? = null,
) {
    suspend fun writeJournal(
        owner: MemoryOwnerKey,
        snapshot: CompanionLifeService.Snapshot,
        recentConversation: String = "",
    ): Boolean {
        if (snapshot.diary != null && isSameDay(snapshot.diary.occurredAt, snapshot.today)) {
            return false
        }
        val prompt = CompanionJournalCodec.buildPrompt(owner, snapshot, recentConversation)
        val raw = modelCall(prompt) ?: return false
        val parsed = CompanionJournalCodec.parse(raw) ?: return false
        val now = clock()
        repository.addJournal(owner, CompanionLifeService.KIND_DIARY, parsed.diary, occurredAt = now)
        growth?.recordJournal(owner)
        if (parsed.dream.isNotBlank()) {
            repository.addJournal(owner, CompanionLifeService.KIND_DREAM, parsed.dream, occurredAt = now)
        }
        return true
    }

    private fun isSameDay(timestamp: Long, day: LocalDate): Boolean =
        LocalDate.ofInstant(Instant.ofEpochMilli(timestamp), zone) == day

    companion object {
        fun get(context: android.content.Context): CompanionJournalService =
            CompanionJournalService(
                repository = CompanionLifeRepository.get(context),
                modelCall = CompanionJournalModel()::complete,
                growth = CompanionGrowthRepository.get(context),
            )
    }
}
