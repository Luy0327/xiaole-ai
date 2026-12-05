package ai.xiaole.app.agent.rootworker

import android.os.Bundle
import android.os.SystemClock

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
    private const val KEY_DEADLINE = "deadline"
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
        putLong(KEY_DEADLINE, request.deadlineElapsedRealtimeMs)
        putByteArray(KEY_PAYLOAD, request.payload.copyOf())
    }

    fun decodeRequest(
        bundle: Bundle?,
        binderCallingUid: Int,
        binderCallingUserId: Int,
        nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
    ): RootWorkerDecodedRequest {
        val request = runCatching {
            requireNotNull(bundle)
            RootWorkerRequest(
                magic = requireNotNull(bundle.getString(KEY_MAGIC)),
                protocolVersion = bundle.getInt(KEY_PROTOCOL, -1),
                appVersion = requireNotNull(bundle.getString(KEY_APP_VERSION)),
                ownerUid = bundle.getInt(KEY_OWNER_UID, -1),
                androidUserId = bundle.getInt(KEY_ANDROID_USER, -1),
                sourceType = requireNotNull(bundle.getString(KEY_SOURCE_TYPE)),
                sourceTaskId = requireNotNull(bundle.getString(KEY_SOURCE_TASK_ID)),
                operation = requireNotNull(bundle.getString(KEY_OPERATION))
                    .let(RootWorkerOperation::valueOf),
                deadlineElapsedRealtimeMs = bundle.getLong(KEY_DEADLINE, 0L),
                payload = requireNotNull(bundle.getByteArray(KEY_PAYLOAD)),
            )
        }.getOrElse {
            return RootWorkerDecodedRequest(
                request = null,
                validation = RootWorkerValidation.Invalid("WORKER_REQUEST_MALFORMED"),
            )
        }
        val identityFailure = when {
            binderCallingUid != request.ownerUid -> "ROOT_WORKER_CALLER_UID_MISMATCH"
            binderCallingUserId != request.androidUserId -> "ROOT_WORKER_CALLER_USER_MISMATCH"
            else -> null
        }
        if (identityFailure != null) {
            return RootWorkerDecodedRequest(
                request = null,
                validation = RootWorkerValidation.Invalid(identityFailure),
            )
        }
        return RootWorkerDecodedRequest(
            request = request,
            validation = RootWorkerContract.validate(request, nowElapsedRealtimeMs),
        )
    }
}
