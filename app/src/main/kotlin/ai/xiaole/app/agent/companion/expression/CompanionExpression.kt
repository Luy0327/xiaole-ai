/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.expression

/**
 * 表达层：把一条回复切成适合朗读/分段发送的小段，并给出 TTS 意图。
 *
 * 纯函数，不依赖语音服务；真正的合成与播报仍走现有 Xiaole 语音体系。
 */
internal object CompanionExpression {
    const val MAX_SEGMENT_CHARS = 120

    private val DELIMITERS = setOf('。', '！', '？', '!', '?', '；', ';', '\n')

    fun segments(text: String, maxChars: Int = MAX_SEGMENT_CHARS): List<String> {
        val limit = maxChars.coerceIn(10, 400)
        val normalized = text.replace("\r\n", "\n")
        val sentences = ArrayList<String>()
        val current = StringBuilder()
        for (character in normalized) {
            current.append(character)
            if (character in DELIMITERS) {
                sentences += current.toString().trim()
                current.setLength(0)
            }
        }
        if (current.isNotBlank()) sentences += current.toString().trim()
        val pieces = sentences.filter { it.isNotEmpty() }
        if (pieces.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        val buffer = StringBuilder()
        for (piece in pieces) {
            if (piece.length >= limit) {
                if (buffer.isNotEmpty()) {
                    result += buffer.toString().trim()
                    buffer.setLength(0)
                }
                result += piece.chunked(limit)
                continue
            }
            if (buffer.length + piece.length > limit) {
                result += buffer.toString().trim()
                buffer.setLength(0)
            }
            buffer.append(piece)
        }
        if (buffer.isNotEmpty()) result += buffer.toString().trim()
        return result.filter { it.isNotEmpty() }
    }

    data class TtsIntent(val speak: Boolean, val reason: String, val segments: List<String>)

    fun ttsIntent(text: String): TtsIntent {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return TtsIntent(false, "empty", emptyList())
        if (trimmed.contains("```")) return TtsIntent(false, "code_block", emptyList())
        if (trimmed.length < 2) return TtsIntent(false, "too_short", emptyList())
        val parts = segments(trimmed)
        if (parts.isEmpty()) return TtsIntent(false, "empty", emptyList())
        return TtsIntent(true, "speak", parts)
    }
}
