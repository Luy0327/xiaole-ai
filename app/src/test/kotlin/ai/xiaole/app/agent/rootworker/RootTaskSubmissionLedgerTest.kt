package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootTaskSubmissionLedgerTest {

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

    private fun entry(
        opClass: RootWorkerOpClass = RootWorkerOpClass.WRITE,
        lastObservedState: RootWorkerTaskState? = null,
        ackRecorded: Boolean = true,
        expectedWorkerInstanceId: String = "w1",
    ) = RootTaskSubmissionLedger.Entry(
        sourceType = "fixed_command",
        sourceTaskId = "task-1",
        submittedAtMs = 1_000L,
        expectedWorkerInstanceId = expectedWorkerInstanceId,
        opClass = opClass,
        lastObservedState = lastObservedState,
        ackRecorded = ackRecorded,
    )

    private fun ledgerWith(
        storage: RecordingStorage,
        entry: RootTaskSubmissionLedger.Entry,
        nowMs: Long = 10_000L,
    ): RootTaskSubmissionLedger {
        val ledger = RootTaskSubmissionLedger(storage) { nowMs }
        ledger.recordSubmission(entry)
        return ledger
    }

    @Test fun rule1FoundProjectsCurrentState() {
        val storage = RecordingStorage()
        val ledger = ledgerWith(storage, entry())
        val result = ledger.reconcile(
            "fixed_command", "task-1",
            RootWorkerQueryResult.Found(
                RootWorkerResult(
                    10123, 0, "fixed_command", "task-1", "w1", "wt1", 1,
                    RootWorkerTaskState.RUNNING,
                ),
            ),
            currentWorkerInstanceId = "w1",
        )
        assertEquals(RootWorkerTaskState.RUNNING, (result as RootTaskSubmissionLedger.Reconciliation.Projected).state)
    }

    @Test fun rule2TombstoneClassifiesByOpClass() {
        val storage = RecordingStorage()
        val writeLedger = ledgerWith(storage, entry(opClass = RootWorkerOpClass.WRITE))
        val writeResult = writeLedger.reconcile(
            "fixed_command", "task-1",
            RootWorkerQueryResult.Tombstone(RootWorkerReasonCodes.TASK_EVICTED),
            currentWorkerInstanceId = "w1",
        )
        assertEquals(
            RootWorkerTaskState.OUTCOME_UNKNOWN,
            (writeResult as RootTaskSubmissionLedger.Reconciliation.Terminal).state,
        )
        assertFalse(writeResult.retryable)

        val readStorage = RecordingStorage()
        val readLedger = ledgerWith(readStorage, entry(opClass = RootWorkerOpClass.IDEMPOTENT_READ))
        val readResult = readLedger.reconcile(
            "fixed_command", "task-1",
            RootWorkerQueryResult.Tombstone(RootWorkerReasonCodes.TASK_RESULT_EXPIRED),
            currentWorkerInstanceId = "w1",
        )
        assertEquals(
            RootWorkerTaskState.INTERRUPTED,
            (readResult as RootTaskSubmissionLedger.Reconciliation.Terminal).state,
        )
        assertTrue(readResult.retryable)
    }

    @Test fun rule3ExplicitNotFoundWithAckAndSameInstanceIsSubmissionFailed() {
        val storage = RecordingStorage()
        val ledger = ledgerWith(storage, entry(expectedWorkerInstanceId = "w1"))
        val result = ledger.reconcile(
            "fixed_command", "task-1",
            RootWorkerQueryResult.NotFound,
            currentWorkerInstanceId = "w1",
        )
        assertEquals(RootTaskSubmissionLedger.Reconciliation.SubmissionFailed, result)
    }

    @Test fun rule4And5ConservativeClassification() {
        // ack 已记 + 实例变 + 写 ⇒ OUTCOME_UNKNOWN
        val writeStorage = RecordingStorage()
        val writeLedger = ledgerWith(
            writeStorage,
            entry(opClass = RootWorkerOpClass.WRITE, lastObservedState = RootWorkerTaskState.RUNNING),
        )
        val writeResult = writeLedger.reconcile(
            "fixed_command", "task-1",
            RootWorkerQueryResult.NotFound,
            currentWorkerInstanceId = "w2",
        )
        assertEquals(
            RootWorkerTaskState.OUTCOME_UNKNOWN,
            (writeResult as RootTaskSubmissionLedger.Reconciliation.Terminal).state,
        )
        // 幂等读 + 曾见 RUNNING + 实例变 ⇒ INTERRUPTED（可重发）
        val readStorage = RecordingStorage()
        val readLedger = ledgerWith(
            readStorage,
            entry(opClass = RootWorkerOpClass.IDEMPOTENT_READ, lastObservedState = RootWorkerTaskState.RUNNING),
        )
        val readResult = readLedger.reconcile(
            "fixed_command", "task-1",
            RootWorkerQueryResult.NotFound,
            currentWorkerInstanceId = "w2",
        )
        assertTrue((readResult as RootTaskSubmissionLedger.Reconciliation.Terminal).retryable)
        // ack 丢失（含无期望实例）⇒ 保守规则
        val unackedStorage = RecordingStorage()
        val unacked = ledgerWith(
            unackedStorage,
            entry(opClass = RootWorkerOpClass.WRITE, ackRecorded = false, expectedWorkerInstanceId = ""),
        )
        val unackedResult = unacked.reconcile(
            "fixed_command", "task-1",
            RootWorkerQueryResult.NotFound,
            currentWorkerInstanceId = "w1",
        )
        assertEquals(
            RootWorkerTaskState.OUTCOME_UNKNOWN,
            (unackedResult as RootTaskSubmissionLedger.Reconciliation.Terminal).state,
        )
        // 会话按写规则
        val sessionStorage = RecordingStorage()
        val session = ledgerWith(sessionStorage, entry(opClass = RootWorkerOpClass.SESSION))
        val sessionResult = session.reconcile(
            "fixed_command", "task-1",
            RootWorkerQueryResult.NotFound,
            currentWorkerInstanceId = "w2",
        )
        assertEquals(
            RootWorkerTaskState.OUTCOME_UNKNOWN,
            (sessionResult as RootTaskSubmissionLedger.Reconciliation.Terminal).state,
        )
    }

    @Test fun unreachableStaysReconnectingUntilForced() {
        val storage = RecordingStorage()
        val ledger = ledgerWith(storage, entry())
        assertEquals(
            RootTaskSubmissionLedger.Reconciliation.Reconnecting,
            ledger.reconcile(
                "fixed_command", "task-1",
                RootWorkerQueryResult.Unreachable(RootWorkerReasonCodes.WORKER_UNAVAILABLE),
                currentWorkerInstanceId = "w2",
            ),
        )
        val forced = ledger.forceTerminal("fixed_command", "task-1")
        assertEquals(
            RootWorkerTaskState.OUTCOME_UNKNOWN,
            (forced as RootTaskSubmissionLedger.Reconciliation.Terminal).state,
        )
    }

    @Test fun ackIsPersistedBeforeObservation() {
        val storage = RecordingStorage()
        val ledger = ledgerWith(storage, entry(ackRecorded = false, expectedWorkerInstanceId = ""))
        ledger.recordAck("fixed_command", "task-1", "w1")
        ledger.recordObservation("fixed_command", "task-1", RootWorkerTaskState.RUNNING)
        // 写序：先 ack 落盘、后观测态落盘
        assertTrue(storage.writes[1].ackRecorded)
        assertEquals(null, storage.writes[1].lastObservedState)
        assertTrue(storage.writes[2].ackRecorded)
        assertEquals(RootWorkerTaskState.RUNNING, storage.writes[2].lastObservedState)
    }

    @Test fun pruningHonorsRetentionAndCapWithoutLosingUnclassified() {
        val storage = RecordingStorage()
        val ledger = RootTaskSubmissionLedger(storage) { 20_000L }
        ledger.recordSubmission(entry(submittedAtMsField = 1_000L).copy(sourceTaskId = "old"))
        ledger.recordSubmission(entry(submittedAtMsField = 19_000L).copy(sourceTaskId = "new"))
        val pruned = ledger.prune(retentionMs = 5_000L, maxEntries = 100)
        assertEquals(1, pruned) // 超期的被剪
        assertTrue(storage.readAll().any { it.sourceTaskId == "new" })
    }

    private fun entry(submittedAtMsField: Long) = RootTaskSubmissionLedger.Entry(
        sourceType = "fixed_command",
        sourceTaskId = "task-1",
        submittedAtMs = submittedAtMsField,
        expectedWorkerInstanceId = "w1",
        opClass = RootWorkerOpClass.WRITE,
        lastObservedState = null,
        ackRecorded = true,
    )
}
