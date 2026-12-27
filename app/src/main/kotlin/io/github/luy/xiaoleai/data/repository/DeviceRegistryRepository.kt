package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import io.github.luy.xiaoleai.agent.device.DevicePairingCodec
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.safeLogType
import io.github.luy.xiaoleai.data.model.DeviceCapability
import io.github.luy.xiaoleai.data.model.DeviceRole
import io.github.luy.xiaoleai.data.model.PairedDevice
import io.github.luy.xiaoleai.data.model.PairingInvite
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本机设备身份与已配对设备登记（主脑 / 小乐 Link / 电脑扩展）。
 * 配对设备的每项能力单独授权，默认拒绝；撤销后立即失效。
 */
internal object DeviceRegistryRepository {
    private const val FILE_NAME = "devices.json"

    private val lock = Any()
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var loaded = false
    private val mutableState = MutableStateFlow<DeviceRegistryState?>(null)
    val state: StateFlow<DeviceRegistryState?> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            val ctx = context.applicationContext
            appContext = ctx
            if (loaded) return
            loaded = true
            val stored = readLocked(ctx)
            val state = stored ?: DeviceRegistryState(
                selfId = UUID.randomUUID().toString(),
                selfName = Build.MODEL.orEmpty().ifBlank { "xiaole-ai" },
                pairedDevices = emptyList(),
                pendingInvites = emptyList(),
            )
            mutableState.value = state
            if (stored == null) persistLocked(state)
        }
    }

    fun renameSelf(name: String) {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return
        update { it.copy(selfName = clean) }
    }

    fun createInvite(now: Long = System.currentTimeMillis()): DevicePairingCodec.Invite? = synchronized(lock) {
        val state = mutableState.value ?: return null
        val token = DevicePairingCodec.newToken()
        val invite = PairingInvite(token = token, createdAtMs = now, expiresAtMs = now + DevicePairingCodec.INVITE_TTL_MS)
        val next = state.copy(
            pendingInvites = (state.pendingInvites.filter { it.expiresAtMs > now } + invite).takeLast(5),
        )
        if (!commitLocked(next)) return null
        DevicePairingCodec.Invite(state.selfId, state.selfName, token, invite.expiresAtMs)
    }

    /** 对方返回的确认码：核对令牌、被邀请方身份与角色后，登记为已配对设备。 */
    fun completePairing(accept: DevicePairingCodec.Accept, now: Long = System.currentTimeMillis()): PairedDevice? = synchronized(lock) {
        val state = mutableState.value ?: return null
        if (accept.peerId != state.selfId || accept.deviceId == state.selfId) return null
        if (accept.role == DeviceRole.PRIMARY) return null
        val invite = state.pendingInvites.firstOrNull { it.token == accept.token && it.expiresAtMs > now } ?: return null
        val device = PairedDevice(
            id = accept.deviceId,
            name = accept.deviceName,
            role = accept.role,
            capabilities = emptySet(),
            pairedAtMs = now,
        )
        val next = state.copy(
            pairedDevices = state.pairedDevices.filterNot { it.id == device.id } + device,
            pendingInvites = state.pendingInvites.filterNot { it.token == invite.token },
        )
        if (commitLocked(next)) device else null
    }

    /** 登记一台已配对设备；同一 id 再次登记会替换。 */
    fun addPairedDevice(device: PairedDevice): Boolean = synchronized(lock) {
        val state = mutableState.value ?: return false
        if (device.id == state.selfId) return false
        val next = state.copy(pairedDevices = state.pairedDevices.filterNot { it.id == device.id } + device)
        commitLocked(next)
    }

    private fun commitLocked(next: DeviceRegistryState): Boolean {
        if (!persistLocked(next)) return false
        mutableState.value = next
        return true
    }

    fun setCapability(deviceId: String, capability: DeviceCapability, allowed: Boolean) {
        update { state ->
            state.copy(pairedDevices = state.pairedDevices.map { device ->
                if (device.id != deviceId) return@map device
                val next = if (allowed) device.capabilities + capability.wire else device.capabilities - capability.wire
                device.copy(capabilities = next)
            })
        }
    }

    fun revoke(deviceId: String) {
        update { state ->
            state.copy(pairedDevices = state.pairedDevices.map { device ->
                if (device.id == deviceId) device.copy(revoked = true, capabilities = emptySet()) else device
            })
        }
    }

    private fun update(transform: (DeviceRegistryState) -> DeviceRegistryState) {
        synchronized(lock) {
            val current = mutableState.value ?: return
            val next = transform(current)
            if (next == current) return
            commitLocked(next)
        }
    }

    private fun readLocked(context: Context): DeviceRegistryState? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return null
        return runCatching {
            val json = JSONObject(AtomicFile(file).readFully().toString(Charsets.UTF_8))
            val selfId = json.optString("self_id").takeIf { it.isNotBlank() } ?: return null
            val selfName = json.optString("self_name").takeIf { it.isNotBlank() } ?: "xiaole-ai"
            val array = json.optJSONArray("paired_devices") ?: JSONArray()
            val devices = buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = item.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val role = DeviceRole.fromWire(item.optString("role")) ?: continue
                    val capabilities = item.optJSONArray("capabilities")?.let { caps ->
                        buildSet {
                            for (capIndex in 0 until caps.length()) {
                                DeviceCapability.fromWire(caps.optString(capIndex))?.let { add(it.wire) }
                            }
                        }
                    }.orEmpty()
                    add(
                        PairedDevice(
                            id = id,
                            name = name,
                            role = role,
                            capabilities = capabilities,
                            pairedAtMs = item.optLong("paired_at_ms"),
                            lastSeenAtMs = item.optLong("last_seen_at_ms").takeIf { it > 0L },
                            revoked = item.optBoolean("revoked", false),
                        ),
                    )
                }
            }
            val inviteArray = json.optJSONArray("pending_invites") ?: JSONArray()
            val invites = buildList {
                for (index in 0 until inviteArray.length()) {
                    val item = inviteArray.optJSONObject(index) ?: continue
                    val token = item.optString("token").takeIf { it.isNotEmpty() } ?: continue
                    add(
                        PairingInvite(
                            token = token,
                            createdAtMs = item.optLong("created_at_ms"),
                            expiresAtMs = item.optLong("expires_at_ms"),
                        ),
                    )
                }
            }
            DeviceRegistryState(selfId = selfId, selfName = selfName, pairedDevices = devices, pendingInvites = invites)
        }.getOrElse { failure ->
            AndroidAgentLogger.warnThrottled("device_registry_read_failed") {
                "Device registry unreadable: type=${failure.safeLogType()}"
            }
            null
        }
    }

    private fun persistLocked(state: DeviceRegistryState): Boolean {
        val context = appContext ?: return false
        return runCatching {
            val array = JSONArray()
            state.pairedDevices.forEach { device ->
                array.put(
                    JSONObject()
                        .put("id", device.id)
                        .put("name", device.name)
                        .put("role", device.role.wire)
                        .put("capabilities", JSONArray(device.capabilities.toList()))
                        .put("paired_at_ms", device.pairedAtMs)
                        .put("last_seen_at_ms", device.lastSeenAtMs ?: 0L)
                        .put("revoked", device.revoked),
                )
            }
            val invites = JSONArray()
            state.pendingInvites.forEach { invite ->
                invites.put(
                    JSONObject()
                        .put("token", invite.token)
                        .put("created_at_ms", invite.createdAtMs)
                        .put("expires_at_ms", invite.expiresAtMs),
                )
            }
            val json = JSONObject()
                .put("version", 1)
                .put("self_id", state.selfId)
                .put("self_name", state.selfName)
                .put("paired_devices", array)
                .put("pending_invites", invites)
            val atomic = AtomicFile(File(context.filesDir, FILE_NAME))
            val output = atomic.startWrite()
            try {
                output.write(json.toString().toByteArray(Charsets.UTF_8))
                atomic.finishWrite(output)
            } catch (failure: Throwable) {
                atomic.failWrite(output)
                throw failure
            }
        }.onFailure { failure ->
            AndroidAgentLogger.warnThrottled("device_registry_write_failed") {
                "Device registry could not be saved: type=${failure.safeLogType()}"
            }
        }.isSuccess
    }
}

internal data class DeviceRegistryState(
    val selfId: String,
    val selfName: String,
    val pairedDevices: List<PairedDevice>,
    val pendingInvites: List<PairingInvite> = emptyList(),
)
