package ai.xiaole.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import ai.xiaole.app.data.db.memory.MemoryAtomEntity
import ai.xiaole.app.data.db.memory.MemoryAtomEvidenceEntity
import ai.xiaole.app.data.db.memory.MemoryPersonEntity
import ai.xiaole.app.data.db.memory.MemorySummaryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemoryDatabaseTest {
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
    fun insertsAtomAndReadsItBack(): Unit = runBlocking(Dispatchers.IO) {
        val atom = atom("a1")
        database.memoryDao().insertAtom(atom)

        val restored = database.memoryDao().atom("assistant", "a1")
        assertEquals(atom, restored)
    }

    @Test
    fun singleValueFactCannotHaveTwoActiveRows(): Unit = runBlocking(Dispatchers.IO) {
        database.memoryDao().insertAtom(atom("a1"))

        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking(Dispatchers.IO) {
                database.memoryDao().insertAtom(atom("a2"))
            }
        }
    }

    @Test
    fun insertsPersonCardAndSummary(): Unit = runBlocking(Dispatchers.IO) {
        val person = MemoryPersonEntity(
            personId = "p1",
            ownerKey = "assistant",
            displayName = "用户",
            addressName = "你",
            relationLabel = "陪伴",
            weight = 72,
            weightBand = "important",
            weightBase = 70.0,
            createdAt = 1L,
            updatedAt = 1L,
        )
        database.memoryDao().upsertPerson(person)
        assertEquals(person, database.memoryDao().person("assistant"))

        val summary = MemorySummaryEntity(
            summaryId = "s1",
            ownerKey = "assistant",
            conversationId = "c1",
            windowStart = 1L,
            windowEnd = 2L,
            state = "ready",
            content = "今天聊了上海",
            createdAt = 1L,
            updatedAt = 2L,
        )
        database.memoryDao().upsertSummary(summary)
        assertEquals(summary, database.memoryDao().summary("s1"))
    }

    @Test
    fun evidenceRowsAreUniquePerAtomRevisionAndSourceSpan(): Unit = runBlocking(Dispatchers.IO) {
        val evidence = MemoryAtomEvidenceEntity(
            atomId = "a1",
            revision = 1,
            sourceId = "s1",
            spanStart = 0,
            spanEnd = 4,
            spanHash = "hash",
            speaker = "user",
        )
        database.memoryDao().insertEvidence(listOf(evidence))

        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking(Dispatchers.IO) {
                database.memoryDao().insertEvidence(listOf(evidence))
            }
        }
    }

    private fun atom(id: String) = MemoryAtomEntity(
        atomId = id,
        ownerKey = "assistant",
        subject = "user",
        predicate = "likes",
        objectText = "上海生煎",
        representation = "用户喜欢上海的生煎",
        confidence = 0.9,
        importance = 50,
        state = "active",
        revision = 1,
        singleValue = true,
        factKey = "user.food",
        activeSingleKey = "user.food",
        validFrom = null,
        validTo = null,
        pinned = false,
        searchText = "用户 喜欢 上海 生煎",
        createdAt = 1L,
        updatedAt = 1L,
    )
}
