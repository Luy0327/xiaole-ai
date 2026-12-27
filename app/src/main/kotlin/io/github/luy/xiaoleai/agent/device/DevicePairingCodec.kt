package io.github.luy.xiaoleai.agent.device

import android.util.Base64
import io.github.luy.xiaoleai.data.model.DeviceCapability
import io.github.luy.xiaoleai.data.model.DeviceRole
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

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
        val endpoint: InetSocketAddress? = null,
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

    fun encodeInvite(invite: Invite): String {
        val json = JSONObject()
            .put("k", "invite")
            .put("v", if (invite.endpoint == null) 1 else 2)
            .put("device_id", invite.deviceId)
            .put("device_name", invite.deviceName)
            .put("token", invite.token)
            .put("expires_at_ms", invite.expiresAtMs)
        invite.endpoint?.let { json.put("host", it.address.hostAddress).put("port", it.port) }
        return encode(json)
    }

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
        if (raw.length > 4096) return null
        val code = raw.trim()
        if (!code.startsWith(PREFIX)) return null
        val bytes = runCatching {
            Base64.decode(code.removePrefix(PREFIX), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }.getOrNull() ?: return null
        val json = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val version = json.optInt("v")
        if (version !in 1..2) return null
        val deviceId = json.field("device_id", 128) ?: return null
        val deviceName = json.field("device_name", 128) ?: return null
        val token = json.field("token", 64) ?: return null
        return when (json.optString("k")) {
            "invite" -> {
                val endpoint = if (version == 2) {
                    if (!token.matches(Regex("[0-9a-f]{32}"))) return null
                    val octets = json.optString("host").split('.')
                    if (octets.size != 4) return null
                    val address = InetAddress.getByAddress(octets.map { part ->
                        part.toIntOrNull()?.takeIf { it in 0..255 }?.toByte() ?: return null
                    }.toByteArray())
                    val port = json.optInt("port")
                    if (!address.isSiteLocalAddress || port !in 1024..65535) return null
                    InetSocketAddress(address, port)
                } else null
                Invite(deviceId, deviceName, token, json.optLong("expires_at_ms"), endpoint)
            }
            "accept" -> {
                if (version != 1) return null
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

    private fun JSONObject.field(key: String, limit: Int): String? =
        (opt(key) as? String)?.takeIf { it.isNotBlank() && it.length <= limit && it.none(Char::isISOControl) }

    private fun encode(json: JSONObject): String =
        PREFIX + Base64.encodeToString(
            json.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
}
