package ai.xiaole.app.data.dsh

import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class DshPluginTaskKind {
    PREPARE_HOST,
    INSTALL,
    REMOVE,
    TOGGLE,
    RESTART,
}

internal enum class DshPluginTaskStatus {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    RESTART_REQUIRED,
}

internal data class DshPluginTask(
    val id: String,
    val kind: DshPluginTaskKind,
    val label: String,
    val status: DshPluginTaskStatus,
    val message: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null,
)

internal class DshPluginTaskQueue(
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val _tasks = MutableStateFlow<List<DshPluginTask>>(emptyList())
    val tasks: StateFlow<List<DshPluginTask>> = _tasks.asStateFlow()

    fun <T> submit(
        kind: DshPluginTaskKind,
        label: String,
        operation: suspend () -> T,
    ): DshTaskHandle<T> {
        val id = UUID.randomUUID().toString()
        val completion = CompletableDeferred<T>()
        update(DshPluginTask(id, kind, label, DshPluginTaskStatus.QUEUED))
        val job = scope.launch(Dispatchers.IO) {
            mutex.withLock {
                update(find(id)?.copy(status = DshPluginTaskStatus.RUNNING))
                runCatching { operation() }
                    .onSuccess { result ->
                        completion.complete(result)
                        update(find(id)?.copy(status = DshPluginTaskStatus.SUCCEEDED, finishedAt = System.currentTimeMillis()))
                    }
                    .onFailure { failure ->
                        completion.completeExceptionally(failure)
                        update(
                            find(id)?.copy(
                                status = DshPluginTaskStatus.FAILED,
                                message = failure.message,
                                finishedAt = System.currentTimeMillis(),
                            ),
                        )
                    }
            }
        }
        return DshTaskHandle(id, completion, job)
    }

    fun markRestartRequired(id: String, message: String) {
        update(
            find(id)?.copy(
                status = DshPluginTaskStatus.RESTART_REQUIRED,
                message = message,
                finishedAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun find(id: String): DshPluginTask? = _tasks.value.firstOrNull { it.id == id }

    private fun update(task: DshPluginTask?) {
        if (task == null) return
        _tasks.value = _tasks.value.filterNot { it.id == task.id } + task
    }
}

internal class DshTaskHandle<T>(
    val id: String,
    private val completion: CompletableDeferred<T>,
    private val job: Job,
) {
    suspend fun await(): T = completion.await()
    fun cancel() = job.cancel()
}
