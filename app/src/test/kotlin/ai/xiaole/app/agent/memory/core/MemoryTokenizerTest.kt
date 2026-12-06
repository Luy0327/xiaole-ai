package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryTokenizerTest {
    @Test
    fun splitsChineseIntoBigrams() {
        assertEquals("上海 海天 天气", MemoryTokenizer.indexText("上海天气"))
    }

    @Test
    fun keepsLatinAndDigitsAsWords() {
        assertEquals("kotlin 2026", MemoryTokenizer.indexText("Kotlin 2026"))
    }

    @Test
    fun mixesChineseAndLatin() {
        assertEquals("kotlin 上海", MemoryTokenizer.indexText("Kotlin 上海"))
    }

    @Test
    fun emptyTextProducesEmptyExpression() {
        assertEquals("", MemoryTokenizer.queryExpression(""))
        assertEquals(emptyList<String>(), MemoryTokenizer.tokens(""))
    }

    @Test
    fun queryExpressionQuotesTokensAndJoinsWithOr() {
        assertEquals(
            "\"上海\" OR \"海天\" OR \"天气\"",
            MemoryTokenizer.queryExpression("上海天气"),
        )
    }

    @Test
    fun singleChineseCharacterStaysAsOneToken() {
        assertEquals("猫", MemoryTokenizer.indexText("猫"))
    }
}
