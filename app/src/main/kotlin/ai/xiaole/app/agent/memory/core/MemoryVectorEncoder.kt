/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

/**
 * 本地向量编码器。
 *
 * 不依赖外部 embedding 服务：把分词结果做带符号的 feature hashing，得到固定维度、
 * L2 归一化的稀疏向量。它是确定性的，断网可用，并且接口允许以后替换成 Provider
 * embedding 或更小的端上模型，而不改召回/重排调用方。
 */
internal interface MemoryVectorEncoder {
    val id: String
    fun encode(text: String): FloatArray?
}

internal object MemoryHashingVectorEncoder : MemoryVectorEncoder {
    override val id: String = "hashing-256-v1"
    private const val DIMENSIONS = 256

    override fun encode(text: String): FloatArray? {
        val tokens = MemoryTokenizer.tokens(text)
        if (tokens.isEmpty()) return null
        val vector = FloatArray(DIMENSIONS)
        for (token in tokens) {
            val hash = fnv1a(token)
            val index = (hash and Int.MAX_VALUE) % DIMENSIONS
            val sign = if ((hash ushr 31) and 1 == 1) 1f else -1f
            vector[index] += sign
        }
        var norm = 0.0
        for (value in vector) norm += value.toDouble() * value
        if (norm <= 0.0) return null
        val scale = (1.0 / kotlin.math.sqrt(norm)).toFloat()
        for (index in vector.indices) vector[index] *= scale
        return vector
    }

    private fun fnv1a(value: String): Int {
        var hash = -0x7ee3623b
        for (character in value) {
            hash = hash xor character.code
            hash *= 0x01000193
        }
        return hash
    }
}

internal object MemoryVectorMath {
    fun cosine(left: FloatArray, right: FloatArray): Double {
        if (left.size != right.size) return 0.0
        var dot = 0.0
        for (index in left.indices) {
            dot += left[index].toDouble() * right[index]
        }
        return dot.coerceIn(-1.0, 1.0)
    }
}
