package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryEmbeddingTextTest {
    @Test
    fun queryAndDocumentUseEmbeddingGemmaRetrievalInstructions() {
        assertEquals("task: search query | query: 上海在哪？", MemoryEmbeddingText.query(" 上海在哪？ "))
        assertEquals("title: none | text: 用户住在上海", MemoryEmbeddingText.document(" 用户住在上海 "))
    }
}
