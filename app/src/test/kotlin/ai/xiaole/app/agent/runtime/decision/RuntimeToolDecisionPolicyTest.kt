package ai.xiaole.app.agent.runtime.decision

import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.autonomy.ActionRisk
import ai.xiaole.app.autonomy.AutonomyDomain
import ai.xiaole.app.autonomy.AutonomyPolicy
import ai.xiaole.app.autonomy.AutonomyRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeToolDecisionPolicyTest {
    @Test
    fun readsAndPassiveBrowserActionsDoNotCreateDecision() {
        assertNull(RuntimeToolDecisionPolicy.classify(call("read_file", """{"path":"/sdcard/a.txt"}""")))
        assertNull(RuntimeToolDecisionPolicy.classify(call("browser_use", """{"action":"navigate","url":"https://example.com"}""")))
        assertNull(RuntimeToolDecisionPolicy.classify(call("observe_screen", "{}")))
    }

    @Test
    fun fileOverwriteIsHighRiskButAppendCanFollowDomainAuto() {
        val overwrite = requireNotNull(RuntimeToolDecisionPolicy.classify(call("write_file", """{"path":"/sdcard/a.txt","content":"x"}""")))
        val append = requireNotNull(RuntimeToolDecisionPolicy.classify(call("write_file", """{"path":"/sdcard/a.txt","content":"x","append":true}""")))
        val revision = requireNotNull(RuntimeToolDecisionPolicy.classify(call("write_file", """{"path":"/sdcard/a.txt","content":"x","expected_revision":"r1"}""")))

        assertEquals(AutonomyDomain.LOCAL_FILES, overwrite.domain)
        assertEquals(ActionRisk.HIGH, overwrite.risk)
        assertFalse(overwrite.reversible)
        assertEquals(ActionRisk.MEDIUM, append.risk)
        assertTrue(append.reversible)
        assertEquals(ActionRisk.MEDIUM, revision.risk)
    }

    @Test
    fun systemMutationAndBackgroundControlFollowTheirOwnAutoRules() {
        val allAuto = AutonomyPolicy().setAllDelegable(AutonomyRule.AUTO)
        val settings = requireNotNull(RuntimeToolDecisionPolicy.classify(call("set_brightness", """{"percent":40}""")))
        val tap = requireNotNull(RuntimeToolDecisionPolicy.classify(call("tap", """{"x":10,"y":20,"coordinate_space":"screen"}""")))

        assertEquals(AutonomyDomain.SYSTEM_SETTINGS, settings.domain)
        assertEquals(AutonomyDomain.BACKGROUND_CONTROL, tap.domain)
        assertFalse(RuntimeToolDecisionPolicy.requiresConfirmation(allAuto, settings, now = 1L))
        assertFalse(RuntimeToolDecisionPolicy.requiresConfirmation(allAuto, tap, now = 1L))
        assertTrue(RuntimeToolDecisionPolicy.requiresConfirmation(AutonomyPolicy(), settings, now = 1L))
    }

    @Test
    fun submittingBrowserActionAlwaysConfirmsEvenWhenExternalActionsAreAuto() {
        val allAuto = AutonomyPolicy().setAllDelegable(AutonomyRule.AUTO)
        val submit = requireNotNull(
            RuntimeToolDecisionPolicy.classify(
                call("browser_use", """{"action":"type","selector":"#message","text":"hello","submit":true}"""),
            ),
        )

        assertEquals(AutonomyDomain.EXTERNAL_ACTIONS, submit.domain)
        assertEquals(ActionRisk.HIGH, submit.risk)
        assertFalse(submit.reversible)
        assertTrue(RuntimeToolDecisionPolicy.requiresConfirmation(allAuto, submit, now = 1L))
    }

    @Test
    fun paymentKeywordWinsOverDomainAutoAndAlwaysConfirms() {
        val allAuto = AutonomyPolicy().setAllDelegable(AutonomyRule.AUTO)
        val pay = requireNotNull(
            RuntimeToolDecisionPolicy.classify(
                call("browser_use", """{"action":"click","selector":"#checkout","text":"支付宝付款"}"""),
            ),
        )

        assertEquals(AutonomyDomain.PAYMENTS, pay.domain)
        assertTrue(pay.involvesPayment)
        assertTrue(RuntimeToolDecisionPolicy.requiresConfirmation(allAuto, pay, now = 1L))
    }

    @Test
    fun terminalIsHighRiskAndNeverAuto() {
        val allAuto = AutonomyPolicy().setAllDelegable(AutonomyRule.AUTO)
        val terminal = requireNotNull(RuntimeToolDecisionPolicy.classify(call("terminal", """{"command":"rm -rf /sdcard/backup"}""")))

        assertEquals(AutonomyDomain.SYSTEM_SETTINGS, terminal.domain)
        assertEquals(ActionRisk.HIGH, terminal.risk)
        assertFalse(terminal.reversible)
        assertTrue(RuntimeToolDecisionPolicy.requiresConfirmation(allAuto, terminal, now = 1L))
    }

    private fun call(name: String, json: String) = AgentModelClient.ToolCall(
        id = "call-$name",
        name = name,
        argumentsJson = json,
    )
}
