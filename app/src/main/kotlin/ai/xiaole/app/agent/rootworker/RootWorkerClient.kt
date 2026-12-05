package ai.xiaole.app.agent.rootworker

import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException

/**
 * App 侧 worker 客户端（修正案 §2"观察协议"）。
 *
 * - execute/query/cancelTask/close；query 结果经 [RootTaskSubmissionLedger] 决策表分类；
 * - `DeathRecipient`：binder 死亡后只重连查询，**绝不重放写操作**；
 * - 台账写序：提交后先记 ACK（`recordAck`），观测到迁移再记 `lastObservedState`。
 */
internal class RootWorkerClient(
    private val binder: IRootWorker,
    private val ledger: RootTaskSubmissionLedger,
    private val deathRecipient: Runnable? = null,
) {
    @Volatile
    private var alive = true
    private var deathLink: IBinder.DeathRecipient? = null

    init {
        val recipient = IBinder.DeathRecipient {
            alive = false
            deathRecipient?.run()
        }
        deathLink = recipient
        runCatching { binder.asBinder().linkToDeath(recipient, 0) }
    }

    fun isAlive(): Boolean = alive

    sealed interface SubmitOutcome {
        data class Accepted(val result: RootWorkerResult) : SubmitOutcome
        data class Rejected(val reasonCode: String) : SubmitOutcome
    }

    /** 提交执行类任务；写序：submission → ack → （执行中观测）→ 终态。 */
    fun execute(request: RootWorkerRequest): SubmitOutcome {
        if (!alive) return SubmitOutcome.Rejected(RootWorkerReasonCodes.WORKER_UNAVAILABLE)
        ledger.recordSubmission(
            RootTaskSubmissionLedger.Entry(
                sourceType = request.sourceType,
                sourceTaskId = request.sourceTaskId,
                submittedAtMs = System.currentTimeMillis(),
                expectedWorkerInstanceId = "",
                opClass = request.operation.opClass,
                lastObservedState = null,
                ackRecorded = false,
            ),
        )
        val response = runCatching { binder.submit(RootWorkerTransport.encodeRequest(request)) }
            .getOrElse { return SubmitOutcome.Rejected(RootWorkerReasonCodes.WORKER_UNAVAILABLE) }
        val result = RootWorkerTransport.decodeResult(response)
            ?: return SubmitOutcome.Rejected(RootWorkerReasonCodes.REQUEST_MALFORMED)
        if (result.workerInstanceId.isNotEmpty()) {
            ledger.recordAck(request.sourceType, request.sourceTaskId, result.workerInstanceId)
        }
        ledger.recordObservation(request.sourceType, request.sourceTaskId, result.state)
        return SubmitOutcome.Accepted(result)
    }

    /** 重连对账：查询 + 决策表分类（INTERRUPTED/OUTCOME_UNKNOWN 由此派生）。 */
    fun query(
        sourceType: String,
        sourceTaskId: String,
        currentWorkerInstanceId: String?,
    ): RootTaskSubmissionLedger.Reconciliation {
        if (!alive) {
            return ledger.reconcile(
                sourceType,
                sourceTaskId,
                RootWorkerQueryResult.Unreachable(RootWorkerReasonCodes.WORKER_UNAVAILABLE),
                currentWorkerInstanceId,
            )
        }
        val queryResult = runCatching {
            RootWorkerTransport.decodeQueryResult(binder.query(sourceType, sourceTaskId))
        }.getOrElse {
            RootWorkerQueryResult.Unreachable(RootWorkerReasonCodes.WORKER_UNAVAILABLE)
        }
        return ledger.reconcile(sourceType, sourceTaskId, queryResult, currentWorkerInstanceId)
    }

    fun cancelTask(sourceType: String, sourceTaskId: String): RootWorkerResult? = runCatching {
        RootWorkerTransport.decodeResult(binder.cancelTask(sourceType, sourceTaskId))
    }.getOrNull()

    fun health(): Bundle? = runCatching { binder.health() }.getOrNull()

    fun fetchAuditRing(maxEvents: Int): Bundle? = runCatching { binder.fetchAuditRing(maxEvents) }.getOrNull()

    fun close() {
        deathLink?.let { link -> runCatching { binder.asBinder().unlinkToDeath(link, 0) } }
        deathLink = null
        alive = false
    }
}
