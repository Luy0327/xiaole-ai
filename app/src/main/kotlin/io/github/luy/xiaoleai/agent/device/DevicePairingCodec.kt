package io.github.luy.xiaoleai.agent.device

import android.util.Base64
import io.github.luy.xiaoleai.data.model.DeviceCapability
import io.github.luy.xiaoleai.data.model.DeviceRole
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * 设备配对码协议（离线交换）：本机生成邀请码，对方设备接受后返回确认码，本机核对后完成配对。
 * 编码为带前缀的 URL-safe Base64 JSON；配对令牌只在本机待确认邀请里保留，过期即失效。
 */
internal object DevicePairingCodec {
    const val INVITE_TTL_MS = 10 * 60 * 1000L
    private const val PREFIX = "xiaole-ai-pair:"

    sealed interface Payload {
        val deviceId: String
        val deviceName: String
        val token: String
    }

    data class Invite(
        override val deviceId: String,
        override val deviceName: String,
        override val token: String,
        val expiresAtMs: Long,
    ) : Payload

    data class Accept(
        override val deviceId: String,
        override val deviceName: String,
        override val token: String,
        val peerId: String,
        val role: DeviceRole,
        val capabilities: Set<String>,
    ) : Payload

    fun newToken(): String = UUID.randomUUID().toString().replace("-", "")

    fun encodeInvite(deviceId: String, deviceName: String, token: String, expiresAtMs: Long): String =
        encode(
            JSONObject()
                .put("k", "invite")
                .put("v", 1)
                .put("device_id", deviceId)
                .put("device_name", deviceName)
                .put("token", token)
                .put("expires_at_ms", expiresAtMs),
        )

    fun encodeAccept(
        deviceId: String,
        deviceName: String,
        token: String,
        peerId: String,
        role: DeviceRole,
        capabilities: Set<String>,
    ): String {
        val caps = JSONArray()
        capabilities.forEach { caps.put(it) }
        return encode(
            JSONObject()
                .put("k", "accept")
                .put("v", 1)
                .put("device_id", deviceId)
                .put("device_name", deviceName)
                .put("token", token)
                .put("peer_id", peerId)
                .put("role", role.wire)
                .put("capabilities", caps),
        )
    }

    fun decode(raw: String): Payload? {
        val code = raw.trim()
        if (!code.startsWith(PREFIX)) return null
        val bytes = runCatching {
            Base64.decode(code.removePrefix(PREFIX), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }.getOrNull() ?: return null
        val json = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        if (json.optInt("v") != 1) return null
        val deviceId = json.optString("device_id").takeIf { it.isNotBlank() } ?: return null
        val deviceName = json.optString("device_name").takeIf { it.isNotBlank() } ?: return null
        val token = json.optString("token").takeIf { it.isNotBlank() } ?: return null
        return when (json.optString("k")) {
            "invite" -> Invite(deviceId, deviceName, token, json.optLong("expires_at_ms"))
            "accept" -> {
                val role = DeviceRole.fromWire(json.optString("role")) ?: return null
                val peerId = json.optString("peer_id").takeIf { it.isNotBlank() } ?: return null
                val capabilities = buildSet {
                    val caps = json.optJSONArray("capabilities") ?: JSONArray()
                    for (index in 0 until caps.length()) {
                        DeviceCapability.fromWire(caps.optString(index))?.let { add(it.wire) }
                    }
                }
                Accept(deviceId, deviceName, token, peerId, role, capabilities)
            }
            else -> null
        }
    }

    private fun encode(json: JSONObject): String =
        PREFIX + Base64.encodeToString(
            json.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
}
