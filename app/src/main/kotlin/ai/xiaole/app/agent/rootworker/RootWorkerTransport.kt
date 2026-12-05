package ai.xiaole.app.agent.rootworker

import android.os.Bundle
import android.os.SystemClock

/**
 * Bundle 信封编解码（typed AIDL 之上的传输层，修正案"传输形态"）。
 *
 * - 请求/结果经防御性拷贝进出（[RootWorkerRequest]/[RootWorkerResult] 构造期拷贝）；
 * - 未知操作码得独立原因码 `WORKER_OPERATION_UNSUPPORTED`（区分"旧 worker"与"损坏请求"）；
 * - 请求 DTO 内的 ownerUid/androidUserId 为断言字段：注册表键一律派生自 `Binder.getCallingUid()`。
 */
internal data class RootWorkerDecodedRequest(
    val request: RootWorkerRequest?,
    val validation: RootWorkerValidation,
)

internal object RootWorkerTransport {
    private const val KEY_MAGIC = "magic"
    private const val KEY_PROTOCOL = "protocol"
    private const val KEY_APP_VERSION = "app_version"
    private const val KEY_OWNER_UID = "owner_uid"
    private const val KEY_ANDROID_USER = "android_user"
    private const val KEY_SOURCE_TYPE = "source_type"
    private const val KEY_SOURCE_TASK_ID = "source_task_id"
    private const val KEY_OPERATION = "operation"
    private const val KEY_CALL_TIMEOUT = "call_timeout"
    private const val KEY_TASK_DEADLINE = "task_deadline"
    private const val KEY_PAYLOAD = "payload"

    fun encodeRequest(request: RootWorkerRequest): Bundle = Bundle().apply {
        putString(KEY_MAGIC, request.magic)
        putInt(KEY_PROTOCOL, request.protocolVersion)
        putString(KEY_APP_VERSION, request.appVersion)
        putInt(KEY_OWNER_UID, request.ownerUid)
        putInt(KEY_ANDROID_USER, request.androidUserId)
        putString(KEY_SOURCE_TYPE, request.sourceType)
        putString(KEY_SOURCE_TASK_ID, request.sourceTaskId)
        putString(KEY_OPERATION, request.operation.name)
        putLong(KEY_CALL_TIMEOUT, request.callTimeoutMs)
        if (request.taskDeadlineElapsedRealtimeMs != null) {
            putLong(KEY_TASK_DEADLINE, request.taskDeadlineElapsedRealtimeMs)
        }
        putByteArray(KEY_PAYLOAD, request.payload)
    }

    fun decodeRequest(
        bundle: Bundle?,
        binderCallingUid: Int,
        binderCallingUserId: Int,
        nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
    ): RootWorkerDecodedRequest {
        val decoded = runCatching {
            requireNotNull(bundle)
            val operationName = requireNotNull(bundle.getString(KEY_OPERATION))
            val operation = try {
                RootWorkerOperation.valueOf(operationName)
            } catch (error: IllegalArgumentException) {
                return RootWorkerDecodedRequest(
                    request = null,
                    validation = RootWorkerValidation.Invalid(RootWorkerReasonCodes.OPERATION_UNSUPPORTED),
                )
            }
            RootWorkerRequest(
                magic = requireNotNull(bundle.getString(KEY_MAGIC)),
                protocolVersion = bundle.getInt(KEY_PROTOCOL, -1),
                appVersion = requireNotNull(bundle.getString(KEY_APP_VERSION)),
                ownerUid = bundle.getInt(KEY_OWNER_UID, -1),
                androidUserId = bundle.getInt(KEY_ANDROID_USER, -1),
                sourceType = requireNotNull(bundle.getString(KEY_SOURCE_TYPE)),
                sourceTaskId = requireNotNull(bundle.getString(KEY_SOURCE_TASK_ID)),
                operation = operation,
                callTimeoutMs = bundle.getLong(KEY_CALL_TIMEOUT, RootWorkerTimeouts.callTimeoutFor(operation)),
                taskDeadlineElapsedRealtimeMs = if (bundle.containsKey(KEY_TASK_DEADLINE)) {
                    bundle.getLong(KEY_TASK_DEADLINE)
                } else {
                    null
                },
                payload = requireNotNull(bundle.getByteArray(KEY_PAYLOAD)),
            )
        }.getOrElse {
            return RootWorkerDecodedRequest(
                request = null,
                validation = RootWorkerValidation.Invalid(RootWorkerReasonCodes.REQUEST_MALFORMED),
            )
        }
        // 身份字段断言化：与内核 Binder 身份不一致即拒（真正判定仍以 getCallingUid 派生键为准）。
        val identityFailure = when {
            binderCallingUid != decoded.ownerUid -> RootWorkerReasonCodes.CALLER_UID_MISMATCH
            binderCallingUserId != decoded.androidUserId -> RootWorkerReasonCodes.CALLER_USER_MISMATCH
            else -> null
        }
        if (identityFailure != null) {
            return RootWorkerDecodedRequest(
                request = null,
                validation = RootWorkerValidation.Invalid(identityFailure),
            )
        }
        return RootWorkerDecodedRequest(
            request = decoded,
            validation = RootWorkerContract.validate(decoded, nowElapsedRealtimeMs),
        )
    }

