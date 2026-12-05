package ai.xiaole.app.agent.rootworker

import android.os.Bundle
import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RootWorkerTransportTest {
    @Test
    fun bundleRequestMustMatchBinderCallingUidAndUser() {
        val request = request(ownerUid = 10_123, androidUserId = 0)
        val encoded = RootWorkerTransport.encodeRequest(request)

        assertEquals(RootWorkerValidation.Valid, RootWorkerTransport.decodeRequest(encoded, 10_123, 0).validation)
        assertEquals(
            RootWorkerValidation.Invalid("ROOT_WORKER_CALLER_UID_MISMATCH"),
            RootWorkerTransport.decodeRequest(encoded, 20_123, 0).validation,
        )
        assertEquals(
            RootWorkerValidation.Invalid("ROOT_WORKER_CALLER_USER_MISMATCH"),
            RootWorkerTransport.decodeRequest(encoded, 10_123, 10).validation,
        )
    }

    @Test
    fun malformedBundleReturnsBoundedReasonWithoutRequestContents() {
        val malformed = Bundle().apply { putString("payload", "sensitive command") }
        val decoded = RootWorkerTransport.decodeRequest(malformed, 10_123, 0)

        assertEquals(RootWorkerValidation.Invalid("WORKER_REQUEST_MALFORMED"), decoded.validation)
    }

    private fun request(ownerUid: Int, androidUserId: Int) = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "4.0.0",
        ownerUid = ownerUid,
        androidUserId = androidUserId,
        sourceType = "runtime",
        sourceTaskId = "task-1",
        operation = RootWorkerOperation.FIXED_COMMAND,
        deadlineElapsedRealtimeMs = 5_000L,
        payload = "id -u".toByteArray(),
    )
}
