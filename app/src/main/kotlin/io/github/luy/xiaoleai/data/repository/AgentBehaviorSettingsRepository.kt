package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.util.AtomicFile
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.safeLogType
import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentBudget
import io.github.luy.xiaoleai.data.model.AgentTaskMode
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** 行为模式与资源模式：用户选择，保存在 filesDir/agent_behavior.json，进入系统提示与界面摘要。 */
internal object AgentBehaviorSettingsRepository {
    private const val FILE_NAME = "agent_behavior.json"
    private val lock = Any()
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var loaded = false
    private val mutableState = MutableStateFlow(AgentBehaviorSettings())
    val state: StateFlow<AgentBehaviorSettings> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            val ctx = context.applicationContext
            appContext = ctx
            if (loaded) return
            loaded = true
            mutableState.value = readLocked(ctx)
        }
    }

    fun setBehaviorMode(mode: AgentBehaviorMode) = update { it.copy(behaviorMode = mode) }

    fun setResourceMode(mode: AgentResourceMode) = update { it.copy(resourceMode = mode) }

    fun setTaskMode(mode: AgentTaskMode) = update {
        it.copy(taskMode = mode)
    }

    fun setBudget(mode: AgentResourceMode, budget: AgentBudget) = update {
        it.copy(budgets = it.budgets + (mode to budget))
    }

    internal fun decode(json: JSONObject): AgentBehaviorSettings {
        val budgets = json.optJSONObject("budgets")
        return AgentBehaviorSettings(
            behaviorMode = AgentBehaviorMode.entries.firstOrNull { it.name == json.optString("behavior") }
                ?: AgentBehaviorMode.ASSISTANT,
            resourceMode = AgentResourceMode.entries.firstOrNull { it.name == json.optString("resource") }
                ?: AgentResourceMode.DAILY,
            taskMode = AgentTaskMode.entries.firstOrNull { it.name == json.optString("taskMode") }
                ?: AgentTaskMode.DEFAULT,
            budgets = AgentResourceMode.entries.associateWith { mode ->
                budgets?.optJSONObject(mode.name)?.let(AgentBudget::fromJson)
                    ?: mode.defaultBudget
            },
        )
    }

    internal fun encode(settings: AgentBehaviorSettings): JSONObject = JSONObject()
        .put("version", 2)
        .put("behavior", settings.behaviorMode.name)
        .put("resource", settings.resourceMode.name)
        .put("taskMode", settings.taskMode.name)
        .put("budgets", JSONObject().apply {
            settings.budgets.forEach { (mode, budget) -> put(mode.name, budget.toJson()) }
        })

    private fun update(transform: (AgentBehaviorSettings) -> AgentBehaviorSettings) {
        synchronized(lock) {
            val next = transform(mutableState.value)
            if (next == mutableState.value) return
            mutableState.value = next
            persistLocked(next)
        }
    }

    private fun readLocked(context: Context): AgentBehaviorSettings {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return AgentBehaviorSettings()
        return runCatching {
            val json = JSONObject(AtomicFile(file).readFully().toString(Charsets.UTF_8))
            decode(json)
        }.getOrElse { failure ->
            AndroidAgentLogger.warnThrottled("agent_behavior_read_failed") {
                "Agent behavior settings unreadable: type=${failure.safeLogType()}"
            }
            AgentBehaviorSettings()
        }
    }

    private fun persistLocked(settings: AgentBehaviorSettings) {
        val context = appContext ?: return
        runCatching {
            val bytes = encode(settings).toString().toByteArray(Charsets.UTF_8)
            val atomic = AtomicFile(File(context.filesDir, FILE_NAME))
            val output = atomic.startWrite()
            try {
                output.write(bytes)
                atomic.finishWrite(output)
            } catch (failure: Throwable) {
                atomic.failWrite(output)
                throw failure
            }
        }.onFailure { failure ->
            AndroidAgentLogger.warnThrottled("agent_behavior_write_failed") {
                "Agent behavior settings could not be saved: type=${failure.safeLogType()}"
            }
        }
    }
}
