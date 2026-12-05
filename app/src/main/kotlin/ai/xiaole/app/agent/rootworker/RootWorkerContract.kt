package ai.xiaole.app.agent.rootworker

/**
 * Root worker 协议契约：状态机边规则、操作分类、时限、有界 DTO 与稳定原因码。
 *
 * 设计依据：阶段 1–3 修正案 §2（任务模型、重连与终态语义）与"接口签名块"。
 * DTO 以不可变为绝对要求：构造期防御拷贝 + 内容摘要相等性（`equals`/`hashCode` 基于
 * 字段内容的 SHA-256 摘要而非 `ByteArray` 引用；二者分工：拷贝保不可变，摘要保可比）。
 */

/** 操作幂等性分类（唯一定义域，供台账分类与失联重发判定使用）。 */
internal enum class RootWorkerOpClass {
    /** 可证幂等的只读：失联后允许重发/重查。 */
    IDEMPOTENT_READ,
    /** 非幂等读：失联后按写规则处理。 */
    READ,
    /** 写操作：失联后永不重放。 */
    WRITE,
    /** 交互会话：按写规则处理，不支持重启后重挂。 */
    SESSION,
}

internal object RootWorkerReasonCodes {
    // 连接/引导类 ROOT_WORKER_*
    const val WORKER_UNAVAILABLE = "ROOT_WORKER_UNAVAILABLE"
    const val WORKER_BOOTSTRAP_FAILED = "ROOT_WORKER_BOOTSTRAP_FAILED"
    const val WORKER_HANDOFF_FAILED = "ROOT_WORKER_HANDOFF_FAILED"
    const val WORKER_PROTOCOL_MISMATCH = "ROOT_WORKER_PROTOCOL_MISMATCH"
    const val WORKER_SELF_SUPERSEDED = "ROOT_WORKER_SELF_SUPERSEDED"
    const val WORKER_CIRCUITED = "ROOT_WORKER_CIRCUITED"
    const val WORKER_READY = "ROOT_WORKER_READY"
    const val WORKER_STOPPED = "ROOT_WORKER_STOPPED"
    // 任务/注册表类 TASK_*
    const val TASK_ACCEPTED = "TASK_ACCEPTED"
    const val TASK_RUNNING = "TASK_RUNNING"
    const val TASK_SUCCEEDED = "TASK_SUCCEEDED"
    const val TASK_EXIT_NONZERO = "TASK_EXIT_NONZERO"
    const val TASK_CANCEL_REQUESTED = "TASK_CANCEL_REQUESTED"
    const val TASK_CANCELLED = "TASK_CANCELLED"
    const val TASK_CANCEL_UNCONFIRMED = "TASK_CANCEL_UNCONFIRMED"
    const val TASK_TIMED_OUT = "TASK_TIMED_OUT"
    const val TASK_ID_CONFLICT = "TASK_ID_CONFLICT"
    const val TASK_NOT_FOUND = "TASK_NOT_FOUND"
    const val TASK_STALE_GENERATION = "TASK_STALE_GENERATION"
    const val TASK_EVICTED = "TASK_EVICTED"
    const val TASK_RESULT_EXPIRED = "TASK_RESULT_EXPIRED"
    const val TASK_REJECTED_CAPACITY = "TASK_REJECTED_CAPACITY"
    // 协议与身份校验类 WORKER_*
    const val REQUEST_MALFORMED = "WORKER_REQUEST_MALFORMED"
    const val MAGIC_INVALID = "WORKER_MAGIC_INVALID"
    const val TASK_ID_INVALID = "WORKER_TASK_ID_INVALID"
    const val DEADLINE_EXPIRED = "WORKER_DEADLINE_EXPIRED"
    const val INPUT_LIMIT = "WORKER_INPUT_LIMIT"
    const val APP_VERSION_INVALID = "WORKER_APP_VERSION_INVALID"
    const val OPERATION_UNSUPPORTED = "WORKER_OPERATION_UNSUPPORTED"
    const val CALLER_UID_MISMATCH = "WORKER_CALLER_UID_MISMATCH"
    const val CALLER_USER_MISMATCH = "WORKER_CALLER_USER_MISMATCH"
    const val CALLER_SIGNATURE_MISMATCH = "WORKER_CALLER_SIGNATURE_MISMATCH"

