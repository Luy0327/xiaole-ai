package io.github.luy.xiaoleai.agent.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.NetworkCapabilities
import io.github.luy.xiaoleai.agent.device.DevicePairingCodec.Invite
import io.github.luy.xiaoleai.data.model.DeviceRole
import io.github.luy.xiaoleai.data.model.PairedDevice
import io.github.luy.xiaoleai.data.repository.DeviceRegistryState
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class DevicePairingLan(
    private val self: DeviceRegistryState,
    private val localAddress: InetAddress,
    prefixLength: Int,
    private val register: (PairedDevice) -> Boolean,
) {
    class Expired : IOException()
    class SaveFailed : IOException()
    class PeerNotConfirmed : IOException()

    private val subnet = IpPrefix(localAddress, prefixLength)

    suspend fun host(display: suspend (Invite) -> Unit): PairedDevice = withContext(Dispatchers.IO) {
        ServerSocket(0, 2, localAddress).use { server ->
            server.soTimeout = 500
            val invite = Invite(
                self.selfId, self.selfName, DevicePairingCodec.newToken(),
                System.currentTimeMillis() + DevicePairingCodec.INVITE_TTL_MS,
                server.localSocketAddress as InetSocketAddress,
            )
            display(invite)
            while (invite.expiresAtMs > System.currentTimeMillis()) {
                currentCoroutineContext().ensureActive()
                val socket = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }
                socket.use exchange@{
                    if (!subnet.contains(socket.inetAddress)) return@exchange
                    val accept = try {
                        DevicePairingCodec.decode(socket.receive(invite, REQUEST)) as? DevicePairingCodec.Accept
                    } catch (_: GeneralSecurityException) {
                        null
                    } catch (_: IOException) {
                        null
                    } ?: return@exchange
                    if (accept.token != invite.token || accept.peerId != self.selfId ||
                        accept.deviceId == self.selfId || accept.role != DeviceRole.LINK
                    ) return@exchange
                    val device = save(invite, accept.deviceId, accept.deviceName, DeviceRole.LINK)
                    try {
                        socket.send(invite, RECEIPT, accept.deviceId)
                        if (socket.receive(invite, SAVED) != self.selfId) throw PeerNotConfirmed()
                    } catch (_: IOException) {
                        throw PeerNotConfirmed()
                    } catch (_: GeneralSecurityException) {
                        throw PeerNotConfirmed()
                    }
                    return@withContext device
                }
            }
            throw Expired()
        }
    }

    suspend fun join(invite: Invite): PairedDevice = withContext(Dispatchers.IO) {
        val endpoint = invite.endpoint ?: throw IOException()
        if (!subnet.contains(endpoint.address) || invite.deviceId == self.selfId) throw IOException()
        if (invite.expiresAtMs <= System.currentTimeMillis()) throw Expired()
        Socket().use { socket ->
            socket.bind(InetSocketAddress(localAddress, 0))
            socket.connect(endpoint, TIMEOUT_MS)
            socket.send(invite, REQUEST, response(self, invite))
            if (socket.receive(invite, RECEIPT) != self.selfId) throw IOException()
            val device = save(invite, invite.deviceId, invite.deviceName, DeviceRole.PRIMARY)
            socket.send(invite, SAVED, invite.deviceId)
            device
        }
    }

    private suspend fun save(invite: Invite, id: String, name: String, role: DeviceRole): PairedDevice {
        currentCoroutineContext().ensureActive()
        val now = System.currentTimeMillis()
        if (now >= invite.expiresAtMs) throw Expired()
        val device = PairedDevice(id, name, role, emptySet(), now, lastSeenAtMs = now)
        if (!register(device)) throw SaveFailed()
        return device
    }

    private fun Socket.send(invite: Invite, direction: Byte, text: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, invite.key())
        cipher.updateAAD(byteArrayOf(direction))
        val message = cipher.iv + cipher.doFinal(text.toByteArray())
        DataOutputStream(getOutputStream()).apply {
            writeShort(message.size)
            write(message)
            flush()
        }
    }

    private suspend fun Socket.receive(invite: Invite, direction: Byte): String {
        soTimeout = TIMEOUT_MS
        val input = DataInputStream(getInputStream())
        val size = input.readUnsignedShort()
        if (size !in (IV_SIZE + 16)..4096) throw IOException()
        val message = ByteArray(size)
        val deadline = System.nanoTime() + TIMEOUT_MS * 1_000_000L
        var offset = 0
        while (offset < size) {
            currentCoroutineContext().ensureActive()
            if (System.nanoTime() > deadline) throw SocketTimeoutException()
            val count = input.read(message, offset, size - offset)
            if (count < 0) throw IOException()
            offset += count
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, invite.key(), GCMParameterSpec(128, message, 0, IV_SIZE))
        cipher.updateAAD(byteArrayOf(direction))
        return cipher.doFinal(message, IV_SIZE, size - IV_SIZE).decodeToString()
    }

    private fun Invite.key() = SecretKeySpec(token.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), "AES")

    companion object {
        private const val TIMEOUT_MS = 5_000
        private const val IV_SIZE = 12
        private const val REQUEST: Byte = 1
        private const val RECEIPT: Byte = 2
        private const val SAVED: Byte = 3

        fun response(self: DeviceRegistryState, invite: Invite): String = DevicePairingCodec.encodeAccept(
            self.selfId, self.selfName, invite.token, invite.deviceId, DeviceRole.LINK, emptySet(),
        )

        fun localLink(context: Context): LinkAddress? {
            val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val network = connectivity.activeNetwork ?: return null
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return null
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) return null
            return connectivity.getLinkProperties(network)?.linkAddresses?.firstOrNull {
                it.address is Inet4Address && it.address.isSiteLocalAddress
            }
        }
    }
}
