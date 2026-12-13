package ai.xiaole.app.data.db

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.data.db.memory.MemoryEmbeddingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemoryEmbeddingStoreTest {
    private lateinit var database: XiaoleDatabase

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun embeddingCacheIsScopedToOwnerAtomRevisionAndModel(): Unit = runBlocking(Dispatchers.IO) {
        val vectorBytes = byteArrayOf(1, 2, 3, 4)
        database.memoryDao().upsertEmbedding(
            MemoryEmbeddingEntity(
                ownerKey = "assistant",
                atomId = "atom-1",
                revision = 3,
                modelId = "embeddinggemma2-text-270m-768-v1",
                dimensions = 1,
                vectorBytes = vectorBytes,
                createdAt = 1L,
            ),
        )

        val matching = database.memoryDao().embedding(
            ownerKey = "assistant",
            atomId = "atom-1",
            revision = 3,
            modelId = "embeddinggemma2-text-270m-768-v1",
        )

        assertNotNull(matching)
        assertArrayEquals(vectorBytes, matching?.vectorBytes)
        assertNull(database.memoryDao().embedding("character:1", "atom-1", 3, "embeddinggemma2-text-270m-768-v1"))
        assertNull(database.memoryDao().embedding("assistant", "atom-1", 2, "embeddinggemma2-text-270m-768-v1"))
        assertNull(database.memoryDao().embedding("assistant", "atom-1", 3, "another-model"))
    }
}
