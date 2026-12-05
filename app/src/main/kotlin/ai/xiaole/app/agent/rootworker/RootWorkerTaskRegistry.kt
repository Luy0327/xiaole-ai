package ai.xiaole.app.agent.rootworker

import java.security.MessageDigest
import java.util.UUID

/** In-memory worker ownership table. Durable metadata storage is added with the worker process lifecycle. */
internal class RootWorkerTaskRegistry(
    private val workerInstanceId: String = UUID.randomUUID().toString(),
) {
    private val records = linkedMapOf<TaskKey, Record>()
    private var generation = 0L

    @Synchronized
    fun accept(request: RootWorkerRequest): RootWorkerResult {
        val taskKey = TaskKey(request.ownerUid, request.androidUserId, request.sourceType, request.sourceTaskId)
        val existing = records[taskKey]
        val digest = request.operation.name.toByteArray() + byteArrayOf(0) + request.payload
        if (existing != null) {
            if (existing.payloadDigest != digest.digest()) {
                return existing.result.copy(
                    ownerUid = request.ownerUid,
                    androidUserId = request.androidUserId,
                    sourceType = request.sourceType,
                    sourceTaskId = request.sourceTaskId,
                    state = RootWorkerTaskState.FAILED,
                    reasonCode = "TASK_ID_CONFLICT",
                )
            }
            return existing.result
        }
        val record = Record(
            payloadDigest = digest.digest(),
            result = RootWorkerResult(
                ownerUid = request.ownerUid,
                androidUserId = request.androidUserId,
                sourceType = request.sourceType,
                sourceTaskId = request.sourceTaskId,
                workerInstanceId = workerInstanceId,
                workerTaskId = UUID.randomUUID().toString(),
                generation = ++generation,
                state = RootWorkerTaskState.ACCEPTED,
                reasonCode = "TASK_ACCEPTED",
            ),
        )
        records[taskKey] = record
        return record.result
    }

    @Synchronized
    fun markRunning(
        ownerUid: Int,
        androidUserId: Int,
        sourceType: String,
        sourceTaskId: String,
        workerTaskId: String,
        taskGeneration: Long,
    ): RootWorkerResult? = update(
        TaskKey(ownerUid, androidUserId, sourceType, sourceTaskId),
        workerTaskId,
        taskGeneration,
    ) { current ->
            if (current.state != RootWorkerTaskState.ACCEPTED) return null
            current.copy(state = RootWorkerTaskState.RUNNING, reasonCode = "TASK_RUNNING")
        }

    @Synchronized
    fun complete(
        ownerUid: Int,
        androidUserId: Int,
        sourceType: String,
        sourceTaskId: String,
        workerTaskId: String,
        taskGeneration: Long,
        exitCode: Int,
    ): RootWorkerResult? = update(
        TaskKey(ownerUid, androidUserId, sourceType, sourceTaskId),
        workerTaskId,
        taskGeneration,
    ) { current ->
        if (current.state !in setOf(RootWorkerTaskState.RUNNING, RootWorkerTaskState.CANCEL_REQUESTED)) return null
        if (current.state == RootWorkerTaskState.CANCEL_REQUESTED) {
            current.copy(state = RootWorkerTaskState.CANCELLED, reasonCode = "TASK_CANCELLED")
        } else {
            current.copy(
                state = if (exitCode == 0) RootWorkerTaskState.SUCCEEDED else RootWorkerTaskState.FAILED,
                exitCode = exitCode,
                reasonCode = if (exitCode == 0) "TASK_SUCCEEDED" else "TASK_EXIT_NONZERO",
            )
        }
    }

    @Synchronized
    fun cancel(ownerUid: Int, androidUserId: Int, sourceType: String, sourceTaskId: String): RootWorkerResult? {
        val taskKey = TaskKey(ownerUid, androidUserId, sourceType, sourceTaskId)
        val record = records[taskKey] ?: return null
        val current = record.result
        val next = when (current.state) {
            RootWorkerTaskState.ACCEPTED -> current.copy(
                state = RootWorkerTaskState.CANCELLED,
                reasonCode = "TASK_CANCELLED",
            )
            RootWorkerTaskState.RUNNING -> current.copy(
                state = RootWorkerTaskState.CANCEL_REQUESTED,
                reasonCode = "TASK_CANCEL_REQUESTED",
            )
            else -> current
        }
        records[taskKey] = record.copy(result = next)
        return next
    }

    @Synchronized
    fun query(ownerUid: Int, androidUserId: Int, sourceType: String, sourceTaskId: String): RootWorkerResult? =
        records[TaskKey(ownerUid, androidUserId, sourceType, sourceTaskId)]?.result

    @Synchronized
    fun onWorkerRestart() {
        records.replaceAll { _, record ->
            val current = record.result
            if (current.state in ACTIVE_STATES) {
                record.copy(
                    result = current.copy(
                        state = RootWorkerTaskState.INTERRUPTED,
                        reasonCode = "WORKER_RESTART_INTERRUPTED",
                    ),
                )
            } else {
                record
            }
        }
    }

    private inline fun update(
        taskKey: TaskKey,
        workerTaskId: String,
        taskGeneration: Long,
        transform: (RootWorkerResult) -> RootWorkerResult?,
    ): RootWorkerResult? {
        val record = records[taskKey] ?: return null
        val current = record.result
        if (current.workerTaskId != workerTaskId || current.generation != taskGeneration) return null
        val next = transform(current) ?: return null
        records[taskKey] = record.copy(result = next)
        return next
    }

    private data class Record(
        val payloadDigest: String,
        val result: RootWorkerResult,
    )

    private data class TaskKey(
        val ownerUid: Int,
        val androidUserId: Int,
        val sourceType: String,
        val sourceTaskId: String,
    )

    private fun ByteArray.digest(): String = MessageDigest.getInstance("SHA-256")
        .digest(this)
        .joinToString("") { byte -> "%02x".format(byte) }

    private companion object {
        val ACTIVE_STATES = setOf(
            RootWorkerTaskState.ACCEPTED,
            RootWorkerTaskState.RUNNING,
            RootWorkerTaskState.CANCEL_REQUESTED,
        )
    }
}
