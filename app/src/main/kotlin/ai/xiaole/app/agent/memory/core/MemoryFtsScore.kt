/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * FTS4 没有 bm25()。matchinfo('pcx') 先返回 phrase/column 数，随后每个
 * phrase/column 组包含 current-row hits、all-row hits 和 document frequency。
 * 这里只做同一查询内的排序分数，不要求和为 1。
 */
internal object MemoryFtsScore {
    fun score(matchInfo: ByteArray): Double {
        if (matchInfo.size < 8 || matchInfo.size % Int.SIZE_BYTES != 0) return 0.0
        val ints = ByteBuffer.wrap(matchInfo)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asIntBuffer()
        val phraseCount = ints.get(0).coerceAtLeast(0)
        val columnCount = ints.get(1).coerceAtLeast(0)
        if (phraseCount == 0 || columnCount == 0) return 0.0
        val expectedInts = 2 + phraseCount * columnCount * 3
        if (ints.limit() < expectedInts) return 0.0
        var total = 0.0
        for (phrase in 0 until phraseCount) {
            for (column in 0 until columnCount) {
                val offset = 2 + (phrase * columnCount + column) * 3
                val currentHits = ints.get(offset).coerceAtLeast(0)
                val allHits = ints.get(offset + 1).coerceAtLeast(0)
                val documentCount = ints.get(offset + 2).coerceAtLeast(0)
                if (currentHits > 0) {
                    total += currentHits.toDouble() / (1.0 + allHits)
                    total += 1.0 / (1.0 + documentCount)
                }
            }
        }
        return total
    }
}