    // ===== 结果侧编码（worker → app）=====

    fun encodeResult(result: RootWorkerResult): Bundle = Bundle().apply {
        putInt("ownerUid", result.ownerUid)
        putInt("androidUserId", result.androidUserId)
        putString("source_type", result.sourceType)
        putString("source_task_id", result.sourceTaskId)
        putString("worker_instance_id", result.workerInstanceId)
        putString("worker_task_id", result.workerTaskId)
        putLong("generation", result.generation)
        putString("state", result.state.name)
        putInt("exit_code", result.exitCode)
        putByteArray("inline_tail", result.inlineTail)
        putString("output_spool_id", result.outputSpoolId)
        putBoolean("output_truncated", result.outputTruncated)
        putString("reason_code", result.reasonCode)
    }

    fun decodeResult(bundle: Bundle?): RootWorkerResult? = runCatching {
        requireNotNull(bundle)
        RootWorkerResult(
            ownerUid = bundle.getInt("ownerUid", -1),
            androidUserId = bundle.getInt("androidUserId", -1),
            sourceType = requireNotNull(bundle.getString("source_type")),
            sourceTaskId = requireNotNull(bundle.getString("source_task_id")),
            workerInstanceId = bundle.getString("worker_instance_id").orEmpty(),
            workerTaskId = bundle.getString("worker_task_id").orEmpty(),
            generation = bundle.getLong("generation"),
            state = RootWorkerTaskState.valueOf(requireNotNull(bundle.getString("state"))),
            exitCode = bundle.getInt("exit_code", -1),
            inlineTail = bundle.getByteArray("inline_tail") ?: ByteArray(0),
            outputSpoolId = bundle.getString("output_spool_id"),
            outputTruncated = bundle.getBoolean("output_truncated", false),
            reasonCode = bundle.getString("reason_code").orEmpty(),
        )
    }.getOrNull()

    fun encodeQueryResult(result: RootWorkerQueryResult): Bundle = Bundle().apply {
        when (result) {
            is RootWorkerQueryResult.Found -> {
                putString("query_kind", "FOUND")
                putBundle("result", encodeResult(result.result))
            }
            is RootWorkerQueryResult.Tombstone -> {
                putString("query_kind", "TOMBSTONE")
                putString("reason_code", result.reasonCode)
            }
            RootWorkerQueryResult.NotFound -> putString("query_kind", "NOT_FOUND")
            is RootWorkerQueryResult.Unreachable -> {
                putString("query_kind", "UNREACHABLE")
                putString("reason_code", result.reasonCode)
            }
        }
    }

    fun decodeQueryResult(bundle: Bundle?): RootWorkerQueryResult = when (bundle?.getString("query_kind")) {
        "FOUND" -> decodeResult(bundle.getBundle("result"))
            ?.let { RootWorkerQueryResult.Found(it) }
            ?: RootWorkerQueryResult.Unreachable(RootWorkerReasonCodes.REQUEST_MALFORMED)
        "TOMBSTONE" -> RootWorkerQueryResult.Tombstone(bundle.getString("reason_code").orEmpty())
        "NOT_FOUND" -> RootWorkerQueryResult.NotFound
        else -> RootWorkerQueryResult.Unreachable(RootWorkerReasonCodes.WORKER_UNAVAILABLE)
    }

    fun encodeRejection(reasonCode: String): Bundle = Bundle().apply {
        putString("query_kind", "REJECTED")
        putString("reason_code", reasonCode)
    }

    fun encodeHealth(activeTasks: Int, supervisorActive: Int): Bundle = Bundle().apply {
        putInt("active_tasks", activeTasks)
        putInt("supervisor_active", supervisorActive)
        putInt("protocol_version", RootWorkerContract.CURRENT_PROTOCOL_VERSION)
    }

    fun encodeAuditEvents(events: List<RootWorkerAudit.Event>): Bundle = Bundle().apply {
        putInt("event_count", events.size)
        putStringArrayList(
            "events",
            ArrayList(events.map { event ->
                listOf(
                    event.sourceType, event.sourceTaskId, event.workerTaskId,
                    event.generation.toString(), event.operationName,
                    event.timestampMs.toString(), event.state?.name.orEmpty(), event.reasonCode,
                ).joinToString("\t")
            }),
        )
    }
}
