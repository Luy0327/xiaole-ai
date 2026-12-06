/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.proactive

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.companion.CompanionProactiveLogEntity
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import ai.xiaole.app.data.repository.companion.CompanionLifeState
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import java.time.LocalDate
import java.time.ZoneId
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
class CompanionProactiveEngineTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var life: CompanionLifeRepository
    private lateinit var relationships: CompanionRelationshipRepository
    private lateinit var engine: CompanionProactiveEngine
    private val zone = ZoneId.of("Asia/Shanghai")

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        life = CompanionLifeRepository(database, clock = { NOON })
        relationships = CompanionRelationshipRepository(database, clock = { NOON })
        engine = CompanionProactiveEngine(life, relationships, clock = { NOON }, zone = zone)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun anniversaryTakesPriorityAtNoon(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        life.saveState(CompanionLifeState(owner = owner, sleepState = "awake", updatedAt = NOON))
        relationships.addAnniversary(owner, "第一次一起过生日", 12, 6, 0.9, "证据")

        val decision = engine.nextCandidate(owner, now = NOON)

        assertTrue(decision is ProactiveDecision.Send)
        assertEquals(ProactiveKind.ANNIVERSARY, (decision as ProactiveDecision.Send).candidate.kind)
    }

    @Test
    fun sleepingQuietHoursCooldownAndBudgetGateSending(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        life.saveState(
            CompanionLifeState(owner = owner, sleepState = "sleeping", updatedAt = NOON),
        )
        assertSkip("sleeping", engine.nextCandidate(owner, NOON))

        life.saveState(CompanionLifeState(owner = owner, sleepState = "awake", updatedAt = NOON))
        assertSkip(
            "quiet_hours",
            engine.nextCandidate(owner, NOON, ProactivePolicy(quietStartHour = 11, quietEndHour = 13)),
        )

        relationships.recordProactiveLog(log(owner, NOON - 60 * 60_000L, "morning"))
        assertSkip("cooldown", engine.nextCandidate(owner, NOON))

        val budgetOwner = MemoryOwnerKey.character("budget")
        life.saveState(CompanionLifeState(owner = budgetOwner, sleepState = "awake", updatedAt = NOON))
        relationships.recordProactiveLog(log(budgetOwner, NOON - 5 * 60 * 60_000L, "evening"))
        relationships.recordProactiveLog(log(budgetOwner, NOON - 9 * 60 * 60_000L, "morning"))
        relationships.recordProactiveLog(log(budgetOwner, NOON - 11 * 60 * 60_000L, "plan"))
        assertSkip("budget", engine.nextCandidate(budgetOwner, NOON))
    }

    @Test
    fun unfinishedUserMessageTakesPriorityAfterAnniversary(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        life.saveState(CompanionLifeState(owner = owner, sleepState = "awake", updatedAt = NOON))
        val contextEngine = CompanionProactiveEngine(
            life,
            relationships,
            clock = { NOON },
            zone = zone,
            contextProvider = {
                ProactiveContext(
                    lastUserMessage = "我最近在考虑搬家",
                    lastUserMessageAt = NOON - 60 * 60_000L,
                    lastMessageWasUser = true,
                )
            },
        )

        val decision = contextEngine.nextCandidate(owner, now = NOON)

        assertTrue(decision is ProactiveDecision.Send)
        assertEquals(ProactiveKind.UNFINISHED, (decision as ProactiveDecision.Send).candidate.kind)
    }

    @Test
    fun selfCheckRejectsBlankOrOverlongMessages(): Unit = runBlocking(Dispatchers.IO) {
        val engine = CompanionProactiveEngine(life, relationships, clock = { NOON }, zone = zone)
        assertEquals(null, engine.selfCheck(ProactiveCandidate(ProactiveKind.MORNING, "", "life:morning", "早安")))
        assertEquals(null, engine.selfCheck(ProactiveCandidate(ProactiveKind.MORNING, "x".repeat(601), "life:morning", "早安")))
        assertEquals("早", engine.selfCheck(ProactiveCandidate(ProactiveKind.MORNING, "早", "life:morning", "早安"))?.text)
    }

    @Test
    fun morningGreetingIsChosenWhenNothingElseApplies(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        val morning = LocalDate.of(2026, 12, 6).atTime(8, 0)
            .atZone(zone).toInstant().toEpochMilli()
        life.saveState(CompanionLifeState(owner = owner, sleepState = "awake", updatedAt = morning))

        val decision = engine.nextCandidate(owner, now = morning)

        assertTrue(decision is ProactiveDecision.Send)
        assertEquals(ProactiveKind.MORNING, (decision as ProactiveDecision.Send).candidate.kind)
    }

    private fun assertSkip(reason: String, decision: ProactiveDecision) {
        assertTrue(decision is ProactiveDecision.Skip)
        assertEquals(reason, (decision as ProactiveDecision.Skip).reason)
    }

    private fun log(owner: MemoryOwnerKey, at: Long, kind: String) = CompanionProactiveLogEntity(
        logId = "log-$at-$kind",
        ownerKey = owner.value,
        kind = kind,
        text = "t",
        source = "test",
        deliveredAt = at,
        status = "delivered",
        reason = "test",
    )

    companion object {
        private val NOON = LocalDate.of(2026, 12, 6).atTime(12, 0)
            .atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
    }
}
