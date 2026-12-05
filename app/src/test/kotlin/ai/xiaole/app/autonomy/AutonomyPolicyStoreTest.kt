package ai.xiaole.app.autonomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutonomyPolicyStoreTest {
    @Test
    fun persistenceMappingRoundTripsRulesScopeExpiryAndExceptions() {
        val original = AutonomyPolicy(updatedAt = 42L)
            .withRule(AutonomyDomain.LOCAL_FILES, AutonomyRule.AUTO)
            .withScope(AutonomyDomain.LOCAL_FILES, "/safe")
            .withExpiry(AutonomyDomain.LOCAL_FILES, 10_000L)
            .withException(
                AutonomyException(
                    id = "task-1",
                    domain = AutonomyDomain.LOCAL_FILES,
                    label = "Move test files",
                    scope = "/safe/inbox",
                ),
            )

        val encoded = AutonomyPolicyCodec.encode(original)
        assertFalse(encoded.keys.any { it.contains("payments", ignoreCase = true) })
        assertFalse(encoded.keys.any { it.contains("network", ignoreCase = true) })
        assertEquals(original, AutonomyPolicyCodec.decode(encoded))
    }

    @Test
    fun malformedOrUnknownPersistedValuesFailClosed() {
        val decoded = AutonomyPolicyCodec.decode(
            mapOf(
                "rule.local_files" to "unexpected",
                "rule.payments" to "auto",
                "rule.network" to "confirm",
                "rule.background_control" to "auto",
                "expiry.background_control" to "not-a-time",
            ),
        )

        assertEquals(AutonomyRule.CONFIRM, decoded.ruleFor(AutonomyDomain.LOCAL_FILES))
        assertEquals(AutonomyRule.CONFIRM, decoded.ruleFor(AutonomyDomain.PAYMENTS))
        assertEquals(AutonomyRule.AUTO, decoded.ruleFor(AutonomyDomain.NETWORK))
        assertEquals(AutonomyRule.AUTO, decoded.ruleFor(AutonomyDomain.BACKGROUND_CONTROL))
        assertTrue(decoded.expiry.isEmpty())
    }

    @Test
    fun repositoryPersistsAndPublishesBulkChangesAndRevocation() {
        val storage = FakeAutonomyPolicyStorage()
        val repository = AutonomyPolicyRepository(storage, clock = { 99L })

        repository.setAllDelegable(AutonomyRule.AUTO)
        assertEquals(AutonomyMode.ALL_DELEGABLE_AUTO, repository.policy.value.derivedMode())
        assertEquals(99L, storage.load().updatedAt)

        repository.restoreDefaults()
        assertEquals(AutonomyMode.ALWAYS_CONFIRM, repository.policy.value.derivedMode())
        assertTrue(storage.load().automaticDomains().isEmpty())
    }

    private class FakeAutonomyPolicyStorage : AutonomyPolicyStorage {
        private var values = emptyMap<String, String>()

        override fun load(): AutonomyPolicy = AutonomyPolicyCodec.decode(values)

        override fun save(policy: AutonomyPolicy) {
            values = AutonomyPolicyCodec.encode(policy)
        }
    }
}
