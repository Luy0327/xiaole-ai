package ai.xiaole.app.agent.companion

import ai.xiaole.app.agent.companion.creative.CreativeToolCatalog
import ai.xiaole.app.agent.companion.device.CompanionDeviceContextExecutor.Capability
import ai.xiaole.app.agent.companion.together.CompanionTogetherToolCatalog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionToolInvocationPolicyTest {
    @Test
    fun deviceReadsNeedExplicitReadIntentAndNamedCategory() {
        assertTrue(CompanionToolInvocationPolicy.explicitDeviceCapabilities("今天日历上有什么？").isEmpty())
        assertEquals(
            setOf(Capability.CALENDAR),
            CompanionToolInvocationPolicy.explicitDeviceCapabilities("请查看我的今天日历安排"),
        )
        assertEquals(
            setOf(Capability.CALENDAR, Capability.NOTIFICATIONS),
            CompanionToolInvocationPolicy.explicitDeviceCapabilities("查一下我的日历和通知摘要"),
        )
    }

    @Test
    fun negatedDeviceReadIsNeverAuthorized() {
        assertTrue(CompanionToolInvocationPolicy.explicitDeviceCapabilities("虽然提到位置，但不要读取我的位置").isEmpty())
        assertTrue(CompanionToolInvocationPolicy.explicitDeviceCapabilities("Don't read my notifications").isEmpty())
    }

    @Test
    fun creativeWritesNeedMatchingCurrentRequestAndRejectNegation() {
        assertTrue(CompanionToolInvocationPolicy.allowsCreativeWrite("请续写这篇小说", JSONObject().put("action", "append")))
        assertFalse(CompanionToolInvocationPolicy.allowsCreativeWrite("请续写这篇小说", JSONObject().put("action", "create")))
        assertTrue(CompanionToolInvocationPolicy.allowsCreativeWrite("请新建小说项目", JSONObject().put("action", "create")))
        assertFalse(CompanionToolInvocationPolicy.allowsCreativeWrite("请写小说，但不要续写", JSONObject().put("action", "append")))
        assertFalse(CompanionToolInvocationPolicy.allowsCreativeWrite("请续写这篇小说", JSONObject()))
        assertFalse(CreativeToolCatalog.isRoleOwner("assistant"))
        assertTrue(CreativeToolCatalog.isRoleOwner("character:alice"))
    }

    @Test
    fun togetherWritesNeedMatchingModeAndAction() {
        assertTrue(CompanionToolInvocationPolicy.allowsTogetherWrite(
            "请跟我打电话聊天", JSONObject().put("action", "begin").put("mode", "voice"),
        ))
        assertFalse(CompanionToolInvocationPolicy.allowsTogetherWrite(
            "请跟我打电话聊天", JSONObject().put("action", "begin").put("mode", "watch"),
        ))
        assertTrue(CompanionToolInvocationPolicy.allowsTogetherWrite(
            "请结束共同活动记录", JSONObject().put("action", "end"),
        ))
        assertTrue(CompanionToolInvocationPolicy.allowsTogetherWrite(
            "请结束共同活动记录", JSONObject().put("action", "end"),
        ))
        assertFalse(CompanionToolInvocationPolicy.allowsTogetherWrite(
            "结束记录，但不要结束共同活动", JSONObject().put("action", "end"),
        ))
        assertTrue(CompanionTogetherToolCatalog.isWriteAction(JSONObject().put("action", "begin")))
    }
}
