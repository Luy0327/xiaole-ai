package ai.xiaole.app.agent.rootworker

import android.app.Application
import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RootWorkerTransportTest {

    private fun request(
        operation: RootWorkerOperation = RootWorkerOperation.FIXED_COMMAND,
        taskDeadline: Long? = 5_000L,
    ) = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "1.0.0",
        ownerUid = 10123,
        androidUserId = 0,
        sourceType = "fixed_command",
        sourceTaskId = "task-1",
        operation = operation,
        callTimeoutMs = 8_000L,
        taskDeadlineElapsedRealtimeMs = taskDeadline,
        payload = byteArrayOf(1, 2, 3),
    )

    @Test fun bundleRequestMustMatchBinderCallingUidAndUser() {
        val bundle = RootWorkerTransport.encodeRequest(request())
        val rejected = RootWorkerTransport.decodeRequest(
            bundle = bundle,
            binderCallingUid = 10124,
            binderCallingUserId = 0,
            nowElapsedRealtimeMs = 0L,
        )
        assertEquals(
            RootWorkerReasonCodes.CALLER_UID_MISMATCH,
            (rejected.validation as RootWorkerValidation.Invalid).reasonCode,
        )
        val userRejected = RootWorkerTransport.decodeRequest(
            bundle = bundle,
            binderCallingUid = 10123,
            binderCallingUserId = 10,
            nowElapsedRealtimeMs = 0L,
        )
        assertEquals(
            RootWorkerReasonCodes.CALLER_USER_MISMATCH,
            (userRejected.validation as RootWorkerValidation.Invalid).reasonCode,
        )
    }

    @Test fun roundTripPreservesTimingFieldsAndPayload() {
        val decoded = RootWorkerTransport.decodeRequest(
            bundle = RootWorkerTransport.encodeRequest(request()),
            binderCallingUid = 10123,
            binderCallingUserId = 0,
            nowElapsedRealtimeMs = 0L,
        )
        assertTrue(decoded.validation is RootWorkerValidation.Valid)
        val decodedRequest = decoded.request!!
        assertEquals(8_000L, decodedRequest.callTimeoutMs)
        assertEquals(5_000L, decodedRequest.taskDeadlineElapsedRealtimeMs)
        assertEquals(3, decodedRequest.payloadSize)
    }

    @Test fun unknownOperationGetsDedicatedCodeNotMalformed() {
        val bundle = RootWorkerTransport.encodeRequest(request()).apply {
            putString("operation", "FUTURE_OP")
        }
        val decoded = RootWorkerTransport.decodeRequest(
            bundle = bundle,
            binderCallingUid = 10123,
            binderCallingUserId = 0,
            nowElapsedRealtimeMs = 0L,
        )
        assertEquals(
            RootWorkerReasonCodes.OPERATION_UNSUPPORTED,
            (decoded.validation as RootWorkerValidation.Invalid).reasonCode,
        )
    }

    @Test fun missingFieldsAreMalformed() {
        val decoded = RootWorkerTransport.decodeRequest(
            bundle = Bundle(),
            binderCallingUid = 10123,
            binderCallingUserId = 0,
            nowElapsedRealtimeMs = 0L,
        )
        assertEquals(
            RootWorkerReasonCodes.REQUEST_MALFORMED,
            (decoded.validation as RootWorkerValidation.Invalid).reasonCode,
        )
    }

    @Test fun channelCallDeadlineIsExemptAcrossTransport() {
        val decoded = RootWorkerTransport.decodeRequest(
            bundle = RootWorkerTransport.encodeRequest(
                request(operation = RootWorkerOperation.TASK_QUERY, taskDeadline = 1L),
            ),
            binderCallingUid = 10123,
            binderCallingUserId = 0,
            nowElapsedRealtimeMs = 100L,
        )
        assertTrue(decoded.validation is RootWorkerValidation.Valid)
    }
}
