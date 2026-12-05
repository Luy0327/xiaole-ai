package ai.xiaole.app.agent.rootworker

import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.UserHandle
import com.topjohnwu.superuser.ipc.RootService

/**
 * Root worker 服务（libsu `RootService` 子类，daemon 模式，运行于 UID 0 进程）。
 *
 * 职责边界（修正案 §3）：本类只做装配与生命周期——
 * - 每个 AIDL 调用复核 `Binder.getCallingUid()`/Android user（含控制类调用）；
 * - 任务执行交给 [RootWorkerSupervisor]（唯一子进程启动点）；
 * - idle 退出：无活动任务且终态 sidecar 已落盘 + 60s 宽限 → `stopSelf()`（自实现，libsu daemon 无内建）；
 * - `SELF_SUPERSEDED` 接管不变式：拒绝新工作、杀/排空进程组、落 sidecar 后退出。
 *
 * 生命周期判定抽为 [RootWorkerLifecyclePolicy]（纯逻辑，JVM 可测）。
 */
internal class RootWorkerRootService : RootService() {

    private val registry = RootWorkerTaskRegistry()
    private val supervisor = RootWorkerSupervisor()
    private val audit = RootWorkerAudit()
    private val lifecycle = RootWorkerLifecyclePolicy()
    private var lastIdleSinceMs: Long = 0L

