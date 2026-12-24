package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.util.AtomicFile
import io.github.luy.xiaoleai.agent.evolution.MemoryRankingPolicy
import io.github.luy.xiaoleai.agent.evolution.MemoryRecallExperiment
import io.github.luy.xiaoleai.agent.evolution.MemoryRecallReport
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.safeLogType
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class EvolutionLabState(
    /** 当前线上使用的记忆召回排序。 */
    val policy: MemoryRankingPolicy = MemoryRankingPolicy.BASELINE,
    val report: MemoryRecallReport? = null,
    val isRunning: Boolean = false,
    val error: String? = null,
)

/**
 * 进化实验室的持久状态：当前采用的排序策略与最近一次对照实验报告。
 * 只有用户确认（adoptCandidate）后才替换线上策略，restoreBaseline 随时可回退。
 */
internal object EvolutionLabRepository {
    private const val FILE_NAME = "evolution_lab.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val lock = Any()
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var loaded = false
    private val mutableState = MutableStateFlow(EvolutionLabState())
    val state: StateFlow<EvolutionLabState> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            val ctx = context.applicationContext
            appContext = ctx
            if (loaded) return
            loaded = true
            mutableState.value = readLocked(ctx).copy(isRunning = false)
        }
    }

    fun runExperiment(now: Long = System.currentTimeMillis()): MemoryRecallReport? {
        synchronized(lock) {
            if (mutableState.value.isRunning) return null
            val running = mutableState.value.copy(isRunning = true, error = null)
            mutableState.value = running
            persistLocked(running)
        }
        return runCatching { MemoryRecallExperiment.run(now) }
            .onSuccess { report ->
                update { it.copy(report = report, isRunning = false, error = null) }
            }
            .onFailure { failure ->
                update {
                    it.copy(
                        isRunning = false,
                        error = failure.localizedMessage?.takeIf(String::isNotBlank) ?: failure.javaClass.simpleName,
                    )
                }
            }
            .getOrNull()
    }

    /** 仅当最近一次报告表明候选版通过全部样例且基线未全部通过时才允许采用。 */
    fun adoptCandidate(): Boolean {
        if (mutableState.value.report?.candidateBetter != true) return false
        update { it.copy(policy = MemoryRankingPolicy.CANDIDATE) }
        return true
    }

    fun restoreBaseline() {
        update { it.copy(policy = MemoryRankingPolicy.BASELINE) }
    }

    private fun update(transform: (EvolutionLabState) -> EvolutionLabState) {
        synchronized(lock) {
            val next = transform(mutableState.value)
            if (next == mutableState.value) return
            mutableState.value = next
            persistLocked(next)
        }
    }

    private fun readLocked(context: Context): EvolutionLabState {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return EvolutionLabState()
        return runCatching {
            json.decodeFromString<EvolutionLabState>(AtomicFile(file).readFully().toString(Charsets.UTF_8))
        }.getOrElse { failure ->
            AndroidAgentLogger.warnThrottled("evolution_lab_read_failed") {
                "Evolution lab state unreadable: type=${failure.safeLogType()}"
            }
            EvolutionLabState()
        }
    }

    private fun persistLocked(state: EvolutionLabState) {
        val context = appContext ?: return
        runCatching {
            val bytes = json.encodeToString(state).toByteArray(Charsets.UTF_8)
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
            AndroidAgentLogger.warnThrottled("evolution_lab_write_failed") {
                "Evolution lab state could not be saved: type=${failure.safeLogType()}"
            }
        }
    }
}
