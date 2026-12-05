package ai.xiaole.app.agent.rootworker

internal object RootWorkerContract {
    const val MAGIC = "XIAOLE_ROOT_WORKER"
    const val CURRENT_PROTOCOL_VERSION = 1
    const val MAX_REQUEST_BYTES = 128 * 1024
    const val MAX_RESULT_BYTES = 256 * 1024
    private const val MAX_TERMINAL_INPUT_BYTES = 32 * 1024
    private const val TASK_ID_PATTERN = "[A-Za-z0-9][A-Za-z0-9._:-]{0,127}"

    fun validate(request: RootWorkerRequest, nowElapsedRealtimeMs: Long): RootWorkerValidation = when {
        request.magic != MAGIC -> RootWorkerValidation.Invalid("WORKER_MAGIC_INVALID")
        request.protocolVersion != CURRENT_PROTOCOL_VERSION ->
            RootWorkerValidation.Invalid("WORKER_PROTOCOL_MISMATCH")
        !request.sourceType.matches(Regex("[a-z][a-z0-9_]{0,31}")) ||
            !request.sourceTaskId.matches(Regex(TASK_ID_PATTERN)) ->
            RootWorkerValidation.Invalid("WORKER_TASK_ID_INVALID")
        request.deadlineElapsedRealtimeMs <= nowElapsedRealtimeMs ->
            RootWorkerValidation.Invalid("WORKER_DEADLINE_EXPIRED")
        request.payload.size > request.operation.maxPayloadBytes ->
            RootWorkerValidation.Invalid("WORKER_INPUT_LIMIT")
        request.appVersion.isBlank() || request.appVersion.length > 64 ->
            RootWorkerValidation.Invalid("WORKER_APP_VERSION_INVALID")
        else -> RootWorkerValidation.Valid
    }

    private val RootWorkerOperation.maxPayloadBytes: Int
        get() = when (this) {
            RootWorkerOperation.TERMINAL_SESSION_INPUT -> MAX_TERMINAL_INPUT_BYTES
            else -> MAX_REQUEST_BYTES
        }
}

internal enum class RootWorkerOperation {
    FIXED_COMMAND,
    TERMINAL_SESSION_START,
    TERMINAL_SESSION_INPUT,
    TERMINAL_SESSION_RESIZE,
    TERMINAL_SESSION_CANCEL,
    TASK_QUERY,
    TASK_CANCEL,
    HEALTH_CHECK,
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

internal data class RootWorkerRequest(
    val magic: String,
    val protocolVersion: Int,
    val appVersion: String,
    val ownerUid: Int,
    val androidUserId: Int,
    val sourceType: String,
    val sourceTaskId: String,
    val operation: RootWorkerOperation,
    val deadlineElapsedRealtimeMs: Long,
    val payload: ByteArray,
)

internal data class RootWorkerResult(
    val ownerUid: Int,
    val androidUserId: Int,
    val sourceType: String,
    val sourceTaskId: String,
    val workerInstanceId: String,
    val workerTaskId: String,
    val generation: Long,
    val state: RootWorkerTaskState,
    val exitCode: Int = -1,
    val stdout: ByteArray = ByteArray(0),
    val stderr: ByteArray = ByteArray(0),
    val reasonCode: String = "",
    val truncated: Boolean = false,
) {
    init {
        require(stdout.size.toLong() + stderr.size.toLong() <= RootWorkerContract.MAX_RESULT_BYTES)
    }
}

internal sealed interface RootWorkerValidation {
    data object Valid : RootWorkerValidation
    data class Invalid(val reasonCode: String) : RootWorkerValidation
}
