/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.ui.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.xiaole.app.R
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.agent.memory.core.MemoryTokenizer
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.CharacterRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import ai.xiaole.app.data.repository.memory.MemoryPersonRepository
import ai.xiaole.app.data.repository.memory.MemorySummaryRepository
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.PersonAnniversaryUi
import ai.xiaole.app.ui.model.PersonFactUi
import ai.xiaole.app.ui.model.PersonProfileUi
import ai.xiaole.app.ui.model.PersonSummaryUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 「她记得的人」详情页：按当前会话角色展示全部事实与阶段总结。 */
internal class CompanionPersonMemoryStore(
    context: Context,
    private val scope: CoroutineScope,
    private val currentConversationId: () -> String? = { null },
) {
    private val appContext = context.applicationContext

    var state by mutableStateOf(CompanionPersonMemoryUiState())
        private set

    fun refresh() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val owner = resolveOwner()
                val facts = MemoryRepository.get(appContext)
                    .activeAtoms(owner.key)
                    .sortedWith(
                        compareByDescending<ai.xiaole.app.agent.memory.core.MemoryAtom> { it.pinned }
                            .thenByDescending { it.importance }
                            .thenByDescending { it.updatedAt },
                    )
                    .take(MAX_FACTS)
                val summaries = MemorySummaryRepository.get(appContext)
                    .recentSummaries(owner.key, MAX_SUMMARIES)
                val anniversaries = CompanionRelationshipRepository.get(appContext)
                    .anniversaries(owner.key)
                val people = MemoryPersonRepository.get(appContext).people(owner.key)
                Loaded(owner.label, facts, summaries, anniversaries, people)
            }.fold(
                onSuccess = { loaded ->
                    withContext(Dispatchers.Main) {
                        state = CompanionPersonMemoryUiState(
                            isLoading = false,
                            ownerLabel = loaded.label,
                            facts = loaded.facts.map { atom ->
                                PersonFactUi(
                                    atomId = atom.atomId,
                                    revision = atom.revision,
                                    text = atom.representation,
                                    pinned = atom.pinned,
                                    kind = atom.memoryKind,
                                    dimension = atom.dimension,
                                )
                            },
                            summaries = loaded.summaries.map {
                                PersonSummaryUi(
                                    summaryId = it.summaryId,
                                    content = it.content,
                                    state = it.state,
                                    windowEnd = it.windowEnd,
                                )
                            },
                            anniversaries = loaded.anniversaries.map {
                                PersonAnniversaryUi(it.label, it.month, it.day)
                            },
                            people = loaded.people.map {
                                PersonProfileUi(
                                    userId = it.userId,
                                    displayName = it.displayName,
                                    relationLabel = it.relationLabel,
                                    weight = it.weight,
                                )
                            },
                        )
                    }
                },
                onFailure = { failure ->
                    AndroidAgentLogger.warnThrottled("person_memory_load_failed") {
                        "Person memory load failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        state = state.copy(
                            isLoading = false,
                            notice = appContext.getString(R.string.person_memory_load_failed),
                        )
                    }
                },
            )
        }
    }

    fun forget(atomId: String, revision: Int) {
        scope.launch(Dispatchers.IO) {
            val forgotten = runCatching {
                val owner = resolveOwner()
                MemoryRepository.get(appContext)
                    .forget(owner.key, atomId, revision)
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                state = state.copy(
                    notice = appContext.getString(
                        if (forgotten) R.string.memory_fact_forgotten
                        else R.string.memory_fact_forget_failed,
                    ),
                )
            }
            if (forgotten) refresh()
        }
    }

    fun updateRecallQuery(value: String) {
        state = state.copy(recallQuery = value.take(200), notice = null)
    }

    fun runRecall() {
        val query = state.recallQuery.trim()
        if (query.isEmpty() || state.isTestingRecall) return
        state = state.copy(isTestingRecall = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val results = runCatching {
                val owner = resolveOwner()
                val expression = MemoryTokenizer.queryExpression(query)
                if (expression.isBlank()) emptyList() else {
                    MemoryRepository.get(appContext)
                        .searchCandidates(owner.key, expression, limit = 10)
                        .map { candidate ->
                            val score = String.format(java.util.Locale.ROOT, "%.2f", candidate.keywordScore)
                            "$score · ${candidate.atom.representation}"
                        }
                }
            }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                state = state.copy(
                    isTestingRecall = false,
                    recallResults = results,
                )
            }
        }
    }

    fun mergePerson(userId: String) {
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val owner = resolveOwner()
                MemoryPersonRepository.get(appContext)
                    .merge(owner.key, sourceUserId = userId, targetUserId = "local")
            }
            withContext(Dispatchers.Main) {
                state = state.copy(
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.person_memory_merged
                        else R.string.person_memory_merge_failed,
                    ),
                )
            }
            if (result.isSuccess) refresh()
        }
    }

    fun dismissNotice() {
        state = state.copy(notice = null)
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
        val facts: List<ai.xiaole.app.agent.memory.core.MemoryAtom>,
        val summaries: List<ai.xiaole.app.data.db.memory.MemorySummaryEntity>,
        val anniversaries: List<ai.xiaole.app.data.repository.companion.CompanionAnniversary>,
        val people: List<ai.xiaole.app.agent.memory.people.MemoryPerson>,
    )

    companion object {
        private const val MAX_FACTS = 200
        private const val MAX_SUMMARIES = 20
    }
}
