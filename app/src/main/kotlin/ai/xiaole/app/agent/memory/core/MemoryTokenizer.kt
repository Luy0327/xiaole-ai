/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

import java.util.Locale

/**
 * 中文没有空格，SQLite FTS4 的 simple/unicode61 分词器不能直接切出中文词。
 * 写入和查询两侧统一把连续 CJK 字符切成 bigram，拉丁/数字保留为词。
 */
internal object MemoryTokenizer {
    const val MAX_QUERY_TOKENS = 32

    fun tokens(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val normalized = text.lowercase(Locale.ROOT)
        val codePoints = normalized.codePoints().toArray()
        val result = ArrayList<String>()
        val cjk = ArrayList<Int>()
        val word = StringBuilder()

        fun codePointText(codePoint: Int): String = String(Character.toChars(codePoint))

        fun flushCjk() {
            if (cjk.isEmpty()) return
            if (cjk.size == 1) {
                result += codePointText(cjk[0])
            } else {
                for (index in 0 until cjk.size - 1) {
                    result += codePointText(cjk[index]) + codePointText(cjk[index + 1])
                }
            }
            cjk.clear()
        }

        fun flushWord() {
            if (word.isEmpty()) return
            result += word.toString()
            word.setLength(0)
        }

        for (codePoint in codePoints) {
            when {
                isCjk(codePoint) -> {
                    flushWord()
                    cjk.add(codePoint)
                }
                Character.isLetterOrDigit(codePoint) -> {
                    flushCjk()
                    word.appendCodePoint(codePoint)
                }
                else -> {
                    flushCjk()
                    flushWord()
                }
            }
        }
        flushCjk()
        flushWord()
        return result
    }

    fun indexText(text: String): String = tokens(text).joinToString(" ")

    fun queryExpression(text: String): String =
        tokens(text)
            .distinct()
            .take(MAX_QUERY_TOKENS)
            .joinToString(" OR ") { "\"$it\"" }

    private fun isCjk(codePoint: Int): Boolean =
        codePoint in 0x3400..0x4DBF ||
            codePoint in 0x4E00..0x9FFF ||
            codePoint in 0xF900..0xFAFF ||
            codePoint in 0x20000..0x2FA1F
}
