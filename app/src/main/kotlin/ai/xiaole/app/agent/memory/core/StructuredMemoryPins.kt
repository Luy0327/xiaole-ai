/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

/**
 * Per-conversation cache for the stable system-context layer. Dynamic recall is still computed
 * per run and attached only to the Provider request copy.
 */
internal object StructuredMemoryPins {
    private data class Pin(
        val context: StructuredMemoryContext,
        val version: String,
    )

    private const val MAX_PINS = 32
    private val pins = object : LinkedHashMap<String, Pin>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pin>?): Boolean = size > MAX_PINS
    }

    @Synchronized
    fun contextFor(
        conversationId: String,
        owner: MemoryOwnerKey,
        version: String,
        context: StructuredMemoryContext,
    ): StructuredMemoryContext {
        val key = "$conversationId\u0000${owner.value}"
        val pin = pins[key]
        if (pin != null && pin.version == version) return pin.context
        pins[key] = Pin(context, version)
        return context
    }

    @Synchronized
    fun forget(conversationId: String?, owner: MemoryOwnerKey? = null) {
        if (conversationId == null) return
        if (owner == null) {
            val prefix = "$conversationId\u0000"
            pins.keys.removeAll { it.startsWith(prefix) }
            return
        }
        pins.remove("$conversationId\u0000${owner.value}")
    }
}
