package ai.xiaole.app.agent.rootworker

import ai.xiaole.app.agent.device.BoundedRootCommandExecutor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WP4 条目 49：调用面形状契约测试（RootWorkerRuntime 扩展 + 兼容垫片）。
 *
 * 锁定：fail-closed 一律映射 `Result.failed(reasonCode)`（精确码不丢）、
 * 未初始化 runtime 不抛异常（返回 WORKER_UNAVAILABLE）、垫片自身不启 su。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class RootWorkerRuntimeSurfaceTest {

    private fun request(sourceType: String = "fixed_command") = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "1.0.0",
        ownerUid = 10123,
        androidUserId = 0,
        sourceType = sourceType,
        sourceTaskId = "t-1",
        operation = RootWorkerOperation.FIXED_COMMAND,
        callTimeoutMs = 10_000L,
        taskDeadlineElapsedRealtimeMs = null,
        payload = byteArrayOf(1),
    )

    private fun gateway(state: RootWorkerConnectionState) = RootExecutionGateway(
        capability = {
            RootExecutionGateway.Capability(rootGranted = true, workerState = state)
        },
        client = { null },
    )

    @Test fun executeFixedCommandMapsFailClosedToFailedResultWithPreciseCode() {
        val result = gateway(RootWorkerConnectionState.INCOMPATIBLE)
            .executeFixedCommand("id -u")
        assertFalse(result.ok)
        assertEquals(RootWorkerReasonCodes.WORKER_PROTOCOL_MISMATCH, result.errorCode)
    }

    @Test fun executeSubprocessMapsUnavailableToFailedResult() {
        val result = gateway(RootWorkerConnectionState.UNAVAILABLE)
            .executeSubprocess("phone_tool", ByteArray(0))
        assertFalse(result.ok)
        assertEquals(RootWorkerReasonCodes.WORKER_UNAVAILABLE, result.errorCode)
    }

    @Test fun adapterWithoutRuntimeFailsClosedInsteadOfThrowing() {
        // RootWorkerRuntime 未安装（如测试环境）：不抛、返回 WORKER_UNAVAILABLE
        val adapter = RootCommandGatewayAdapter()
        val result = adapter.execute("id -u")
        assertFalse(result.ok)
        assertEquals(RootWorkerReasonCodes.WORKER_UNAVAILABLE, result.errorCode)
        adapter.close() // 无资源，幂等
    }

    @Test fun openSubprocessSessionWithoutRuntimeReturnsNull() {
        assertNull(RootWorkerRuntime.get()?.openSubprocessSession("virtual_display"))
    }

    @Test fun requestShapeCarriesThreeLayerTimeouts() {
        val req = request("terminal_session")
        // 调用超时有值；任务 deadline 可空（会话型豁免任务 deadline，只受会话寿命约束）
        assertTrue(req.callTimeoutMs > 0)
        assertNull(req.taskDeadlineElapsedRealtimeMs)
        assertEquals(RootWorkerContract.MAGIC, req.magic)
    }
}
