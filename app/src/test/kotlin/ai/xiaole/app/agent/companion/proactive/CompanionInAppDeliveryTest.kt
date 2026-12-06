/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.proactive

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.ConversationEntity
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
class CompanionInAppDeliveryTest {
    private lateinit var context: Context
    private lateinit var database: XiaoleDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun writesAssistantMessageIntoLatestConversationOfOwner(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        database.conversationDao().insertConversationRow(
            ConversationEntity(
                id = "c1",
                title = "t",
                thinkingEnabled = false,
                createdAt = 1L,
                updatedAt = 2L,
            ),
        )
        val candidate = ProactiveCandidate(
            kind = ProactiveKind.MORNING,
            text = "早呀，今天想先做什么？",
            source = "life:morning",
            reason = "起床后的问候",
        )

        val delivered = CompanionInAppDelivery.deliver(database, owner, candidate, now = 10L)

        assertTrue(delivered)
        val messages = database.conversationDao().memoryMessages("c1")
        assertEquals(1, messages.size)
        assertEquals("assistant", messages.single().type)
        assertEquals("早呀，今天想先做什么？", messages.single().content)
    }
}
