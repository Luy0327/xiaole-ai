package ai.xiaole.app.agent.memory.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object MemoryEmbeddingVectorCodec {
    fun encode(vector: FloatArray): ByteArray {
        require(vector.isNotEmpty())
        require(vector.all(Float::isFinite))
        val buffer = ByteBuffer.allocate(vector.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        vector.forEach(buffer::putFloat)
        return buffer.array()
    }

    fun decode(bytes: ByteArray, expectedDimensions: Int): FloatArray? {
        if (expectedDimensions <= 0 || bytes.size != expectedDimensions * Float.SIZE_BYTES) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val vector = FloatArray(expectedDimensions) { buffer.float }
        return vector.takeIf { values -> values.all(Float::isFinite) }
    }
}
