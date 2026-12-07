package ai.xiaole.app.agent.companion.device

import ai.xiaole.app.agent.companion.device.CompanionDeviceContextExecutor.AccessEvidence
import ai.xiaole.app.agent.companion.device.CompanionDeviceContextExecutor.Capability
import ai.xiaole.app.agent.companion.device.CompanionDeviceContextExecutor.DeviceContextAccess
import ai.xiaole.app.agent.companion.device.CompanionDeviceContextExecutor.DeviceFact
import ai.xiaole.app.agent.companion.device.CompanionDeviceContextExecutor.InvocationEvidence
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionDeviceContextExecutorTest {
    private val now = 1_000_000L

    @Test
    fun refusesWhenInvocationWasNotExplicitOrForeground() = runBlocking {
        val access = FakeAccess(granted = true)
        val executor = CompanionDeviceContextExecutor(access, clock = { now })

        val result = executor.execute(args("location"), InvocationEvidence(false, true, now))

        assertEquals("EXPLICIT_FOREGROUND_REQUEST_REQUIRED", JSONObject(result.content).getString("code"))
        assertTrue(access.reads.isEmpty())
    }

    @Test
    fun refusesStaleInvocationEvidence() = runBlocking {
        val access = FakeAccess(granted = true)
        val executor = CompanionDeviceContextExecutor(access, clock = { now })

        val result = executor.execute(args("location"), InvocationEvidence(true, true, now - 5_001))

        assertEquals("EXPLICIT_FOREGROUND_REQUEST_REQUIRED", JSONObject(result.content).getString("code"))
        assertTrue(access.reads.isEmpty())
    }

    @Test
    fun refusesUnknownOrRepeatedCategoriesBeforeReading() = runBlocking {
        val access = FakeAccess(granted = true)
        val executor = CompanionDeviceContextExecutor(access, clock = { now })
        val invocation = invocation(now, Capability.LOCATION)

        val unknown = executor.execute(args("camera"), invocation)
        val repeated = executor.execute(args("location", "location"), invocation)

        assertEquals("CATEGORY_UNSUPPORTED", JSONObject(unknown.content).getString("code"))
        assertEquals("CATEGORY_DUPLICATE", JSONObject(repeated.content).getString("code"))
        assertTrue(access.reads.isEmpty())
    }

    @Test
    fun unverifiedAndRevokedCapabilitiesAreNotRead() = runBlocking {
        val access = FakeAccess(granted = false)
        val executor = CompanionDeviceContextExecutor(access, clock = { now })

        val result = executor.execute(args("notifications"), invocation(now, Capability.NOTIFICATIONS))
        val json = JSONObject(result.content)

        assertTrue(result.sensitive)
        assertTrue(access.reads.isEmpty())
        assertEquals(0, json.getJSONArray("sections").length())
        assertEquals("notifications", json.getJSONArray("unavailable_or_unverified").getString(0))
    }

    @Test
    fun wrongCapabilityOrStalePermissionEvidenceDoesNotRead() = runBlocking {
        val wrongCapability = FakeAccess(granted = true).apply {
            evidence = AccessEvidence(Capability.CALENDAR, granted = true, verifiedAtMillis = now)
        }
        val stale = FakeAccess(granted = true).apply {
            evidence = AccessEvidence(Capability.LOCATION, granted = true, verifiedAtMillis = now - 5_001)
        }
        val invocation = invocation(now, Capability.LOCATION)

        val first = CompanionDeviceContextExecutor(wrongCapability, clock = { now })
            .execute(args("location"), invocation)
        val second = CompanionDeviceContextExecutor(stale, clock = { now })
            .execute(args("location"), invocation)

        assertTrue(wrongCapability.reads.isEmpty())
        assertTrue(stale.reads.isEmpty())
        assertEquals(1, JSONObject(first.content).getJSONArray("unavailable_or_unverified").length())
        assertEquals(1, JSONObject(second.content).getJSONArray("unavailable_or_unverified").length())
    }

    @Test
    fun onlyAllowlistedCoarseLocationAndCalendarFactsAreReturned() = runBlocking {
        val access = FakeAccess(granted = true).apply {
            facts = mapOf(
                Capability.LOCATION to listOf(DeviceFact("area", "上海市·徐汇区"), DeviceFact("latitude", "31.2")),
                Capability.CALENDAR to listOf(
                    DeviceFact("today_event_count", "3"),
                    DeviceFact("next_event_time", "今天 14:30"),
                    DeviceFact("event_title", "私人事项"),
                ),
            )
        }
        val executor = CompanionDeviceContextExecutor(access, clock = { now })

        val result = executor.execute(args("location", "calendar"), invocation(now, Capability.LOCATION, Capability.CALENDAR))
        val json = JSONObject(result.content)
        val sections = json.getJSONArray("sections")

        assertTrue(result.sensitive)
        assertEquals(1, sections.length())
        assertEquals("calendar", sections.getJSONObject(0).getString("category"))
        assertEquals(2, sections.getJSONObject(0).getJSONArray("facts").length())
        val calendarFacts = sections.getJSONObject(0).getJSONArray("facts")
        assertEquals("3", calendarFacts.getJSONObject(0).getString("value"))
        assertEquals("今天 14:30", calendarFacts.getJSONObject(1).getString("value"))
        assertEquals("location", json.getJSONArray("unavailable_or_unverified").getString(0))
        assertEquals(listOf(Capability.LOCATION, Capability.CALENDAR), access.reads)
    }

    @Test
    fun sensitiveCategoriesDoNotPassRawLabelsOrBodies() = runBlocking {
        val access = FakeAccess(granted = true).apply {
            facts = mapOf(
                Capability.NOTIFICATIONS to listOf(
                    DeviceFact("recent_count", "4"),
                    DeviceFact("notification_body", "私人消息正文"),
                    DeviceFact("unread_count", "3"),
                ),
                Capability.APP_USAGE to listOf(
                    DeviceFact("active_category", "communication"),
                    DeviceFact("package_name", "com.private.app"),
                    DeviceFact("usage_minutes", "20"),
                ),
            )
        }
        val executor = CompanionDeviceContextExecutor(access, clock = { now })

        val result = executor.execute(args("notifications", "app_usage"), invocation(now, Capability.NOTIFICATIONS, Capability.APP_USAGE))
        val content = result.content

        assertFalse(content.contains("私人消息正文"))
        assertFalse(content.contains("com.private.app"))
        assertTrue(content.contains("recent_count"))
        assertTrue(content.contains("communication"))
        assertEquals(2, JSONObject(content).getJSONArray("sections").length())
    }

    @Test
    fun enforcesCategoryFactCountAndValueBounds() = runBlocking {
        val access = FakeAccess(granted = true).apply {
            facts = mapOf(
                Capability.DEVICE_STATE to (0 until 12).map { DeviceFact("battery_percent", "42") } +
                    DeviceFact("battery_percent", "999"),
            )
        }
        val executor = CompanionDeviceContextExecutor(access, clock = { now })

        val result = executor.execute(args("device_state"), invocation(now, Capability.DEVICE_STATE))
        val facts = JSONObject(result.content).getJSONArray("sections").getJSONObject(0).getJSONArray("facts")

        assertEquals(8, facts.length())
        assertEquals("42", facts.getJSONObject(0).getString("value"))
    }

    @Test
    fun catalogDeclaresExplicitCategoryOnlyReadTool() {
        val tools = JSONArray()
        CompanionDeviceContextCatalog.appendTo(tools)
        val function = tools.getJSONObject(0).getJSONObject("function")
        val parameters = function.getJSONObject("parameters")

        assertEquals("companion_device_context", function.getString("name"))
        assertTrue(function.getString("description").contains("本轮明确要求"))
        assertTrue(function.getString("description").contains("未授权"))
        assertEquals("categories", parameters.getJSONArray("required").getString(0))
        assertFalse(parameters.getBoolean("additionalProperties"))
        assertEquals(Capability.entries.size, parameters.getJSONObject("properties").getJSONObject("categories").getInt("maxItems"))
    }

    private fun invocation(now: Long, vararg allowed: Capability) = InvocationEvidence(
        explicitUserRequest = true,
        appForeground = true,
        verifiedAtMillis = now,
        allowedCapabilities = allowed.toSet(),
    )

    private fun args(vararg categories: String): String =
        JSONObject().put("categories", JSONArray(categories.toList())).toString()

    private class FakeAccess(
        private val granted: Boolean,
    ) : DeviceContextAccess {
        val reads = mutableListOf<Capability>()
        var evidence: AccessEvidence? = null
        var facts: Map<Capability, List<DeviceFact>> = mapOf(
            Capability.LOCATION to listOf(DeviceFact("area", "上海市")),
            Capability.CALENDAR to listOf(DeviceFact("today_event_count", "2")),
            Capability.NOTIFICATIONS to listOf(DeviceFact("recent_count", "2")),
            Capability.APP_USAGE to listOf(DeviceFact("active_category", "work")),
            Capability.HEALTH to listOf(DeviceFact("steps", "6000")),
            Capability.DEVICE_STATE to listOf(DeviceFact("battery_percent", "42")),
        )

        override fun authorization(capability: Capability): AccessEvidence =
            evidence ?: AccessEvidence(capability, granted, 1_000_000L)

        override suspend fun read(capability: Capability): List<DeviceFact> {
            reads += capability
            return facts[capability].orEmpty()
        }
    }
}
