package ai.xiaole.app.agent.device

import ai.xiaole.app.agent.rootworker.RootExecutionGateway
import ai.xiaole.app.agent.rootworker.RootWorkerConnectionState
import ai.xiaole.app.agent.rootworker.RootWorkerContract
import ai.xiaole.app.agent.rootworker.RootWorkerOperation
import ai.xiaole.app.agent.rootworker.RootWorkerReasonCodes
import ai.xiaole.app.agent.rootworker.RootWorkerRequest
import ai.xiaole.app.agent.rootworker.RootWorkerTaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WP4 条目 49：调用方可见契约三态（Root 成功 / worker 不可用 fail-closed / 撤权）。
 * 迁移不改变调用方可见契约——以本测试钉住。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class RootExecutionGatewayCallerTest {

    private fun request() = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "1.0.0",
        ownerUid = 10123,
        androidUserId = 0,
        sourceType = "fixed_command",
        sourceTaskId = "t-1",
        operation = RootWorkerOperation.FIXED_COMMAND,
        callTimeoutMs = 10_000L,
        taskDeadlineElapsedRealtimeMs = null,
        payload = byteArrayOf(1),
    )

    @Test fun rootSuccessPathReturnsExecuted() {
        val worker = FakeWorker()
        val client = ai.xiaole.app.agent.rootworker.RootWorkerClient(
            worker,
            ai.xiaole.app.agent.rootworker.RootTaskSubmissionLedger(
                InMemoryLedgerStorage(),
            ) { 1L },
        )
        val gateway = RootExecutionGateway(
            capability = {
                RootExecutionGateway.Capability(
                    rootGranted = true,
                    workerState = RootWorkerConnectionState.READY,
                )
            },
            client = { client },
        )
        val result = gateway.executeRoot(request())
        assertTrue(result is RootExecutionGateway.GatewayResult.RootExecuted)
    }

    @Test fun workerUnavailableFailsClosedWithStableCode() {
        val gateway = RootExecutionGateway(
            capability = {
                RootExecutionGateway.Capability(
                    rootGranted = true,
                    workerState = RootWorkerConnectionState.UNAVAILABLE,
                )
            },
            client = { null },
        )
        val result = gateway.executeRoot(request())
        assertTrue(result is RootExecutionGateway.GatewayResult.FailClosed)
        assertEquals(
            RootWorkerReasonCodes.WORKER_UNAVAILABLE,
            (result as RootExecutionGateway.GatewayResult.FailClosed).reasonCode,
        )
    }

    @Test fun revokedRootRefusesWithoutAppUidFallback() {
        val gateway = RootExecutionGateway(
            capability = {
                RootExecutionGateway.Capability(
                    rootGranted = false,
                    workerState = RootWorkerConnectionState.READY,
                )
            },
            client = { null },
        )
        val result = gateway.executeRoot(request())
        // 撤权：默认拒绝且无 App UID 回退（不静默降级）
        assertTrue(result is RootExecutionGateway.GatewayResult.FailClosed)
    }
}

/** 最小 fake worker（返回 ACCEPTED）与内存台账存储。 */
private class FakeWorker : ai.xiaole.app.agent.rootworker.IRootWorker {
    override fun submit(bundle: android.os.Bundle?): android.os.Bundle? =
        ai.xiaole.app.agent.rootworker.RootWorkerTransport.encodeResult(
            ai.xiaole.app.agent.rootworker.RootWorkerResult(
                ownerUid = 10123,
                androidUserId = 0,
                sourceType = "fixed_command",
                sourceTaskId = "t-1",
                workerInstanceId = "w1",
                workerTaskId = "wt-1",
                generation = 1L,
                state = RootWorkerTaskState.ACCEPTED,
                reasonCode = RootWorkerReasonCodes.TASK_ACCEPTED,
            ),
        )

    override fun query(sourceType: String?, sourceTaskId: String?): android.os.Bundle? = null
    override fun cancelTask(sourceType: String?, sourceTaskId: String?): android.os.Bundle? = null
    override fun health(): android.os.Bundle? = null
    override fun fetchAuditRing(maxEvents: Int): android.os.Bundle? = null
    override fun startSession(bundle: android.os.Bundle?): android.os.Bundle? = null
    override fun sessionInput(sessionTaskId: String?, data: ByteArray?): android.os.Bundle? = null
    override fun sessionOutput(sessionTaskId: String?, maxBytes: Int): android.os.Bundle? = null
    override fun sessionResize(sessionTaskId: String?, cols: Int, rows: Int): android.os.Bundle? = null
    override fun cancelSession(sessionTaskId: String?): android.os.Bundle? = null
    override fun asBinder(): android.os.IBinder = android.os.Binder()
}

private class InMemoryLedgerStorage : ai.xiaole.app.agent.rootworker.RootTaskLedgerStorage {
    private val entries = linkedMapOf<String, ai.xiaole.app.agent.rootworker.RootTaskSubmissionLedger.Entry>()

    override fun append(entry: ai.xiaole.app.agent.rootworker.RootTaskSubmissionLedger.Entry) {
        entries["${entry.sourceType}:${entry.sourceTaskId}"] = entry
    }

    override fun readAll(): List<ai.xiaole.app.agent.rootworker.RootTaskSubmissionLedger.Entry> = entries.values.toList()

    override fun remove(keys: List<Pair<String, String>>) {
        keys.forEach { (sourceType, sourceTaskId) -> entries.remove("$sourceType:$sourceTaskId") }
    }
}