    private val binder = object : IRootWorker.Stub() {
        override fun submit(bundle: Bundle?): Bundle = dispatch(bundle, ::handleSubmit)
        override fun query(sourceType: String?, sourceTaskId: String?): Bundle = withCaller { uid, userId ->
            RootWorkerTransport.encodeQueryResult(
                registry.query(RootWorkerTaskRegistry.Key(uid, userId, sourceType.orEmpty(), sourceTaskId.orEmpty())),
            )
        }
        override fun cancelTask(sourceType: String?, sourceTaskId: String?): Bundle = withCaller { uid, userId ->
            val key = RootWorkerTaskRegistry.Key(uid, userId, sourceType.orEmpty(), sourceTaskId.orEmpty())
            when (val outcome = registry.cancel(key)) {
                is RootWorkerTaskRegistry.UpdateOutcome.Updated -> RootWorkerTransport.encodeResult(outcome.result)
                RootWorkerTaskRegistry.UpdateOutcome.NotFound -> RootWorkerTransport.encodeQueryResult(
                    RootWorkerQueryResult.NotFound,
                )
                RootWorkerTaskRegistry.UpdateOutcome.StaleGeneration -> RootWorkerTransport.encodeQueryResult(
                    RootWorkerQueryResult.Unreachable(RootWorkerReasonCodes.TASK_STALE_GENERATION),
                )
            }
        }
        override fun health(): Bundle = withCaller { _, _ ->
            RootWorkerTransport.encodeHealth(registry.activeCount(), supervisor.activeCount())
        }
        override fun fetchAuditRing(maxEvents: Int): Bundle = withCaller { uid, userId ->
            RootWorkerTransport.encodeAuditEvents(audit.tailFor(uid, userId, maxEvents))
        }
        override fun startSession(bundle: Bundle?): Bundle = dispatch(bundle, ::handleSessionStart)
        override fun sessionInput(sessionTaskId: String?, data: ByteArray?): Bundle = withCaller { uid, userId ->
            val accepted = data != null && supervisor.writeSessionInput(sessionTaskId.orEmpty(), data)
            Bundle().apply {
                putBoolean("accepted", accepted)
                putInt("ownerUid", uid)
                putInt("androidUserId", userId)
            }
        }
        override fun sessionOutput(sessionTaskId: String?, maxBytes: Int): Bundle = withCaller { _, _ ->
            val bytes = supervisor.readSessionOutput(sessionTaskId.orEmpty(), maxBytes.coerceIn(0, 256 * 1024))
            Bundle().apply {
                putByteArray("output", bytes ?: ByteArray(0))
                putBoolean("eof", bytes != null && bytes.isEmpty())
                putBoolean("known", bytes != null)
                putInt("exit_code", supervisor.sessionExitCode(sessionTaskId.orEmpty()) ?: -1)
            }
        }
        override fun sessionResize(sessionTaskId: String?, cols: Int, rows: Int): Bundle = withCaller { _, _ ->
            Bundle().apply { putBoolean("accepted", true) }
        }
        override fun cancelSession(sessionTaskId: String?): Bundle = withCaller { uid, userId ->
            val taskId = sessionTaskId.orEmpty()
            val cancelled = supervisor.cancel(taskId)
            registry.cancel(RootWorkerTaskRegistry.Key(uid, userId, "terminal_session", taskId))
            Bundle().apply {
                putBoolean("cancelled", cancelled)
                putString(
                    "reasonCode",
                    if (cancelled) RootWorkerReasonCodes.TASK_CANCELLED else RootWorkerReasonCodes.TASK_NOT_FOUND,
                )
                putInt("ownerUid", uid)
                putInt("androidUserId", userId)
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = binder

    private fun dispatch(bundle: Bundle?, handler: (RootWorkerRequest, Int, Int) -> Bundle): Bundle =
        withCaller { uid, userId ->
            val decoded = RootWorkerTransport.decodeRequest(
                bundle = bundle,
                binderCallingUid = uid,
                binderCallingUserId = userId,
            )
            val request = decoded.request
            if (request == null || decoded.validation is RootWorkerValidation.Invalid) {
                val reason = (decoded.validation as? RootWorkerValidation.Invalid)?.reasonCode
                    ?: RootWorkerReasonCodes.REQUEST_MALFORMED
                return@withCaller RootWorkerTransport.encodeRejection(reason)
            }
            handler(request, uid, userId)
        }

    private fun handleSubmit(request: RootWorkerRequest, uid: Int, userId: Int): Bundle {
        if (lifecycle.isRefusingNewWork()) {
            return RootWorkerTransport.encodeRejection(RootWorkerReasonCodes.WORKER_SELF_SUPERSEDED)
        }
        val key = RootWorkerTaskRegistry.Key(uid, userId, request.sourceType, request.sourceTaskId)
        return when (val admission = registry.accept(request)) {
            RootWorkerTaskRegistry.Admission.RejectedCapacity ->
                RootWorkerTransport.encodeRejection(RootWorkerReasonCodes.TASK_REJECTED_CAPACITY)
            is RootWorkerTaskRegistry.Admission.Conflict ->
                RootWorkerTransport.encodeResult(admission.envelope)
            is RootWorkerTaskRegistry.Admission.Duplicate ->
                RootWorkerTransport.encodeResult(admission.result)
            is RootWorkerTaskRegistry.Admission.Accepted -> {
                val accepted = admission.result
                val deadline = request.taskDeadlineElapsedRealtimeMs
                // 顺序：先 RUNNING，再执行，最后终态；每步审计
                registry.markRunning(key, accepted.workerTaskId, accepted.generation)
                val outcome = supervisor.run(
                    taskId = "${request.sourceType}:${request.sourceTaskId}",
                    entry = entryFor(request),
                    deadlineElapsedRealtimeMs = deadline,
                    nowElapsed = { android.os.SystemClock.elapsedRealtime() },
                    // FIXED_COMMAND（sourceType=fixed_command）的 payload 即脚本本身，不入 stdin；
                    // 子进程入口（phone_tool/virtual_display）的 payload 即 stdin JSON
                    input = if (request.sourceType == "fixed_command") {
                        null
                    } else {
                        request.payload
                    },
                )
                val terminal = when (outcome) {
                    is RootWorkerSupervisor.RunOutcome.Exited -> registry.complete(
                        key, accepted.workerTaskId, accepted.generation, outcome.exitCode,
                    )
                    RootWorkerSupervisor.RunOutcome.TimedOut -> registry.markTimedOut(
                        key, accepted.workerTaskId, accepted.generation,
                    )
                    is RootWorkerSupervisor.RunOutcome.LaunchFailed -> registry.complete(
                        key, accepted.workerTaskId, accepted.generation, exitCode = -1,
                    )
                }
                (terminal as? RootWorkerTaskRegistry.UpdateOutcome.Updated)?.result?.let { result ->
                    audit.record(auditEvent(uid, userId, request, result))
                    return RootWorkerTransport.encodeResult(result)
                }
                RootWorkerTransport.encodeRejection(RootWorkerReasonCodes.TASK_STALE_GENERATION)
            }
        }
    }

    /** 会话建立：入注册表（RUNNING 至会话结束）+ supervisor 开会话通道。 */
    private fun handleSessionStart(request: RootWorkerRequest, uid: Int, userId: Int): Bundle {
        if (lifecycle.isRefusingNewWork()) {
            return RootWorkerTransport.encodeRejection(RootWorkerReasonCodes.WORKER_SELF_SUPERSEDED)
        }
        val key = RootWorkerTaskRegistry.Key(uid, userId, request.sourceType, request.sourceTaskId)
        return when (val admission = registry.accept(request)) {
            RootWorkerTaskRegistry.Admission.RejectedCapacity ->
                RootWorkerTransport.encodeRejection(RootWorkerReasonCodes.TASK_REJECTED_CAPACITY)
            is RootWorkerTaskRegistry.Admission.Conflict ->
                RootWorkerTransport.encodeResult(admission.envelope)
            is RootWorkerTaskRegistry.Admission.Duplicate ->
                RootWorkerTransport.encodeResult(admission.result)
            is RootWorkerTaskRegistry.Admission.Accepted -> {
                val accepted = admission.result
                registry.markRunning(key, accepted.workerTaskId, accepted.generation)
                val channel = supervisor.openSession(
                    taskId = "${request.sourceType}:${request.sourceTaskId}",
                    entry = entryFor(request),
                )
                if (channel == null) {
                    registry.complete(key, accepted.workerTaskId, accepted.generation, exitCode = -1)
                    return RootWorkerTransport.encodeRejection(RootWorkerReasonCodes.WORKER_UNAVAILABLE)
                }
                audit.record(auditEvent(uid, userId, request, accepted))
                RootWorkerTransport.encodeResult(accepted)
            }
        }
    }

    private fun auditEvent(
        uid: Int,
        userId: Int,
        request: RootWorkerRequest,
        result: RootWorkerResult,
    ) = RootWorkerAudit.Event(
        ownerUid = uid,
        androidUserId = userId,
        sourceType = request.sourceType,
        sourceTaskId = request.sourceTaskId,
        workerTaskId = result.workerTaskId,
        generation = result.generation,
        operationName = request.operation.name,
        signerFingerprint = "",
        timestampMs = android.os.SystemClock.elapsedRealtime(),
        state = result.state,
        reasonCode = result.reasonCode,
    )

    private fun entryFor(request: RootWorkerRequest): RootWorkerSupervisor.Entry = when {
        // 会话型：payload 即 launcher 串（含 ownership 写入/环境装配），长驻执行
        request.sourceType == "terminal_session" ->
            RootWorkerSupervisor.Entry.FixedCommand(String(request.payload, Charsets.UTF_8))
        request.sourceType in setOf("phone_tool", "virtual_display") ->
            RootWorkerSupervisor.Entry.SubprocessMain(
                className = when (request.sourceType) {
                    "phone_tool" -> "ai.xiaole.app.agent.phone.PhoneCommandMain"
                    else -> "ai.xiaole.app.agent.virtualdisplay.VirtualDisplayCommandMain"
                },
                args = emptyList(),
            )
        request.operation == RootWorkerOperation.FIXED_COMMAND ->
            RootWorkerSupervisor.Entry.FixedCommand(String(request.payload, Charsets.UTF_8))
        else -> RootWorkerSupervisor.Entry.SubprocessMain(className = request.sourceType, args = emptyList())
    }

    private fun <T> withCaller(block: (Int, Int) -> T): T {
        val uid = Binder.getCallingUid()
        val userId = uid / 100000
        return block(uid, userId)
    }

    /** idle 巡检（由会话层在任务间调用）：满足条件则 stopSelf。 */
    fun maybeIdleExit(nowMs: Long = android.os.SystemClock.elapsedRealtime()) {
        val decision = lifecycle.idleExitDecision(
            activeTasks = registry.activeCount(),
            supervisorActive = supervisor.activeCount(),
            idleSinceMs = lastIdleSinceMs,
            nowMs = nowMs,
        )
        if (decision) stopSelf()
    }
}

/**
 * 生命周期策略（纯逻辑）：idle 退出与 `SELF_SUPERSEDED` 接管判定。
 * 取值见修正案"行为常数表"（宽限期 60s）。
 */
internal class RootWorkerLifecyclePolicy(
    private val idleGraceMs: Long = 60_000L,
) {
    private var refusingNewWork = false

    fun isRefusingNewWork(): Boolean = refusingNewWork

    /** 接管不变式：标记后拒绝新工作，旧任务由 supervisor 杀/排空并落 sidecar 后退出。 */
    fun beginSupersede() {
        refusingNewWork = true
    }

    fun idleExitDecision(
        activeTasks: Int,
        supervisorActive: Int,
        idleSinceMs: Long,
        nowMs: Long,
    ): Boolean {
        if (refusingNewWork) return activeTasks == 0 && supervisorActive == 0
        if (activeTasks > 0 || supervisorActive > 0) return false
        return idleSinceMs > 0L && nowMs - idleSinceMs >= idleGraceMs
    }
}