    /** 原因码映射表（修正案"原因码映射表"的可机读子集）：码 → (用户文案要点, 可否自动重试)。 */
    val userFacing: Map<String, Pair<String, Boolean>> = mapOf(
        WORKER_UNAVAILABLE to ("Root 任务暂不可用" to false),
        WORKER_BOOTSTRAP_FAILED to ("引导受阻" to false),
        WORKER_HANDOFF_FAILED to ("连接建立失败" to true),
        WORKER_PROTOCOL_MISMATCH to ("版本不匹配" to false),
        WORKER_SELF_SUPERSEDED to ("正在切换" to true),
        WORKER_CIRCUITED to ("连续失败已暂停" to true),
        TASK_CANCEL_UNCONFIRMED to ("结果无法确认" to false),
        TASK_EVICTED to ("结果已过期无法证明" to false),
        TASK_RESULT_EXPIRED to ("结果已过期无法证明" to false),
        TASK_NOT_FOUND to ("提交未受理" to true),
        TASK_STALE_GENERATION to ("过期响应已丢弃" to true),
        TASK_ID_CONFLICT to ("任务键已被占用" to false),
        TASK_REJECTED_CAPACITY to ("任务数已满" to true),
    )
}

internal enum class RootWorkerOperation(val opClass: RootWorkerOpClass, val maxPayloadBytes: Int) {
    FIXED_COMMAND(RootWorkerOpClass.WRITE, 128 * 1024),
    TERMINAL_SESSION_START(RootWorkerOpClass.SESSION, 16 * 1024),
    TERMINAL_SESSION_INPUT(RootWorkerOpClass.SESSION, 64 * 1024),
    TERMINAL_SESSION_RESIZE(RootWorkerOpClass.SESSION, 256),
    TERMINAL_SESSION_CANCEL(RootWorkerOpClass.SESSION, 1024),
    TASK_QUERY(RootWorkerOpClass.IDEMPOTENT_READ, 1024),
    TASK_CANCEL(RootWorkerOpClass.WRITE, 1024),
    HEALTH_CHECK(RootWorkerOpClass.IDEMPOTENT_READ, 256),
    FETCH_AUDIT_RING(RootWorkerOpClass.IDEMPOTENT_READ, 256),
    ;

    /** 通道调用：豁免任务 deadline（只受调用超时约束），不入任务注册表。 */
    val isChannelCall: Boolean
        get() = when (this) {
            TERMINAL_SESSION_INPUT, TERMINAL_SESSION_RESIZE,
            TASK_QUERY, TASK_CANCEL, HEALTH_CHECK, FETCH_AUDIT_RING,
            -> true
            else -> false
        }
}

internal enum class RootWorkerTaskState {
    ACCEPTED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCEL_REQUESTED,
    CANCELLED,
    TIMED_OUT,
    INTERRUPTED,
    OUTCOME_UNKNOWN,
}

/**
 * 九状态权威转换表的边规则与终态优先级（逐格测试）：
 *
 * | 事件 | 前置态 | 后置态 |
 * | --- | --- | --- |
 * | 入册 | — | ACCEPTED |
 * | 开跑 | ACCEPTED | RUNNING |
 * | 自然退出 0 | RUNNING | SUCCEEDED |
 * | 自然退出 ≠0 | RUNNING | FAILED |
 * | 取消受理 | ACCEPTED | CANCELLED（粘滞） |
 * | 取消受理 | RUNNING | CANCEL_REQUESTED |
 * | 取消完成 | CANCEL_REQUESTED | CANCELLED（粘滞，不被晚到完成覆盖） |
 * | deadline/会话寿命到点 | ACCEPTED / RUNNING | TIMED_OUT |
 *
 * 终态按事件序，首个成立者获胜；CANCELLED 一经确认即粘滞。
 * INTERRUPTED / OUTCOME_UNKNOWN 由 App 侧对账派生，worker 侧不产生。
 */
