/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.life

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import ai.xiaole.app.data.repository.companion.CompanionLifeState
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanionLifeServiceTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var repository: CompanionLifeRepository
    private lateinit var growth: CompanionGrowthRepository
    private lateinit var service: CompanionLifeService

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CompanionLifeRepository(database, clock = { 0L })
        growth = CompanionGrowthRepository(database, clock = { 0L })
        service = CompanionLifeService(
            repository,
            clock = { 0L },
            zone = ZoneId.of("Asia/Shanghai"),
            growth = growth,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun sleepingRestoresEnergyAndWakingDrainsIt(): Unit = runBlocking(Dispatchers.IO) {
        val zone = ZoneId.of("Asia/Shanghai")
        val owner = MemoryOwnerKey.character("c1")
        val initial = CompanionLifeState(
            owner = owner,
            energy = 30,
            mood = 50,
            sleepState = "awake",
            fatigue = 80,
            updatedAt = 0L,
        )
        val night = LocalDate.of(2026, 12, 6).atTime(23, 30).atZone(zone).toInstant().toEpochMilli()
        val sleeping = service.advance(initial.copy(updatedAt = night), night + 30 * 60_000L)
        assertEquals(CompanionLifeService.SLEEPING, sleeping.sleepState)
        assertTrue(sleeping.energy > 30)
        assertTrue(sleeping.fatigue < 80)

        val day = LocalDate.of(2026, 12, 6).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val awake = service.advance(initial.copy(updatedAt = day), day + 30 * 60_000L)
        assertEquals(CompanionLifeService.AWAKE, awake.sleepState)
        assertTrue(awake.energy < 30)
        assertTrue(awake.fatigue > 80)
    }

    @Test
    fun plansAreSeededOnceAndIsolatedByOwner(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val snapshot = service.ensureToday(owner, now = 1_000L)
        assertEquals(5, snapshot.plans.size)

        val other = service.ensureToday(MemoryOwnerKey.character("c2"), now = 1_000L)
        assertNotEquals(snapshot.plans.map { it.title }, other.plans.map { it.title })

        val custom = repository.replacePlans(
            owner,
            snapshot.today,
            listOf("自定义安排" to "planned"),
        )
        val reread = service.ensureToday(owner, now = 2_000L)
        assertEquals(custom.map { it.title }, reread.plans.map { it.title })
    }

    @Test
    fun ensureTodayPersistsTheAdvancedLifeState(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("persisted-state")
        var now = 1_000L
        val stateRepository = CompanionLifeRepository(database, clock = { now })
        val existing = stateRepository.ensureState(owner)
        stateRepository.saveState(existing.copy(energy = 40, mood = 55, fatigue = 20))
        now = 61L * 60_000L
        val service = CompanionLifeService(
            repository = stateRepository,
            clock = { now },
            zone = ZoneId.of("UTC"),
        )

        val advanced = service.ensureToday(owner).state
        val stored = stateRepository.state(owner)

        assertEquals(advanced, stored)
        assertNotEquals(40, advanced.energy)
        assertEquals(now, advanced.updatedAt)
    }

    @Test
    fun completingPlanRecordsGrowthEventOnce(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val snapshot = service.ensureToday(owner, now = 1_000L)
        val plan = snapshot.plans.first()

        service.completePlan(owner, snapshot.today, plan.planId)
        service.completePlan(owner, snapshot.today, plan.planId)

        val events = growth.recent(owner, 10).filter {
            it.kind == CompanionGrowthRepository.KIND_PLAN
        }
        assertEquals(1, events.size)
        assertTrue(events.single().summary.contains(plan.title))
    }

    @Test
    fun promptBlockContainsStateAndEscapesMarkup(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        val snapshot = service.ensureToday(owner, now = 1_000L)
        val block = service.buildPromptBlock(snapshot)

        assertTrue(block.startsWith("<role_life>"))
        assertTrue(block.contains("energy="))
        assertTrue(block.contains("</role_life>"))
    }
}
