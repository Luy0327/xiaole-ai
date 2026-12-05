package ai.xiaole.app.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 无人值守决策策略（design_draft §5.2 / §7.4 P36 / R29）：
 * 新增字段，与 [ScheduledTaskMisfirePolicy]（错过触发的补跑/跳过）无关，不得混用。
 */
class ScheduledTaskUnattendedPolicyTest {

    @Test
    fun defaultPolicyIsWaitAndRemind() {
        val task = ScheduledTask(id = "t-1", name = "早报", prompt = "总结昨日新闻")

        assertEquals(ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND, task.unattendedPolicy)
    }

    @Test
    fun wireValueRoundTripsThroughFromPersistedValue() {
        assertEquals("wait_and_remind", ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND.wireValue)
        assertEquals("skip_occurrence", ScheduledTaskUnattendedPolicy.SKIP_OCCURRENCE.wireValue)
        for (policy in ScheduledTaskUnattendedPolicy.entries) {
            assertEquals(policy, ScheduledTaskUnattendedPolicy.fromPersistedValue(policy.wireValue))
        }
    }

    @Test
    fun fromPersistedValueFallsBackToWaitAndRemind() {
        assertEquals(
            ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND,
            ScheduledTaskUnattendedPolicy.fromPersistedValue(null),
        )
        assertEquals(
            ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND,
            ScheduledTaskUnattendedPolicy.fromPersistedValue(""),
        )
        assertEquals(
            ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND,
            ScheduledTaskUnattendedPolicy.fromPersistedValue("unknown_policy"),
        )
        // misfire 策略的 wireValue 不得被误认为无人值守策略。
        assertEquals(
            ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND,
            ScheduledTaskUnattendedPolicy.fromPersistedValue(ScheduledTaskMisfirePolicy.SKIP.wireValue),
        )
    }

    @Test
    fun legacyJsonWithoutUnattendedPolicyDeserializesToWaitAndRemind() {
        val legacyJson = """
            {"id":"t-1","name":"早报","prompt":"总结昨日新闻","enabled":true,
             "misfirePolicy":"RUN_ONCE_WITHIN_WINDOW","misfireWindowMinutes":180,
             "deliveryMode":"ALWAYS","showRunningNotification":false,"sessionMode":"ISOLATED",
             "timeoutSeconds":300,"memo":"","memoUpdatedAt":0,"consecutiveFailures":0,
             "createdAt":1,"updatedAt":1}
        """.trimIndent()

        val decoded = Json.decodeFromString<ScheduledTask>(legacyJson)

        assertEquals(ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND, decoded.unattendedPolicy)
    }

    @Test
    fun unattendedPolicyRoundTripsThroughJsonWithWireValue() {
        val skipTask = ScheduledTask(
            id = "t-2",
            name = "巡检",
            prompt = "检查构建状态",
            unattendedPolicy = ScheduledTaskUnattendedPolicy.SKIP_OCCURRENCE,
        )

        val encoded = Json.encodeToString(skipTask)
        assertTrue("JSON 应序列化 wireValue", encoded.contains("\"skip_occurrence\""))

        val decoded = Json.decodeFromString<ScheduledTask>(encoded)
        assertEquals(ScheduledTaskUnattendedPolicy.SKIP_OCCURRENCE, decoded.unattendedPolicy)
    }
}
