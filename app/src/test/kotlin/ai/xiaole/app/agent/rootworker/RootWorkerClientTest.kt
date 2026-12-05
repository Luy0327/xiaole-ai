package ai.xiaole.app.agent.rootworker

import android.app.Application
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RootWorkerClientTest {

    /** 内存 fake worker：记录调用、可编程返回值。 */
    private class FakeWorker : IRootWorker {
        val submissions = mutableListOf<Bundle?>()
        var queryResult: RootWorkerQueryResult = RootWorkerQueryResult.NotFound
        var unreachable = false

        override fun submit(bundle: Bundle?): Bundle? {
            submissions += bundle
            return RootWorkerTransport.encodeResult(
                RootWorkerResult(
                    ownerUid = 10123,
                    androidUserId = 0,
                    sourceType = "fixed_command",
                    sourceTaskId = "task-1",
                    workerInstanceId = "w1",
                    workerTaskId = "wt-1",
                    generation = 1L,
                    state = RootWorkerTaskState.ACCEPTED,
                    reasonCode = RootWorkerReasonCodes.TASK_ACCEPTED,
                ),
            )
        }

        override fun query(sourceType: String?, sourceTaskId: String?): Bundle? =
            if (unreachable) null else RootWorkerTransport.encodeQueryResult(queryResult)

        override fun cancelTask(sourceType: String?, sourceTaskId: String?): Bundle? = null
        override fun health(): Bundle? = null
        override fun fetchAuditRing(maxEvents: Int): Bundle? = null
        override fun startSession(bundle: Bundle?): Bundle? = null
        override fun sessionInput(sessionTaskId: String?, data: ByteArray?): Bundle? = null
        override fun sessionResize(sessionTaskId: String?, cols: Int, rows: Int): Bundle? = null
        override fun sessionOutput(sessionTaskId: String?, maxBytes: Int): Bundle? = null
        override fun cancelSession(sessionTaskId: String?): Bundle? = null
        override fun asBinder(): IBinder = Binder()
    }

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

    private class RecordingStorage : RootTaskLedgerStorage {
        val writes = mutableListOf<RootTaskSubmissionLedger.Entry>()
        private val entries = linkedMapOf<String, RootTaskSubmissionLedger.Entry>()

        override fun append(entry: RootTaskSubmissionLedger.Entry) {
            writes += entry
            entries["${entry.sourceType}:${entry.sourceTaskId}"] = entry
        }

        override fun readAll(): List<RootTaskSubmissionLedger.Entry> = entries.values.toList()

        override fun remove(keys: List<Pair<String, String>>) {
            keys.forEach { (sourceType, sourceTaskId) -> entries.remove("$sourceType:$sourceTaskId") }
        }
    }

    @Test fun executeRecordsSubmissionThenAckThenObservation() {
        val storage = RecordingStorage()
        val ledger = RootTaskSubmissionLedger(storage) { 1L }
        val client = RootWorkerClient(FakeWorker(), ledger)
        val outcome = client.execute(request())
        assertTrue(outcome is RootWorkerClient.SubmitOutcome.Accepted)
        // 写序三步：submission(ack=false) → ack → observation
        assertEquals(3, storage.writes.size)
        assertEquals(false, storage.writes[0].ackRecorded)
        assertEquals(true, storage.writes[1].ackRecorded)
        assertEquals("w1", storage.writes[1].expectedWorkerInstanceId)
        assertEquals(RootWorkerTaskState.ACCEPTED, storage.writes[2].lastObservedState)
    }

    @Test fun queryClassificationRunsThroughDecisionTable() {
        val storage = RecordingStorage()
        val ledger = RootTaskSubmissionLedger(storage) { 1L }
        val worker = FakeWorker()
        worker.queryResult = RootWorkerQueryResult.Tombstone(RootWorkerReasonCodes.TASK_EVICTED)
        val client = RootWorkerClient(worker, ledger)
        client.execute(request())
        val reconciliation = client.query("fixed_command", "task-1", currentWorkerInstanceId = "w1")
        assertEquals(
            RootWorkerTaskState.OUTCOME_UNKNOWN,
            (reconciliation as RootTaskSubmissionLedger.Reconciliation.Terminal).state,
        )
    }

    @Test fun unreachableQueryMapsToReconnectingNotTerminal() {
        val storage = RecordingStorage()
        val ledger = RootTaskSubmissionLedger(storage) { 1L }
        val worker = FakeWorker()
        val client = RootWorkerClient(worker, ledger)
        client.execute(request())
        worker.unreachable = true
        val reconciliation = client.query("fixed_command", "task-1", currentWorkerInstanceId = "w1")
        assertEquals(RootTaskSubmissionLedger.Reconciliation.Reconnecting, reconciliation)
    }

    @Test fun closedClientNeverReplaysWrites() {
        val storage = RecordingStorage()
        val ledger = RootTaskSubmissionLedger(storage) { 1L }
        val worker = FakeWorker()
        val client = RootWorkerClient(worker, ledger)
        client.close()
        val outcome = client.execute(request())
        assertTrue(outcome is RootWorkerClient.SubmitOutcome.Rejected)
        assertEquals(0, worker.submissions.size) // 未产生任何提交
        assertEquals(0, storage.writes.size) // 台账零写入
    }
}