internal object RootWorkerTaskTransitions {
    private val terminal = setOf(
        RootWorkerTaskState.SUCCEEDED,
        RootWorkerTaskState.FAILED,
        RootWorkerTaskState.CANCELLED,
        RootWorkerTaskState.TIMED_OUT,
        RootWorkerTaskState.INTERRUPTED,
        RootWorkerTaskState.OUTCOME_UNKNOWN,
    )

    fun isTerminal(state: RootWorkerTaskState): Boolean = state in terminal

    fun canStart(state: RootWorkerTaskState): Boolean = state == RootWorkerTaskState.ACCEPTED

    fun canComplete(state: RootWorkerTaskState): Boolean =
        state == RootWorkerTaskState.RUNNING || state == RootWorkerTaskState.CANCEL_REQUESTED

    fun canTimeOut(state: RootWorkerTaskState): Boolean =
        state == RootWorkerTaskState.ACCEPTED || state == RootWorkerTaskState.RUNNING

    /** 取消粘滞：终态之后的取消不再改写状态。 */
    fun cancelNext(state: RootWorkerTaskState): RootWorkerTaskState? = when (state) {
        RootWorkerTaskState.ACCEPTED -> RootWorkerTaskState.CANCELLED
        RootWorkerTaskState.RUNNING -> RootWorkerTaskState.CANCEL_REQUESTED
        RootWorkerTaskState.CANCEL_REQUESTED -> RootWorkerTaskState.CANCEL_REQUESTED
        else -> null
    }

    /** 完成与取消竞态：CANCEL_REQUESTED 优先于晚到的自然退出（设计"取消终态不被晚到完成覆盖"）。 */
    fun completeNext(state: RootWorkerTaskState, exitCode: Int): RootWorkerTaskState? = when (state) {
        RootWorkerTaskState.CANCEL_REQUESTED -> RootWorkerTaskState.CANCELLED
        RootWorkerTaskState.RUNNING ->
            if (exitCode == 0) RootWorkerTaskState.SUCCEEDED else RootWorkerTaskState.FAILED
        else -> null
    }
}

/**
 * 三层时限（修正案 §2）：
 * (i) 调用超时：作用于所有调用（含通道调用），只失败该调用、不碰进程组；
 * (ii) 任务 deadline：仅注册表执行类操作，唯一触发杀进程组 ⇒ TIMED_OUT；
 * (iii) 会话寿命 idleTimeout/maxLifetime：作用于会话任务本身（归会话层，见 [RootWorkerSupervisor]）。
 */
internal object RootWorkerTimeouts {
    const val CALL_TIMEOUT_MS = 10_000L
    const val CHANNEL_CALL_TIMEOUT_MS = 5_000L
    const val TASK_DEADLINE_DEFAULT_MS = 10 * 60_000L
    const val TASK_DEADLINE_MAX_MS = 2 * 60 * 60_000L
    const val SESSION_IDLE_TIMEOUT_MS = 10 * 60_000L
    const val SESSION_MAX_LIFETIME_MS = 24 * 60 * 60_000L

    fun callTimeoutFor(operation: RootWorkerOperation): Long =
        if (operation.isChannelCall) CHANNEL_CALL_TIMEOUT_MS else CALL_TIMEOUT_MS

    fun clampTaskDeadline(requestedMs: Long?): Long =
        requestedMs?.coerceIn(1L, TASK_DEADLINE_MAX_MS) ?: TASK_DEADLINE_DEFAULT_MS
}

/**
 * 不可变请求：普通类（非 data class）——data class 的 `copy()` 会绕过防御拷贝泄漏内部数组，
 * 故以显式访问器 + 内容摘要等值替代。
 */
