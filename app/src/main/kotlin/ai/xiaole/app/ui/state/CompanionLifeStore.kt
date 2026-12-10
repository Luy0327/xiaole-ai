/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.ui.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.xiaole.app.R
import ai.xiaole.app.agent.companion.life.CompanionJournalService
import ai.xiaole.app.agent.companion.life.CompanionLifeService
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.CharacterRepository
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import ai.xiaole.app.ui.model.CompanionLifePlanUi
import ai.xiaole.app.ui.model.CompanionJournalEntryUi
import ai.xiaole.app.ui.model.CompanionLifeUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 陪伴生活页：读取当前角色状态、日程与日记。 */
internal class CompanionLifeStore(
    context: Context,
    private val scope: CoroutineScope,
    private val currentConversationId: () -> String? = { null },
) {
    private val appContext = context.applicationContext

    var lifeState by mutableStateOf(CompanionLifeUiState())
        private set

    fun refresh() {
        if (lifeState.isLoading) lifeState = lifeState.copy(notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val owner = resolveOwner()
                val repository = CompanionLifeRepository.get(appContext)
                val snapshot = CompanionLifeService(repository).ensureToday(owner.key)
                val growth = CompanionGrowthRepository.get(appContext).recent(owner.key, 10)
                val diaryHistory = repository.journals(owner.key, CompanionLifeService.KIND_DIARY, 10)
                val dreamHistory = repository.journals(owner.key, CompanionLifeService.KIND_DREAM, 10)
                Loaded(owner.label, snapshot, growth, diaryHistory, dreamHistory)
            }.fold(
                onSuccess = { loaded ->
                    val snapshot = loaded.snapshot
                    withContext(Dispatchers.Main) {
                        lifeState = lifeState.copy(
                            isLoading = false,
                            ownerLabel = loaded.label,
                            energy = snapshot.state.energy,
                            mood = snapshot.state.mood,
                            fatigue = snapshot.state.fatigue,
                            sleepState = snapshot.state.sleepState,
                            plans = snapshot.plans.map {
                                CompanionLifePlanUi(it.planId, it.title, it.status == "done")
                            },
                            diary = snapshot.diary?.content.orEmpty(),
                            dream = snapshot.dream?.content.orEmpty(),
                            diaryHistory = loaded.diaryHistory.map {
                                CompanionJournalEntryUi(it.journalId, it.content, it.occurredAt)
                            },
                            dreamHistory = loaded.dreamHistory.map {
                                CompanionJournalEntryUi(it.journalId, it.content, it.occurredAt)
                            },
                            growth = loaded.growth.map {
                                "${java.text.SimpleDateFormat("MM-dd", java.util.Locale.getDefault()).format(java.util.Date(it.occurredAt))} · ${it.summary}"
                            },
                            notice = null,
                        )
                    }
                },
                onFailure = { failure ->
                    AndroidAgentLogger.warnThrottled("companion_life_load_failed") {
                        "Companion life load failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        lifeState = lifeState.copy(
                            isLoading = false,
                            notice = appContext.getString(R.string.companion_life_load_failed),
                        )
                    }
                },
            )
        }
    }

    fun togglePlan(planId: String) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val owner = resolveOwner()
                val service = CompanionLifeService(CompanionLifeRepository.get(appContext))
                val snapshot = service.ensureToday(owner.key)
                service.completePlan(owner.key, snapshot.today, planId)
            }.onFailure { failure ->
                AndroidAgentLogger.warnThrottled("companion_life_plan_failed") {
                    "Companion plan update failed: type=${failure.safeLogType()}"
                }
            }
            refresh()
        }
    }

    fun writeJournalNow() {
        if (lifeState.isWritingJournal) return
        lifeState = lifeState.copy(isWritingJournal = true, notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val owner = resolveOwner()
                val repository = CompanionLifeRepository.get(appContext)
                val snapshot = CompanionLifeService(repository).ensureToday(owner.key)
                CompanionJournalService.get(appContext).writeJournal(owner.key, snapshot)
            }.fold(
                onSuccess = { written ->
                    withContext(Dispatchers.Main) {
                        lifeState = lifeState.copy(
                            isWritingJournal = false,
                            notice = appContext.getString(
                                if (written) R.string.companion_life_journal_written
                                else R.string.companion_life_journal_skipped,
                            ),
                        )
                    }
                    refresh()
                },
                onFailure = { failure ->
                    AndroidAgentLogger.warnThrottled("companion_life_journal_failed") {
                        "Companion journal failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        lifeState = lifeState.copy(
                            isWritingJournal = false,
                            notice = appContext.getString(R.string.companion_life_journal_failed),
                        )
                    }
                },
            )
        }
    }

    fun dismissNotice() {
        lifeState = lifeState.copy(notice = null)
    }

    private suspend fun resolveOwner(): OwnerLabel {
        val conversationId = currentConversationId()
        if (conversationId.isNullOrBlank()) {
            return OwnerLabel(MemoryOwnerKey.Assistant, appContext.getString(R.string.companion_life_default_role))
        }
        val roleplayJson = XiaoleDatabase.get(appContext).conversationDao().roleplayJson(conversationId)
        val owner = MemoryOwners.forRoleplayJson(roleplayJson)
        val characterId = owner.value.removePrefix("character:")
        val name = if (owner == MemoryOwnerKey.Assistant) {
            appContext.getString(R.string.companion_life_default_role)
        } else {
            runCatching { CharacterRepository.get(characterId)?.card?.name }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: appContext.getString(R.string.companion_life_unknown_role)
        }
        return OwnerLabel(owner, name)
    }

    private data class OwnerLabel(val key: MemoryOwnerKey, val label: String)
    private data class Loaded(
        val label: String,
        val snapshot: CompanionLifeService.Snapshot,
        val growth: List<ai.xiaole.app.data.repository.companion.CompanionLifeEvent>,
        val diaryHistory: List<ai.xiaole.app.data.repository.companion.CompanionJournal>,
        val dreamHistory: List<ai.xiaole.app.data.repository.companion.CompanionJournal>,
    )
}
