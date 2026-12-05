package ai.xiaole.app.autonomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AutonomyPolicyTest {
    @Test
    fun defaultsRequireConfirmationForEveryDelegableDomain() {
        val policy = AutonomyPolicy()

        assertEquals(
            listOf(
                AutonomyDomain.LOCAL_FILES,
                AutonomyDomain.SYSTEM_SETTINGS,
                AutonomyDomain.EXTERNAL_ACTIONS,
                AutonomyDomain.BACKGROUND_CONTROL,
            ),
            AutonomyPolicy.delegableDomains,
        )
        AutonomyPolicy.delegableDomains.forEach { domain ->
            assertEquals(AutonomyRule.CONFIRM, policy.ruleFor(domain))
        }
        assertEquals(AutonomyRule.AUTO, policy.ruleFor(AutonomyDomain.NETWORK))
        assertEquals(AutonomyRule.CONFIRM, policy.ruleFor(AutonomyDomain.PAYMENTS))
        assertEquals(AutonomyMode.ALWAYS_CONFIRM, policy.derivedMode())
    }

    @Test
    fun derivedModeUsesOnlyDelegableDomains() {
        val partial = AutonomyPolicy()
            .withRule(AutonomyDomain.LOCAL_FILES, AutonomyRule.AUTO)
            .withRule(AutonomyDomain.BACKGROUND_CONTROL, AutonomyRule.AUTO)

        assertEquals(AutonomyMode.PARTIAL_AUTO, partial.derivedMode())
        assertEquals(
            listOf(AutonomyDomain.LOCAL_FILES, AutonomyDomain.BACKGROUND_CONTROL),
            partial.automaticDomains(),
        )

        val all = AutonomyPolicy.delegableDomains.fold(AutonomyPolicy()) { policy, domain ->
            policy.withRule(domain, AutonomyRule.AUTO)
        }
        assertEquals(AutonomyMode.ALL_DELEGABLE_AUTO, all.derivedMode())
    }

    @Test
    fun paymentsAndHighRiskActionsAlwaysRequireConfirmation() {
        val allAuto = AutonomyPolicy().setAllDelegable(AutonomyRule.AUTO)

        assertTrue(allAuto.requiresConfirmation(AutonomyDomain.PAYMENTS))
        assertTrue(
            allAuto.requiresConfirmation(
                AutonomyDomain.LOCAL_FILES,
                risk = ActionRisk.HIGH,
                reversible = false,
            ),
        )
        assertTrue(
            allAuto.requiresConfirmation(
                AutonomyDomain.EXTERNAL_ACTIONS,
                risk = ActionRisk.HIGH,
                reversible = true,
            ),
        )
        assertTrue(
            allAuto.requiresConfirmation(
                AutonomyDomain.LOCAL_FILES,
                risk = ActionRisk.LOW,
                reversible = false,
            ),
        )
        assertFalse(
            allAuto.requiresConfirmation(
                AutonomyDomain.LOCAL_FILES,
                risk = ActionRisk.LOW,
                reversible = true,
            ),
        )
        assertFalse(allAuto.requiresConfirmation(AutonomyDomain.NETWORK))
    }

    @Test
    fun expiredOrOutOfScopeAutomaticRulesFallBackToConfirmation() {
        val policy = AutonomyPolicy()
            .withRule(AutonomyDomain.LOCAL_FILES, AutonomyRule.AUTO)
            .withScope(AutonomyDomain.LOCAL_FILES, "/safe")
            .withExpiry(AutonomyDomain.LOCAL_FILES, 1_000L)

        assertTrue(policy.requiresConfirmation(AutonomyDomain.LOCAL_FILES, now = 1_000L, target = "/safe/a"))
        assertTrue(policy.requiresConfirmation(AutonomyDomain.LOCAL_FILES, now = 999L, target = "/other/a"))
        assertTrue(policy.requiresConfirmation(AutonomyDomain.LOCAL_FILES, now = 999L))
        assertFalse(policy.requiresConfirmation(AutonomyDomain.LOCAL_FILES, now = 999L, target = "/safe/a"))
    }

    @Test
    fun fixedDomainsCannotBeWrittenIntoDelegableRules() {
        assertThrows(IllegalArgumentException::class.java) {
            AutonomyPolicy(rules = mapOf(AutonomyDomain.PAYMENTS to AutonomyRule.AUTO))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AutonomyPolicy().withRule(AutonomyDomain.NETWORK, AutonomyRule.CONFIRM)
        }
    }
}
