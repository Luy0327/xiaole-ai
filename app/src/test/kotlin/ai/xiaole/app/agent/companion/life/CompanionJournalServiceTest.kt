/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.life

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionJournalServiceTest {
    @Test
    fun parsesDiaryAndOptionalDreamFromJson() {
        val parsed = CompanionJournalCodec.parse("""{"diary":"今天去了公园。","dream":"梦见一片海。"}""")
        assertEquals("今天去了公园。", parsed?.diary)
        assertEquals("梦见一片海。", parsed?.dream)
    }

    @Test
    fun toleratesCodeFenceAndRejectsMissingDiary() {
        val parsed = CompanionJournalCodec.parse("```json\n{\"diary\":\"安静的一天\",\"dream\":\"\"}\n```")
        assertEquals("安静的一天", parsed?.diary)
        assertEquals("", parsed?.dream)
        assertNull(CompanionJournalCodec.parse("""{"dream":"只有梦"}"""))
        assertNull(CompanionJournalCodec.parse("not json"))
    }

    @Test
    fun promptKeepsEvidenceBoundedAndAsksForJson() {
        val snapshot = CompanionLifeService.Snapshot(
            state = ai.xiaole.app.data.repository.companion.CompanionLifeState(
                owner = MemoryOwnerKey.character("c1"),
                energy = 50,
                mood = 70,
                updatedAt = 0L,
            ),
            plans = emptyList(),
            diary = null,
            dream = null,
            today = java.time.LocalDate.of(2026, 12, 6),
        )
        val prompt = CompanionJournalCodec.buildPrompt(
            MemoryOwnerKey.character("c1"),
            snapshot,
            "x".repeat(5_000),
        )
        assertTrue(prompt.contains("只输出 JSON"))
        assertTrue(prompt.length < 3_000)
    }
}
