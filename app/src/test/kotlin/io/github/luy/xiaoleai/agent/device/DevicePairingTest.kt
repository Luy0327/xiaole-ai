package io.github.luy.xiaoleai.agent.device

import android.app.Application
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.luy.xiaoleai.agent.device.DevicePairingCodec.Invite
import io.github.luy.xiaoleai.data.lore.AndroidAtomicFileRenameShadow
import io.github.luy.xiaoleai.data.model.DeviceCapability
import io.github.luy.xiaoleai.data.model.DeviceRole
import io.github.luy.xiaoleai.data.model.PairedDevice
import io.github.luy.xiaoleai.data.repository.DeviceRegistryRepository
import io.github.luy.xiaoleai.data.repository.DeviceRegistryState
import io.github.luy.xiaoleai.ui.components.qrCodeImage
import io.github.luy.xiaoleai.ui.screens.settings.decodeDeviceQr
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], shadows = [AndroidAtomicFileRenameShadow::class])
class DevicePairingTest {
    private val primary = DeviceRegistryState("host", "主机", emptyList())
    private val phone = DeviceRegistryState("phone", "新手机", emptyList())
    private val local = InetAddress.getByName("127.0.0.1")

    @Test
    fun qrRoundTripAndInvalidDestinations() {
        val invite = Invite("host", "主机", DevicePairingCodec.newToken(), 1000, InetSocketAddress("192.168.1.8", 34201))
        val code = DevicePairingCodec.encodeInvite(invite)
        val frame = checkNotNull(qrCodeImage(code)).asAndroidBitmap()
        val decoded = decodeDeviceQr(frame, IntArray(frame.width * frame.height))
        assertEquals(code, decoded)
        assertEquals(invite, DevicePairingCodec.decode(checkNotNull(decoded)))
        listOf("127.0.0.1", "0.0.0.0", "192.0.2.1").forEach { address ->
            val invalid = invite.copy(endpoint = InetSocketAddress(address, 34201))
            assertNull(DevicePairingCodec.decode(DevicePairingCodec.encodeInvite(invalid)))
        }
        assertNull(DevicePairingCodec.decode("not a pairing code"))
    }

    @Test
    fun oneScanRegistersBothPeersOnceWithNoGrants() = runBlocking {
        withTimeout(15_000) {
            val hostDevices = mutableListOf<PairedDevice>()
            val phoneDevices = mutableListOf<PairedDevice>()
            val host = DevicePairingLan(primary, local, 8, hostDevices::add)
            val client = DevicePairingLan(phone, local, 8, phoneDevices::add)
            val ready = CompletableDeferred<Invite>()
            val result = async { host.host { ready.complete(it) } }
            val invite = ready.await()
            val remote = client.join(invite)
            assertEquals(hostDevices.single(), result.await())
            assertEquals(phoneDevices.single(), remote)
            assertEquals(DeviceRole.PRIMARY, remote.role)
            assertEquals(primary.selfId, remote.id)
            assertEquals(DeviceRole.LINK, hostDevices.single().role)
            assertEquals(phone.selfName, hostDevices.single().name)
            assertTrue((phoneDevices + hostDevices).all { it.capabilities.isEmpty() && it.lastSeenAtMs != null })
            assertTrue(runCatching { client.join(invite) }.exceptionOrNull() is IOException)
            assertEquals(1, phoneDevices.size)
        }
    }

    @Test
    fun hostDoesNotReportSuccessWhenScannerCannotSave() = runBlocking {
        withTimeout(15_000) {
            val host = DevicePairingLan(primary, local, 8) { true }
            val client = DevicePairingLan(phone, local, 8) { false }
            val ready = CompletableDeferred<Invite>()
            val result = async { runCatching { host.host { ready.complete(it) } } }
            val invite = ready.await()
            assertTrue(runCatching { client.join(invite) }.exceptionOrNull() is DevicePairingLan.SaveFailed)
            assertTrue(result.await().exceptionOrNull() is DevicePairingLan.PeerNotConfirmed)
        }
    }

    @Test
    fun expiredSelfAndCancelledInvitesDoNotRegister() = runBlocking {
        withTimeout(15_000) {
            val host = DevicePairingLan(primary, local, 8) { error("unexpected registration") }
            val client = DevicePairingLan(phone, local, 8) { error("unexpected registration") }
            val ready = CompletableDeferred<Invite>()
            val result = async { host.host { ready.complete(it) } }
            val invite = ready.await()
            assertTrue(runCatching { host.join(invite) }.exceptionOrNull() is IOException)
            assertTrue(runCatching { client.join(invite.copy(expiresAtMs = 1)) }.exceptionOrNull() is DevicePairingLan.Expired)
            result.cancelAndJoin()
            assertTrue(runCatching { client.join(invite) }.exceptionOrNull() is IOException)
        }
    }

    @Test
    fun offlineConfirmationConsumesMatchingInviteWithoutGrantingPermissions() {
        val registry = DeviceRegistryRepository
        registry.init(RuntimeEnvironment.getApplication())
        val raw = DevicePairingCodec.encodeInvite(checkNotNull(registry.createInvite(1000)))
        val invite = DevicePairingCodec.decode(raw) as Invite
        assertNull(invite.endpoint)
        val response = DevicePairingCodec.encodeAccept(
            phone.selfId, phone.selfName, invite.token, invite.deviceId, DeviceRole.LINK, setOf(DeviceCapability.FILES.wire),
        )
        val confirmation = DevicePairingCodec.decode(response) as DevicePairingCodec.Accept
        assertNull(registry.completePairing(confirmation, invite.expiresAtMs))
        assertEquals(phone.selfId, registry.completePairing(confirmation, 1001)?.id)
        assertNull(registry.completePairing(confirmation, 1002))
        val device = checkNotNull(registry.state.value).pairedDevices.single { it.id == phone.selfId }
        assertFalse(device.allows(DeviceCapability.FILES))
    }
}
