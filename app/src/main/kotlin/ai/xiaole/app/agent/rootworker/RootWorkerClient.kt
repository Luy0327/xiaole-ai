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

    /** 会话退出码（waitFor 语义用）：会话仍运行或不可知时返回 null。 */
    fun sessionExitCode(taskId: String): Int? = runCatching {
        val bundle = binder.sessionOutput(taskId, 0) ?: return@runCatching null
        if (!bundle.getBoolean("known", false)) return@runCatching null
        val code = bundle.getInt("exit_code", -1)
        if (code < 0) null else code
    }.getOrNull()

    fun health(): Bundle? = runCatching { binder.health() }.getOrNull()

    fun fetchAuditRing(maxEvents: Int): Bundle? = runCatching { binder.fetchAuditRing(maxEvents) }.getOrNull()

    /** 打开会话（修正案 §2"会话归属"：会话任务保持 RUNNING 至会话结束；不支持重启后重挂）。 */
    fun openSession(request: RootWorkerRequest): RootWorkerSessionHandle? {
        if (!alive) return null
        val response = runCatching { binder.startSession(RootWorkerTransport.encodeRequest(request)) }
            .getOrNull() ?: return null
        val result = RootWorkerTransport.decodeResult(response) ?: return null
        if (result.workerInstanceId.isNotEmpty()) {
            ledger.recordAck(request.sourceType, request.sourceTaskId, result.workerInstanceId)
            ledger.recordObservation(request.sourceType, request.sourceTaskId, RootWorkerTaskState.RUNNING)
        }
        return RootWorkerSessionHandle(this, "${request.sourceType}:${request.sourceTaskId}")
    }

    internal fun sessionInput(taskId: String, bytes: ByteArray): Boolean = runCatching {
        binder.sessionInput(taskId, bytes)?.getBoolean("accepted") == true
    }.getOrDefault(false)

    fun cancelSession(sourceType: String, sourceTaskId: String): Boolean = runCatching {
        binder.cancelSession("$sourceType:$sourceTaskId")?.getBoolean("cancelled") == true
    }.getOrDefault(false)

    internal fun sessionOutput(taskId: String, maxBytes: Int): Bundle? =
        runCatching { binder.sessionOutput(taskId, maxBytes) }.getOrNull()

    fun close() {
        deathLink?.let { link -> runCatching { binder.asBinder().unlinkToDeath(link, 0) } }
        deathLink = null
        alive = false
    }
}

/**
 * 会话句柄：复刻既有 `ShellProcessSupervisor` 进程对象的调用形状
 * （`inputStream`/`outputStream`/`waitFor`/`close`），调用方解析代码零改动。
 * 输出为 pull 模型（经 `sessionOutput` 有界读取），输入经 `sessionInput` 通道调用。
 */
internal class RootWorkerSessionHandle(
    private val client: RootWorkerClient,
    val taskId: String,
) {
    val outputStream: java.io.OutputStream = object : java.io.OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            val copy = b.copyOfRange(off, off + len)
            if (!client.sessionInput(taskId, copy)) {
                throw java.io.IOException("session input rejected")
            }
        }

        override fun flush() = Unit
    }

    val inputStream: java.io.InputStream = object : java.io.InputStream() {
        override fun read(): Int {
            val single = read(ByteArray(1), 0, 1)
            return if (single < 0) -1 else 0
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            while (true) {
                val bundle = client.sessionOutput(taskId, len.coerceIn(1, 64 * 1024)) ?: return -1
                val bytes = bundle.getByteArray("output") ?: ByteArray(0)
                if (bytes.isNotEmpty()) {
                    System.arraycopy(bytes, 0, b, off, minOf(len, bytes.size))
                    return minOf(len, bytes.size)
                }
                if (bundle.getBoolean("eof", false)) return -1
                if (!bundle.getBoolean("known", false)) return -1
            }
        }
    }

    /** 当前退出码（未退出为 null）。 */
    fun exitCode(): Int? = client.sessionExitCode(taskId)

    /** worker 侧进程 id（诊断用；不可得为 -1）。 */
    fun pid(): Long = -1L

    /** 退出码可得时返回；否则超时返回 null（保持旧 waitFor 语义）。 */
    fun waitFor(timeoutMs: Long): Int? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val exit = client.sessionExitCode(taskId)
            if (exit != null) return exit
            runCatching { Thread.sleep(50) }
        }
        return client.sessionExitCode(taskId)
    }

    fun close() {
        runCatching { client.cancelSession(taskId.substringBefore(":"), taskId.substringAfter(":")) }
    }
}
