package ai.xiaole.app.data.repository.memory

import android.content.Context
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanionMemoryPolicyRepositoryTest {
    @Test
    fun eventConsentAndLayeredRecallDefaultOffAndAreOwnerScoped() {
        val context = RuntimeEnvironment.getApplication() as Context
        val policy = CompanionMemoryPolicyRepository(context)
        val firstOwner = MemoryOwnerKey.character("c1")
        val otherOwner = MemoryOwnerKey.character("c2")

        assertFalse(policy.isEventEnabled(firstOwner, CompanionMemoryDomain.LIFE))
        assertFalse(policy.isLayeredRecallEnabled(firstOwner))

        policy.setEventEnabled(firstOwner, CompanionMemoryDomain.LIFE, true)
        policy.setLayeredRecallEnabled(firstOwner, true)

        assertTrue(policy.isEventEnabled(firstOwner, CompanionMemoryDomain.LIFE))
        assertFalse(policy.isEventEnabled(otherOwner, CompanionMemoryDomain.LIFE))
        assertTrue(policy.isLayeredRecallEnabled(firstOwner))
        assertFalse(policy.isLayeredRecallEnabled(otherOwner))
    }

    @Test
    fun remoteReflectEventConsentDefaultsOffAndIsOwnerScoped() {
        val context = RuntimeEnvironment.getApplication() as Context
        val policy = CompanionMemoryPolicyRepository(context)
        val firstOwner = MemoryOwnerKey.character("reflect-c1")
        val otherOwner = MemoryOwnerKey.character("reflect-c2")

        assertFalse(policy.isRemoteReflectEventsEnabled(firstOwner))
        policy.setRemoteReflectEventsEnabled(firstOwner, true)
        assertTrue(policy.isRemoteReflectEventsEnabled(firstOwner))
        assertFalse(policy.isRemoteReflectEventsEnabled(otherOwner))
    }

    @Test
    fun journalRetentionIsShorterThanProjectMetadataRetention() {
        assertEquals(30, CompanionMemoryDomain.JOURNAL.retentionDays)
        assertEquals(365, CompanionMemoryDomain.CREATIVE.retentionDays)
        assertTrue(CompanionMemoryDomain.JOURNAL.eventTypes.contains("diary"))
        assertFalse(CompanionMemoryDomain.CREATIVE.eventTypes.contains("diary"))
    }
}
