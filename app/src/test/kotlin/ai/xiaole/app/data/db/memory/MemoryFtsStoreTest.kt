package ai.xiaole.app.data.db.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryTokenizer
import ai.xiaole.app.agent.memory.core.MemoryFtsScore
import ai.xiaole.app.data.db.XiaoleDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemoryFtsStoreTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var store: MemoryFtsStore

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        store = MemoryFtsStore(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun chineseBigramQueryFindsStoredText(): Unit = runBlocking(Dispatchers.IO) {
        store.insert("a1", MemoryTokenizer.indexText("用户喜欢上海的生煎"))

        val matches = store.search(MemoryTokenizer.queryExpression("上海"), limit = 10)

        assertEquals(listOf("a1"), matches.map { it.atomId })
        assertTrue(MemoryFtsScore.score(matches.single().info) > 0.0)
    }

    @Test
    fun deletingDocumentRemovesItFromSearch() = runBlocking(Dispatchers.IO) {
        store.insert("a1", MemoryTokenizer.indexText("用户喜欢上海的生煎"))
        store.delete("a1")

        assertEquals(emptyList<MemoryFtsMatch>(), store.search(MemoryTokenizer.queryExpression("上海"), 10))
    }

    @Test
    fun blankExpressionReturnsEmptyWithoutQuerying() = runBlocking(Dispatchers.IO) {
        store.insert("a1", MemoryTokenizer.indexText("任意内容"))

        assertEquals(emptyList<MemoryFtsMatch>(), store.search("", 10))
    }
}
