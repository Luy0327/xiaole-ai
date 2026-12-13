package ai.xiaole.app.agent.terminal.linux

import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class EnvironmentInstallBusyException : IllegalStateException("Another managed environment install is already active")

internal class EnvironmentInstallCoordinator(
    private val store: EnvironmentInstallRecordStore,
    private val applicationScope: CoroutineScope,
    private val acquireLease: (id: String, label: String, onStop: () -> Unit) -> Boolean,
    private val releaseLease: (id: String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val progressPersistIntervalMillis: Long = DEFAULT_PROGRESS_PERSIST_INTERVAL_MILLIS,
    private val retainedTaskLimit: Int = DEFAULT_RETAINED_TASK_LIMIT,
    private val recoverActivation: (suspend (EnvironmentInstallRequest) -> EnvironmentInstallCompletion)? = null,
) {
    private val lock = Any()
    private val runningJobs = mutableMapOf<String, Job>()
    private val lastPersistedProgressAt = mutableMapOf<String, Long>()
    private val mutableTasks = MutableStateFlow(reconcileAfterRestart(store.read()))
    val tasks: StateFlow<List<EnvironmentInstallTask>> = mutableTasks.asStateFlow()

    init {
        require(progressPersistIntervalMillis >= 0)
        require(retainedTaskLimit > 0)
        store.write(mutableTasks.value)
        mutableTasks.value.filter { it.state in EnvironmentInstallState.activeStates }.forEach { task ->
            val job = applicationScope.launch(start = CoroutineStart.LAZY) { recoverTask(task) }
            synchronized(lock) { runningJobs[task.id] = job }
            job.invokeOnCompletion { synchronized(lock) { runningJobs.remove(task.id) } }
            job.start()
        }
    }

    private suspend fun recoverTask(task: EnvironmentInstallTask) {
        var acquired = false
        try {
            acquired = acquireLease(task.id, task.label) {
                synchronized(lock) { runningJobs[task.id] }?.cancel(CancellationException(CANCELLED_BY_USER))
            }
            if (!acquired) {
                updateTerminal(task.id, EnvironmentInstallState.INTERRUPTED, FOREGROUND_UNAVAILABLE, "Activation recovery requires foreground execution")
                return
            }
            val result = requireNotNull(recoverActivation)(task.request)
            updateTerminal(task.id, EnvironmentInstallState.INTERRUPTED, result.reasonCode ?: PROCESS_INTERRUPTED, result.summary)
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) {
                updateTerminal(task.id, EnvironmentInstallState.INTERRUPTED, PROCESS_INTERRUPTED, "Activation recovery was interrupted")
            }
        } catch (_: Exception) {
            updateTerminal(task.id, EnvironmentInstallState.INTERRUPTED, ManagedComponentActivation.RECOVERY_FAILED, "Activation recovery failed")
        } finally {
            if (acquired) releaseLease(task.id)
        }
    }

    fun submit(
        request: EnvironmentInstallRequest,
        label: String,
        execute: suspend (EnvironmentInstallRequest, EnvironmentInstallProgressReporter) -> EnvironmentInstallCompletion,
    ): String {
        require(request.componentId.isNotBlank())
        require(label.isNotBlank())
        synchronized(lock) {
            val active = mutableTasks.value.firstOrNull { it.state in EnvironmentInstallState.activeStates }
            if (active != null) {
                if (active.request == request) return active.id
                throw EnvironmentInstallBusyException()
            }
            val existing = mutableTasks.value.firstOrNull { it.request == request && it.state == EnvironmentInstallState.SUCCEEDED }
            if (existing != null && request.operation == EnvironmentInstallOperation.INSTALL) return existing.id

            val now = clock()
            val task = EnvironmentInstallTask(
                id = "envinstall_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                request = request,
                label = label.take(MAX_LABEL_CHARS),
                state = EnvironmentInstallState.QUEUED,
                progressBytes = 0,
                totalBytes = null,
                reasonCode = null,
                summary = null,
                startedAt = now,
                updatedAt = now,
            )
            publish(task)
            lastPersistedProgressAt[task.id] = now
            lateinit var job: Job
            job = applicationScope.launch(start = CoroutineStart.LAZY) {
                runTask(task, execute)
            }
            runningJobs[task.id] = job
            job.invokeOnCompletion { synchronized(lock) { runningJobs.remove(task.id) } }
            job.start()
            return task.id
        }
    }

    fun cancel(taskId: String): Boolean {
        val job = synchronized(lock) { runningJobs[taskId] } ?: return false
        if (!job.isActive) return false
        job.cancel(CancellationException(CANCELLED_BY_USER))
        return true
    }

    fun task(taskId: String): EnvironmentInstallTask? =
        synchronized(lock) { mutableTasks.value.firstOrNull { it.id == taskId } }

    private suspend fun runTask(
        task: EnvironmentInstallTask,
        execute: suspend (EnvironmentInstallRequest, EnvironmentInstallProgressReporter) -> EnvironmentInstallCompletion,
    ) {
        var leaseAcquired = false
        try {
            val acquired = acquireLease(task.id, task.label) {
                synchronized(lock) { runningJobs[task.id] }?.cancel(CancellationException(CANCELLED_BY_USER))
            }
            if (!acquired) {
                updateTerminal(task.id, EnvironmentInstallState.FAILED, FOREGROUND_UNAVAILABLE, "Foreground execution unavailable")
                return
            }
            leaseAcquired = true
            currentCoroutineContext().ensureActive()
            updateTask(task.id) { it.copy(state = EnvironmentInstallState.CHECKING, updatedAt = clock()) }
            val reporter = EnvironmentInstallProgressReporter { state, progressBytes, totalBytes ->
                updateProgress(task.id, state, progressBytes, totalBytes)
            }
            val result = execute(task.request, reporter)
            updateTerminal(
                task.id,
                if (result.success) EnvironmentInstallState.SUCCEEDED else EnvironmentInstallState.FAILED,
                if (result.success) result.reasonCode else result.reasonCode ?: INSTALL_FAILED,
                result.summary,
            )
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) {
                updateTerminal(task.id, EnvironmentInstallState.CANCELLED, CANCELLED_BY_USER, "Installation cancelled")
            }
        } catch (failure: Exception) {
            updateTerminal(
                task.id,
                EnvironmentInstallState.FAILED,
                failure.safeReasonCode(),
                "Installation failed (${failure.javaClass.simpleName})",
            )
        } finally {
            if (leaseAcquired) releaseLease(task.id)
        }
    }

    private fun updateProgress(taskId: String, state: EnvironmentInstallState, progressBytes: Long, totalBytes: Long?) {
        require(state in EnvironmentInstallState.activeStates)
        require(progressBytes >= 0)
        require(totalBytes == null || totalBytes >= 0)
        synchronized(lock) {
            val now = clock()
            val existing = mutableTasks.value.firstOrNull { it.id == taskId } ?: return
            val updated = existing.copy(
                state = state,
                progressBytes = progressBytes,
                totalBytes = totalBytes,
                updatedAt = now,
            )
            mutableTasks.value = mutableTasks.value.map { if (it.id == taskId) updated else it }
            val priorPersist = lastPersistedProgressAt[taskId] ?: Long.MIN_VALUE
            if (state != existing.state || priorPersist == Long.MIN_VALUE || now - priorPersist >= progressPersistIntervalMillis) {
                store.write(mutableTasks.value)
                lastPersistedProgressAt[taskId] = now
            }
        }
    }

    private fun updateTerminal(taskId: String, state: EnvironmentInstallState, reasonCode: String?, summary: String?) {
        require(state.isTerminal)
        updateTask(taskId) {
            it.copy(
                state = state,
                reasonCode = reasonCode,
                summary = summary?.take(MAX_SUMMARY_CHARS),
                updatedAt = clock(),
            )
        }
    }

    private fun updateTask(taskId: String, transform: (EnvironmentInstallTask) -> EnvironmentInstallTask) {
        synchronized(lock) {
            val current = mutableTasks.value
            val index = current.indexOfFirst { it.id == taskId }
            if (index < 0) return
            val replacement = transform(current[index])
            val updated = current.toMutableList().also { it[index] = replacement }
            mutableTasks.value = trimHistory(updated)
            store.write(mutableTasks.value)
        }
    }

    private fun publish(task: EnvironmentInstallTask) {
        val updated = trimHistory(mutableTasks.value + task)
        mutableTasks.value = updated
        store.write(updated)
    }

    private fun trimHistory(tasks: List<EnvironmentInstallTask>): List<EnvironmentInstallTask> {
        if (tasks.size <= retainedTaskLimit) return tasks
        val active = tasks.filter { it.state in EnvironmentInstallState.activeStates }
        val terminal = tasks.filter { it.state.isTerminal }.takeLast((retainedTaskLimit - active.size).coerceAtLeast(0))
        return (terminal + active).sortedBy { it.startedAt }
    }

    private fun reconcileAfterRestart(tasks: List<EnvironmentInstallTask>): List<EnvironmentInstallTask> =
        tasks.map { task ->
            if (recoverActivation != null && task.state in setOf(EnvironmentInstallState.ACTIVATING, EnvironmentInstallState.VERIFYING)) {
                task
            } else if (task.state in EnvironmentInstallState.activeStates) {
                task.copy(
                    state = EnvironmentInstallState.INTERRUPTED,
                    reasonCode = PROCESS_INTERRUPTED,
                    summary = "Installation was interrupted when the app process ended",
                    updatedAt = clock(),
                )
            } else {
                task
            }
        }.takeLast(retainedTaskLimit)

    private fun Exception.safeReasonCode(): String = when (this) {
        is java.io.IOException -> INSTALL_IO_FAILED
        is SecurityException -> PERMISSION_DENIED
        else -> INSTALL_FAILED
    }

    companion object {
        const val FOREGROUND_UNAVAILABLE = "FOREGROUND_UNAVAILABLE"
        const val PROCESS_INTERRUPTED = "PROCESS_INTERRUPTED"
        const val CANCELLED_BY_USER = "CANCELLED_BY_USER"
        const val INSTALL_FAILED = "INSTALL_FAILED"
        const val INSTALL_IO_FAILED = "INSTALL_IO_FAILED"
        const val PERMISSION_DENIED = "PERMISSION_DENIED"
        private const val DEFAULT_PROGRESS_PERSIST_INTERVAL_MILLIS = 250L
        private const val DEFAULT_RETAINED_TASK_LIMIT = 60
        private const val MAX_LABEL_CHARS = 120
        private const val MAX_SUMMARY_CHARS = 300
    }
}
