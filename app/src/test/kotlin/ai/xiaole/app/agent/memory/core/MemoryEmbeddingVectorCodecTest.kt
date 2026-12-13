package ai.xiaole.app.agent.memory.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MemoryEmbeddingVectorCodecTest {
    @Test
    fun encodedVectorRoundTripsWithItsDimension() {
        val vector = floatArrayOf(-0.75f, 0.0f, 0.5f, 1.0f)

        val decoded = MemoryEmbeddingVectorCodec.decode(
            MemoryEmbeddingVectorCodec.encode(vector),
            expectedDimensions = vector.size,
        )

        assertArrayEquals(vector, decoded, 0.0f)
    }

    @Test
    fun decodeRejectsIncorrectDimensionsAndNonFiniteValues() {
        val encoded = ByteBuffer.allocate(8)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putFloat(0.5f)
            .putFloat(Float.NaN)
            .array()

        assertNull(MemoryEmbeddingVectorCodec.decode(encoded, expectedDimensions = 2))
        assertNull(MemoryEmbeddingVectorCodec.decode(byteArrayOf(1, 2, 3), expectedDimensions = 1))
    }
}
