package ai.xiaole.app.agent.terminal.linux

import android.content.Context
import ai.xiaole.app.agent.runtime.AgentExecutionService
import java.io.File
import java.util.Properties
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class EnvironmentInstallTask(
    val id: String, val root: String, val component: String, val stage: String,
    val detail: String = "", val running: Boolean = true,
)

/** One application-owned operation. No UI coroutine or Activity is held by the service. */
internal class EnvironmentInstallCoordinator(
    private val record: File,
    private val acquire: (String, () -> Unit) -> Boolean,
    private val release: (String) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val current = MutableStateFlow<EnvironmentInstallTask?>(null)
    val task = current.asStateFlow()
    private var job: Job? = null

    init {
        scope.launch {
            val prior = runCatching { Properties().apply { record.inputStream().use { load(it) } } }.getOrNull()
            if (prior != null) synchronized(this@EnvironmentInstallCoordinator) {
                if (current.value == null) {
                    val stage = if (prior.getProperty("running") == "true") "INTERRUPTED" else prior.getProperty("stage", "UNKNOWN")
                    current.value = EnvironmentInstallTask(prior.getProperty("id", ""), prior.getProperty("root", ""),
                        prior.getProperty("component", ""), stage, running = false)
                }
            }
        }
    }

    private fun save(value: EnvironmentInstallTask) {
        record.writeProperties(Properties().apply {
            setProperty("id", value.id)
            setProperty("root", value.root)
            setProperty("component", value.component)
            setProperty("stage", value.stage)
            setProperty("running", value.running.toString())
        })
    }

    @Synchronized fun submit(root: String, component: String, action: suspend ((String) -> Unit) -> String): String {
        current.value?.takeIf { it.running }?.let { return it.id }
        val id = "environment:${UUID.randomUUID()}"
        val queued = EnvironmentInstallTask(id, root, component, "QUEUED")
        current.value = queued
        val operation = scope.launch(start = CoroutineStart.LAZY) {
            var done = queued.copy(stage = "INTERRUPTED", running = false)
            try {
                val active = queued.copy(stage = "RUNNING")
                save(active)
                current.value = active
                val detail = action { summary -> current.value = active.copy(detail = summary) }
                ensureActive()
                done = done.copy(stage = "SUCCEEDED", detail = detail)
            } catch (e: CancellationException) {
                done = done.copy(stage = "CANCELLED")
                throw e
            } catch (e: Exception) {
                val code = e.message?.takeIf { it.matches(Regex("[A-Z_0-9]{1,64}")) } ?: e.javaClass.simpleName
                done = done.copy(stage = "FAILED", detail = code)
            } finally {
                runCatching { save(done) }
                current.value = done
            }
        }
        job = operation
        if (!acquire(id) { operation.cancel() }) {
            operation.cancel()
            current.value = queued.copy(stage = "FAILED", detail = "FOREGROUND_UNAVAILABLE", running = false)
            return id
        }
        operation.invokeOnCompletion {
            current.compareAndSet(queued, queued.copy(stage = "CANCELLED", running = false))
            release(id)
        }
        operation.start()
        return id
    }

    @Synchronized fun cancel(id: String) {
        if (current.value?.id == id) job?.cancel()
    }

    companion object {
        private var instance: EnvironmentInstallCoordinator? = null
        @Synchronized fun get(context: Context): EnvironmentInstallCoordinator {
            val app = context.applicationContext
            return instance ?: EnvironmentInstallCoordinator(File(app.filesDir, "environment-state/task"),
                { id, stop -> AgentExecutionService.acquire(app, id, onStop = stop) },
                { AgentExecutionService.release(it) }).also { instance = it }
        }
    }
}
