/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryAtomState
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemoryMaintenanceRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var sources: MemorySourceRepository
    private lateinit var memory: MemoryRepository
    private lateinit var maintenance: MemoryMaintenanceRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sources = MemorySourceRepository(database)
        memory = MemoryRepository(database, sources)
        maintenance = MemoryMaintenanceRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun lowSalienceAtomIsArchivedAndHighSalienceSurvives(): Unit = runBlocking(Dispatchers.IO) {
        database.conversationDao().insertConversationRow(
            ConversationEntity(id = "c1", title = "t", thinkingEnabled = false, createdAt = 1L, updatedAt = 1L),
        )
        database.conversationDao().insertMessages(
            listOf(
                ConversationMessageEntity(
                    id = "m1",
                    conversationId = "c1",
                    sortIndex = 0,
                    type = "user",
                    content = "用户聊了上海",
                ),
            ),
        )
        sources.captureConversation("c1")
        val source = sources.sourceIds(MemoryOwnerKey.Assistant, listOf("m1")).single()
        val weak = memory.write(
            MemoryWriteRequest(
                owner = MemoryOwnerKey.Assistant,
                subject = "user",
                predicate = "preference",
                objectText = "弱记忆",
                representation = "弱记忆",
                confidence = 0.9,
                salience = 0.01,
                sourceIds = listOf(source),
            ),
        )
        val strong = memory.write(
            MemoryWriteRequest(
                owner = MemoryOwnerKey.Assistant,
                subject = "user",
                predicate = "identity",
                objectText = "强记忆",
                representation = "强记忆",
                confidence = 0.9,
                salience = 0.9,
                sourceIds = listOf(source),
            ),
        )
        check(weak is ai.xiaole.app.agent.memory.core.MemoryWriteResult.Committed)
        check(strong is ai.xiaole.app.agent.memory.core.MemoryWriteResult.Committed)

        val archived = maintenance.decay(
            MemoryOwnerKey.Assistant,
            now = System.currentTimeMillis() + 200L * 86_400_000L,
        )

        assertEquals(1, archived)
        assertEquals(
            MemoryAtomState.ARCHIVED.name,
            memory.atom(MemoryOwnerKey.Assistant, weak.atom.atomId)?.state?.name,
        )
        assertEquals(
            MemoryAtomState.ACTIVE.name,
            memory.atom(MemoryOwnerKey.Assistant, strong.atom.atomId)?.state?.name,
        )
    }
}
