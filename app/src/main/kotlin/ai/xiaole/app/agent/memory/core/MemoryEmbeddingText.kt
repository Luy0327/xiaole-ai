package ai.xiaole.app.agent.memory.core

internal object MemoryEmbeddingText {
    fun query(text: String): String = "task: search query | query: ${text.trim()}"
    fun document(text: String): String = "title: none | text: ${text.trim()}"
}
