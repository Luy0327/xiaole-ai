package io.github.luy.xiaoleai.ui.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.memory.AgentMemoryContextBuilder
import io.github.luy.xiaoleai.config.Prefs
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.safeLogType
import io.github.luy.xiaoleai.data.repository.AgentMemoryRepository
import io.github.luy.xiaoleai.data.repository.AgentMemorySource
import io.github.luy.xiaoleai.data.repository.RuntimeConfigRepository
import io.github.luy.xiaoleai.ui.model.AgentMemoryUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 记忆页的读取、编辑与保存状态；与会话和 Agent run 无共享状态。[source] 决定读写全局记忆还是某个分组的组内记忆。 */
internal class AgentMemoryStore(
    context: Context,
    private val scope: CoroutineScope,
    private val source: AgentMemorySource = AgentMemorySource.Global,
) {
    private val appContext = context.applicationContext
    private val autoUpdateWrites = Mutex()

    private var hasLoadedOnce = false

    var memoryState by mutableStateOf(AgentMemoryUiState())
        private set

    fun refreshMemory() {
        if (!hasLoadedOnce || memoryState.loadError != null) {
            memoryState = memoryState.copy(isLoading = true, notice = null, loadError = null)
        }
        scope.launch(Dispatchers.IO) {
            runCatching {
                val snapshot = source.snapshot()
                val enabled = AgentMemoryRepository.isEnabled()
                val contextWindow = RuntimeConfigRepository.currentRuntimeConfig()?.contextWindow
                AgentMemoryUiState(
                    enabled = enabled,
                    isLoading = false,
                    savedContent = snapshot.content,
                    draft = snapshot.content,
                    draftBytes = snapshot.byteSize,
                    coreBudgetChars = AgentMemoryContextBuilder.coreBudgetChars(contextWindow),
                    autoUpdate = source === AgentMemorySource.Global && Prefs.memoryAutoUpdateEnabled(),
                )
            }.fold(
                onSuccess = { loaded ->
                    withContext(Dispatchers.Main) {
                        val keepDraft = hasLoadedOnce && memoryState.hasUnsavedChanges
                        hasLoadedOnce = true
                        memoryState = loaded.copy(
                            draft = if (keepDraft) memoryState.draft else loaded.draft,
                            draftBytes = if (keepDraft) memoryState.draftBytes else loaded.draftBytes,
                            notice = memoryState.notice,
                        )
                    }
                },
                onFailure = { throwable ->
                    AndroidAgentLogger.warnThrottled("agent_memory_ui_load_failed") {
                        "Agent memory UI load failed: type=${throwable.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        memoryState = memoryState.copy(
                            isLoading = false,
                            loadError = throwable.message?.takeIf { it.isNotBlank() }
                                ?: appContext.getString(R.string.state_ui_failed_to_read_memory_please_try_again_later_caeaa6),
                        )
                    }
                },
            )
        }
    }

    fun updateMemoryDraft(content: String) {
        memoryState = memoryState.copy(
            draft = content,
            draftBytes = content.toByteArray(Charsets.UTF_8).size,
            notice = null,
        )
    }

    fun setMemoryEnabled(enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            runCatching { AgentMemoryRepository.setEnabled(enabled) }
                .fold(
                    onSuccess = {
                        withContext(Dispatchers.Main) {
                            memoryState = memoryState.copy(enabled = enabled, notice = null)
                        }
                    },
                    onFailure = { throwable ->
                        AndroidAgentLogger.warnThrottled("agent_memory_toggle_failed") {
                            "Agent memory setting update failed: type=${throwable.safeLogType()}"
                        }
                        withContext(Dispatchers.Main) {
                            memoryState = memoryState.copy(notice = appContext.getString(R.string.state_ui_memory_switch_failed_to_save_83b5d6))
                        }
                    },
                )
        }
    }

    fun setAutoUpdate(enabled: Boolean) {
        if (source !== AgentMemorySource.Global || !memoryState.enabled) return
        scope.launch {
            autoUpdateWrites.withLock {
                val committed = withContext(Dispatchers.IO) {
                    runCatching { Prefs.setMemoryAutoUpdateEnabled(enabled) }.getOrDefault(false)
                }
                memoryState = if (committed) {
                    memoryState.copy(autoUpdate = enabled)
                } else {
                    memoryState.copy(notice = appContext.getString(R.string.state_ui_memory_switch_failed_to_save_83b5d6))
                }
            }
        }
    }

    fun saveMemory() {
        if (!memoryState.canSave) return
        val target = memoryState.draft
        memoryState = memoryState.copy(isSaving = true, notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching { source.replaceAll(target) }
                .fold(
                    onSuccess = { snapshot ->
                        withContext(Dispatchers.Main) {
                            memoryState = memoryState.copy(
                                isSaving = false,
                                savedContent = snapshot.content,
                                draft = if (memoryState.draft == target) {
                                    snapshot.content
                                } else {
                                    memoryState.draft
                                },
                                draftBytes = memoryState.draft.toByteArray(Charsets.UTF_8).size,
                                notice = appContext.getString(R.string.state_ui_memory_saved_a2c61c),
                            )
                        }
                    },
                    onFailure = { throwable ->
                        AndroidAgentLogger.warnThrottled("agent_memory_ui_save_failed") {
                            "Agent memory UI save failed: type=${throwable.safeLogType()}"
                        }
                        withContext(Dispatchers.Main) {
                            memoryState = memoryState.copy(
                                isSaving = false,
                                notice = throwable.message ?: appContext.getString(R.string.state_ui_memory_save_failed_1f501e),
                            )
                        }
                    },
                )
        }
    }

    fun clearMemory() {
        if (memoryState.isSaving) return
        memoryState = memoryState.copy(isSaving = true, notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching { source.replaceAll("") }
                .fold(
                    onSuccess = {
                        withContext(Dispatchers.Main) {
                            memoryState = memoryState.copy(
                                isSaving = false,
                                draft = "",
                                savedContent = "",
                                draftBytes = 0,
                                notice = appContext.getString(R.string.state_ui_memory_cleared_b415bb),
                            )
                        }
                    },
                    onFailure = { throwable ->
                        AndroidAgentLogger.warnThrottled("agent_memory_ui_clear_failed") {
                            "Agent memory UI clear failed: type=${throwable.safeLogType()}"
                        }
                        withContext(Dispatchers.Main) {
                            memoryState = memoryState.copy(
                                isSaving = false,
                                notice = throwable.message ?: appContext.getString(R.string.state_ui_memory_clearing_failed_7f0aba),
                            )
                        }
                    },
                )
        }
    }

    fun dismissMemoryNotice() {
        memoryState = memoryState.copy(notice = null)
    }
}
