/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.content

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
class CompanionToolExecutorTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var executor: CompanionToolExecutor

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        executor = CompanionToolExecutor(
            repository = CompanionLifeRepository(database),
            contextInfo = CompanionToolContext(MemoryOwnerKey.character("c1"), "c1"),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun lifeReadReturnsSeededPlans(): Unit = runBlocking(Dispatchers.IO) {
        val json = JSONObject(executor.execute("companion_life", JSONObject()))
        assertTrue(json.getBoolean("ok"))
        assertEquals(5, json.getJSONArray("plans").length())
        assertEquals("awake", json.getString("sleep"))
    }

    @Test
    fun planAddAndCompleteRoundTrip(): Unit = runBlocking(Dispatchers.IO) {
        val added = JSONObject(
            executor.execute(
                "companion_plan",
                JSONObject().put("action", "add").put("title", "整理书架"),
            ),
        )
        assertTrue(added.getBoolean("ok"))
        val plans = added.getJSONArray("plans")
        val planId = (0 until plans.length())
            .map { plans.getJSONObject(it) }
            .single { it.getString("title") == "整理书架" }
            .getString("plan_id")

        val completed = JSONObject(
            executor.execute(
                "companion_plan",
                JSONObject().put("action", "complete").put("plan_id", planId),
            ),
        )
        assertTrue(completed.getBoolean("ok"))
        assertEquals(
            "done",
            (0 until completed.getJSONArray("plans").length())
                .map { completed.getJSONArray("plans").getJSONObject(it) }
                .single { it.getString("plan_id") == planId }
                .getString("status"),
        )
    }

    @Test
    fun journalWritesDiaryAndRejectsEmpty(): Unit = runBlocking(Dispatchers.IO) {
        val written = JSONObject(
            executor.execute(
                "companion_journal",
                JSONObject().put("diary", "今天很安静。").put("dream", "梦见下雨。"),
            ),
        )
        assertTrue(written.getBoolean("ok"))
        val life = JSONObject(executor.execute("companion_life", JSONObject()))
        assertEquals("今天很安静。", life.getString("diary"))
        assertEquals("梦见下雨。", life.getString("dream"))

        val rejected = JSONObject(
            executor.execute("companion_journal", JSONObject().put("diary", "  ")),
        )
        assertTrue(!rejected.getBoolean("ok"))
    }
}
