package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootExecutionGatewayTest {

    private fun request() = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "1.0.0",
        ownerUid = 10123,
        androidUserId = 0,
        sourceType = "fixed_command",
        sourceTaskId = "task-1",
        operation = RootWorkerOperation.FIXED_COMMAND,
        callTimeoutMs = 10_000L,
        taskDeadlineElapsedRealtimeMs = null,
        payload = byteArrayOf(1),
    )

    private fun gateway(
        rootGranted: Boolean = true,
        workerState: RootWorkerConnectionState = RootWorkerConnectionState.READY,
        client: RootWorkerClient? = null,
    ) = RootExecutionGateway(
        capability = { RootExecutionGateway.Capability(rootGranted = rootGranted, workerState = workerState) },
        client = { client },
    )

    @Test fun failClosedMatrixMapsStateToStableCodes() {
        val cases = mapOf(
            RootWorkerConnectionState.INCOMPATIBLE to RootWorkerReasonCodes.WORKER_PROTOCOL_MISMATCH,
            RootWorkerConnectionState.SELF_SUPERSEDED to RootWorkerReasonCodes.WORKER_SELF_SUPERSEDED,
            RootWorkerConnectionState.UNAVAILABLE to RootWorkerReasonCodes.WORKER_UNAVAILABLE,
            RootWorkerConnectionState.CRASHED to RootWorkerReasonCodes.WORKER_UNAVAILABLE,
            RootWorkerConnectionState.STOPPED to RootWorkerReasonCodes.WORKER_UNAVAILABLE,
            RootWorkerConnectionState.STARTING to RootWorkerReasonCodes.WORKER_UNAVAILABLE,
        )
        cases.forEach { (state, expected) ->
            val result = gateway(workerState = state).executeRoot(request())
            assertTrue("expected fail-closed for $state", result is RootExecutionGateway.GatewayResult.FailClosed)
            assertEquals(expected, (result as RootExecutionGateway.GatewayResult.FailClosed).reasonCode)
        }
    }

    @Test fun failClosedCarriesRepairHintAndNeverDowngradesToAppUid() {
        val result = gateway(
            workerState = RootWorkerConnectionState.UNAVAILABLE,
        ).executeRoot(request())
        val failClosed = result as RootExecutionGateway.GatewayResult.FailClosed
        assertTrue(failClosed.repairHint.isNotBlank())
        // 不静默降级：结果里没有任何 App UID 执行痕迹
        assertTrue(result !is RootExecutionGateway.GatewayResult.AppUidExecuted)
    }

    @Test fun unauthorizedRootRefusesUnlessExplicitlyAllowed() {
        // 默认拒绝（无 App UID 回退）
        val refused = gateway(rootGranted = false).executeRoot(request())
        assertTrue(refused is RootExecutionGateway.GatewayResult.FailClosed)
        // 显式允许的非 Root 操作走 App UID
        val allowedGateway = RootExecutionGateway(
            capability = { RootExecutionGateway.Capability(rootGranted = false, workerState = RootWorkerConnectionState.READY) },
            client = { null },
            appUidExecutor = { RootExecutionGateway.AppUidOutcome.Done(0) },
        )
        val done = allowedGateway.executeRoot(request())
        assertTrue(done is RootExecutionGateway.GatewayResult.AppUidExecuted)
    }

    @Test fun queryStaysAvailableAndReconnectsWhenWorkerMissing() {
        val result = gateway(client = null).query("fixed_command", "task-1", currentWorkerInstanceId = "w1")
        assertEquals(RootTaskSubmissionLedger.Reconciliation.Reconnecting, result)
    }
}