internal class RootWorkerRequest(
    val magic: String,
    val protocolVersion: Int,
    val appVersion: String,
    val ownerUid: Int,
    val androidUserId: Int,
    val sourceType: String,
    val sourceTaskId: String,
    val operation: RootWorkerOperation,
    val callTimeoutMs: Long,
    val taskDeadlineElapsedRealtimeMs: Long?,
    payload: ByteArray,
) {
    /** 构造期防御拷贝；访问经 [payload]，调用方拿不到内部数组引用。 */
    private val payloadCopy: ByteArray = payload.copyOf()

    val payload: ByteArray
        get() = payloadCopy.copyOf()

    val payloadSize: Int get() = payloadCopy.size

    val contentDigest: String = digestOf(
        operation.name, sourceType, sourceTaskId, payloadCopy,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RootWorkerRequest) return false
        return contentDigest == other.contentDigest &&
            magic == other.magic && protocolVersion == other.protocolVersion &&
            appVersion == other.appVersion && ownerUid == other.ownerUid &&
            androidUserId == other.androidUserId &&
            callTimeoutMs == other.callTimeoutMs &&
            taskDeadlineElapsedRealtimeMs == other.taskDeadlineElapsedRealtimeMs &&
            operation == other.operation && sourceType == other.sourceType &&
            sourceTaskId == other.sourceTaskId
    }

    override fun hashCode(): Int = contentDigest.hashCode()
}

/**
 * 不可变结果：普通类（非 data class），派生用 [with]（不绕过防御拷贝）。
 */
internal class RootWorkerResult(
    val ownerUid: Int,
    val androidUserId: Int,
    val sourceType: String,
    val sourceTaskId: String,
    val workerInstanceId: String,
    val workerTaskId: String,
    val generation: Long,
    val state: RootWorkerTaskState,
    val exitCode: Int = -1,
    inlineTail: ByteArray = ByteArray(0),
    /** spool 输出的标识；传输层映射为 `ParcelFileDescriptor`（修正案"接口签名块"的 outputFd）。 */
    val outputSpoolId: String? = null,
    val outputTruncated: Boolean = false,
    val reasonCode: String = "",
) {
    private val tailCopy: ByteArray = inlineTail.copyOf()

    val inlineTail: ByteArray
        get() = tailCopy.copyOf()

    val inlineTailSize: Int get() = tailCopy.size

    init {
        require(tailCopy.size <= RootWorkerContract.MAX_INLINE_TAIL_BYTES) {
            "inlineTail exceeds ${RootWorkerContract.MAX_INLINE_TAIL_BYTES}"
        }
        require(workerTaskId.isEmpty() || workerTaskId.matches(Regex("[A-Za-z0-9._:-]{1,128}"))) {
            "workerTaskId must be empty or a bounded token"
        }
    }

    /** 内容摘要相等性：等值比较基于内容摘要，不依赖 ByteArray 引用。 */
    val contentDigest: String = digestOf(
        state.name, reasonCode, exitCode.toString(), tailCopy,
    )

    /** 显式派生（替代 data class copy，杜绝内部数组别名泄漏）。 */
    fun with(
        state: RootWorkerTaskState = this.state,
        exitCode: Int = this.exitCode,
        reasonCode: String = this.reasonCode,
    ): RootWorkerResult = RootWorkerResult(
        ownerUid = ownerUid,
        androidUserId = androidUserId,
        sourceType = sourceType,
        sourceTaskId = sourceTaskId,
        workerInstanceId = workerInstanceId,
        workerTaskId = workerTaskId,
        generation = generation,
        state = state,
        exitCode = exitCode,
        inlineTail = tailCopy,
        outputSpoolId = outputSpoolId,
        outputTruncated = outputTruncated,
        reasonCode = reasonCode,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RootWorkerResult) return false
        return contentDigest == other.contentDigest &&
            ownerUid == other.ownerUid && androidUserId == other.androidUserId &&
            sourceType == other.sourceType && sourceTaskId == other.sourceTaskId &&
            workerInstanceId == other.workerInstanceId && workerTaskId == other.workerTaskId &&
            generation == other.generation && state == other.state &&
            outputSpoolId == other.outputSpoolId && outputTruncated == other.outputTruncated
    }

    override fun hashCode(): Int = contentDigest.hashCode()

    companion object {
        /** TASK_ID_CONFLICT 最小信封：零执行负载，不继承既有任务的任何结果字段。 */
        fun conflictEnvelope(
            ownerUid: Int,
            androidUserId: Int,
            sourceType: String,
            sourceTaskId: String,
        ): RootWorkerResult = RootWorkerResult(
            ownerUid = ownerUid,
            androidUserId = androidUserId,
            sourceType = sourceType,
            sourceTaskId = sourceTaskId,
            workerInstanceId = "",
            workerTaskId = "",
            generation = 0L,
            state = RootWorkerTaskState.FAILED,
            reasonCode = RootWorkerReasonCodes.TASK_ID_CONFLICT,
        )
    }
}

