/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.assertions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryAssertionParserTest {
    @Test
    fun parsesSummaryAndDurableAssertions(): Unit {
        val draft = MemoryAssertionParser.parse(
            """
            ```json
            {
              "summary": "用户聊了上海的生煎。",
              "assertions": [
                {
                  "subject": "user",
                  "dimension": "preference",
                  "value": "喜欢上海的生煎",
                  "confidence": 0.92,
                  "single_value": false,
                  "evidence_source_ids": ["src-1", "src-2"]
                }
              ]
            }
            ```
            """.trimIndent(),
        )

        assertEquals("用户聊了上海的生煎。", draft.content)
        assertEquals(1, draft.assertions.size)
        val assertion = draft.assertions.single()
        assertEquals("preference", assertion.dimension)
        assertEquals(listOf("src-1", "src-2"), assertion.evidenceSourceIds)
        assertTrue(assertion.canonicalKey.contains("preference"))
    }

    @Test
    fun rejectsAssertionsWithoutEvidenceOrWithInvalidConfidence(): Unit {
        val draft = MemoryAssertionParser.parse(
            """{"summary":"s","assertions":[
                {"subject":"user","dimension":"preference","value":"x","evidence_source_ids":[]},
                {"subject":"user","dimension":"preference","value":"y","confidence":2,"evidence_source_ids":["s"]}
            ]}""",
        )

        assertTrue(draft.assertions.isEmpty())
    }

    @Test
    fun parsesOnlyHighConfidenceAnniversaryWithEvidence(): Unit {
        val draft = MemoryAssertionParser.parse(
            """{"summary":"确认关系。","assertions":[],"anniversaries":[
                {"label":"第一次确认关系","confidence":0.9,"evidence_source_ids":["src-1"]}
            ]}""",
        )
        assertEquals(1, draft.anniversaries.size)
        assertEquals("第一次确认关系", draft.anniversaries.single().label)
        assertEquals(listOf("src-1"), draft.anniversaries.single().evidenceSourceIds)

        val lowConfidence = MemoryAssertionParser.parse(
            """{"summary":"s","assertions":[],"anniversaries":[
                {"label":"低置信","confidence":0.5,"evidence_source_ids":["src-1"]}
            ]}""",
        )
        assertTrue(lowConfidence.anniversaries.isEmpty())

        val noEvidence = MemoryAssertionParser.parse(
            """{"summary":"s","assertions":[],"anniversaries":[
                {"label":"没有证据","confidence":0.9,"evidence_source_ids":[]}
            ]}""",
        )
        assertTrue(noEvidence.anniversaries.isEmpty())
    }

    @Test
    fun gateRejectsNonDurableSpeech(): Unit {
        assertFalse(MemoryAssertionGate.isDurable("他说用户住在上海", "direct_fact"))
        assertFalse(MemoryAssertionGate.isDurable("用户住在上海", "roleplay"))
        assertFalse(MemoryAssertionGate.isDurable("打算下周去北京", "direct_fact"))
        assertTrue(MemoryAssertionGate.isDurable("用户住在上海", "direct_fact"))
    }
}