/** 重连对账的查询结果：显式区分"已入册/墓碑/从未入册/不可达"，供决策表逐格分类。 */
internal sealed interface RootWorkerQueryResult {
    data class Found(val result: RootWorkerResult) : RootWorkerQueryResult
    data class Tombstone(val reasonCode: String) : RootWorkerQueryResult
    data object NotFound : RootWorkerQueryResult
    data class Unreachable(val reasonCode: String) : RootWorkerQueryResult
}

internal sealed interface RootWorkerValidation {
    data object Valid : RootWorkerValidation
    data class Invalid(val reasonCode: String) : RootWorkerValidation
}

internal object RootWorkerContract {
    const val MAGIC = "XIAOLE_ROOT_WORKER"
    const val CURRENT_PROTOCOL_VERSION = 1
    const val MAX_REQUEST_BYTES = 128 * 1024
    const val MAX_RESULT_BYTES = 256 * 1024
    const val MAX_INLINE_TAIL_BYTES = 16 * 1024
    private const val TASK_ID_PATTERN = "[A-Za-z0-9][A-Za-z0-9._:-]{0,127}"

    fun validate(request: RootWorkerRequest, nowElapsedRealtimeMs: Long): RootWorkerValidation = when {
        request.magic != MAGIC -> RootWorkerValidation.Invalid(RootWorkerReasonCodes.MAGIC_INVALID)
        request.protocolVersion != CURRENT_PROTOCOL_VERSION ->
            RootWorkerValidation.Invalid(RootWorkerReasonCodes.WORKER_PROTOCOL_MISMATCH)
        !request.sourceType.matches(Regex("[a-z][a-z0-9_]{0,31}")) ||
            !request.sourceTaskId.matches(Regex(TASK_ID_PATTERN)) ->
            RootWorkerValidation.Invalid(RootWorkerReasonCodes.TASK_ID_INVALID)
        !RootTaskSourceTypes.isRegistered(request.sourceType) ->
            RootWorkerValidation.Invalid(RootWorkerReasonCodes.TASK_ID_INVALID)
        request.payloadSize > request.operation.maxPayloadBytes ->
            RootWorkerValidation.Invalid(RootWorkerReasonCodes.INPUT_LIMIT)
        request.payloadSize > MAX_REQUEST_BYTES ->
            RootWorkerValidation.Invalid(RootWorkerReasonCodes.INPUT_LIMIT)
        request.appVersion.isBlank() || request.appVersion.length > 64 ->
            RootWorkerValidation.Invalid(RootWorkerReasonCodes.APP_VERSION_INVALID)
        // 任务 deadline 只约束执行类操作；通道调用豁免（只受调用超时约束）。
        !request.operation.isChannelCall && request.taskDeadlineElapsedRealtimeMs != null &&
            request.taskDeadlineElapsedRealtimeMs <= nowElapsedRealtimeMs ->
            RootWorkerValidation.Invalid(RootWorkerReasonCodes.DEADLINE_EXPIRED)
        else -> RootWorkerValidation.Valid
    }
}

private fun digestOf(vararg parts: Any?): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    parts.forEach { part ->
        when (part) {
            null -> digest.update(0)
            is ByteArray -> {
                digest.update(part)
                digest.update(0)
            }
            else -> {
                digest.update(part.toString().toByteArray(Charsets.UTF_8))
                digest.update(0)
            }
        }
    }
    return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
}
