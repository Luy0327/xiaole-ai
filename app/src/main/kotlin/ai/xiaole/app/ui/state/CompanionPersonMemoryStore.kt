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
import ai.xiaole.app.agent.memory.core.MemoryAtom
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.agent.memory.core.MemoryRecallService
import ai.xiaole.app.agent.memory.core.MemoryVectorRetriever
import ai.xiaole.app.agent.memory.people.MemoryWeightCalculator
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.CharacterRepository
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import ai.xiaole.app.data.repository.memory.MemoryPersonRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import ai.xiaole.app.data.repository.memory.CompanionMemoryPolicyRepository
import ai.xiaole.app.data.repository.memory.MemorySummaryRepository
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.PersonAnniversaryUi
import ai.xiaole.app.ui.model.PersonCardUi
import ai.xiaole.app.ui.model.PersonFactUi
import ai.xiaole.app.ui.model.PersonProfileUi
import ai.xiaole.app.ui.model.PersonSortUi
import ai.xiaole.app.ui.model.PersonSummaryUi
import ai.xiaole.app.ui.model.RecallHitUi
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 「她记得的人」：人物卡网格 + 单人抽屉，召回测试走真实召回链。 */
internal class CompanionPersonMemoryStore(
    context: Context,
    private val scope: CoroutineScope,
    private val currentConversationId: () -> String? = { null },
) {
    private val appContext = context.applicationContext

    var state by mutableStateOf(CompanionPersonMemoryUiState())
        private set

    /**
     * 从记忆页进入时沿用记忆页选中的归属；为 null 时按当前会话推断（陪伴总览入口）。
     * 归属变化时清空旧归属的人物、事实与召回结果，不把上一归属的内容留作占位。
     */
    private var scopeOverride: ai.xiaole.app.ui.model.MemoryScopeUi? = null

    fun openWithScope(scope: ai.xiaole.app.ui.model.MemoryScopeUi?) {
        if (scope == scopeOverride) return
        scopeOverride = scope
        state = CompanionPersonMemoryUiState(isLoading = true)
    }

    fun refresh() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val owner = resolveOwner()
                val repository = MemoryRepository.get(appContext)
                val atoms = repository.activeAtoms(owner.key)
                val peopleRepository = MemoryPersonRepository.get(appContext)
                // 有事实却没有任何人物行时补一张默认卡，并把分量按事实自动算一次；
                // 一旦用户手动改过，后续刷新不再覆盖。
                if (atoms.isNotEmpty() && peopleRepository.people(owner.key).isEmpty()) {
                    peopleRepository.ensureDefault(owner.key)
                    peopleRepository.refreshWeight(owner.key)
                }
                val people = peopleRepository.people(owner.key)
                val summaries = MemorySummaryRepository.get(appContext)
                    .recentSummaries(owner.key, MAX_SUMMARIES)
                val anniversaries = CompanionRelationshipRepository.get(appContext)
                    .anniversaries(owner.key)
                Loaded(owner.label, atoms, people, summaries, anniversaries)
            }.fold(
                onSuccess = { loaded ->
                    withContext(Dispatchers.Main) {
                        val cards = loaded.people
                            .map { person ->
                                PersonCardUi(
                                    userId = person.userId,
                                    displayName = person.displayName,
                                    addressName = person.addressName,
                                    relationLabel = person.relationLabel,
                                    note = person.note,
                                    weight = person.weight.coerceIn(0, 100),
                                    // 显示档位统一由分量算出，历史行里存过旧档位也不影响展示。
                                    band = MemoryWeightCalculator.band(person.weight),
                                    weightSource = person.weightSource,
                                    memoryCount = memoryCount(person.userId, person.displayName, person.addressName, loaded.atoms),
                                    updatedAt = person.updatedAt,
                                )
                            }
                        val selected = state.selectedUserId
                            ?.takeIf { id -> cards.any { it.userId == id } }
                        state = state.copy(
                            isLoading = false,
                            ownerLabel = loaded.label,
                            facts = loaded.atoms
                                .sortedWith(
                                    compareByDescending<MemoryAtom> { it.pinned }
                                        .thenByDescending { it.importance }
                                        .thenByDescending { it.updatedAt },
                                )
                                .take(MAX_FACTS)
                                .map { atom ->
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
                            personCards = cards,
                            selectedUserId = selected,
                            isSavingPerson = false,
                            isResettingWeight = false,
                            isRemovingCard = false,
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

    fun updateQuery(value: String) {
        state = state.copy(query = value.take(80))
    }

    fun setSort(sort: PersonSortUi) {
        state = state.copy(sort = sort)
    }

    fun selectPerson(userId: String) {
        val card = state.personCards.firstOrNull { it.userId == userId } ?: return
        state = state.copy(
            selectedUserId = userId,
            draftName = card.displayName,
            draftAddress = card.addressName,
            draftRelation = card.relationLabel,
            draftNote = card.note,
            draftWeight = card.weight,
            notice = null,
        )
    }

    fun closePerson() {
        state = state.copy(selectedUserId = null, notice = null)
    }

    fun updateDraftName(value: String) {
        state = state.copy(draftName = value.take(100))
    }

    fun updateDraftAddress(value: String) {
        state = state.copy(draftAddress = value.take(100))
    }

    fun updateDraftRelation(value: String) {
        state = state.copy(draftRelation = value.take(240))
    }

    fun updateDraftNote(value: String) {
        state = state.copy(draftNote = value.take(2_000))
    }

    fun updateDraftWeight(value: Int) {
        state = state.copy(draftWeight = value.coerceIn(0, 100))
    }

    fun savePerson() {
        val userId = state.selectedUserId ?: return
        if (state.isSavingPerson) return
        val card = state.personCards.firstOrNull { it.userId == userId } ?: return
        val name = state.draftName.trim()
        val address = state.draftAddress.trim()
        val relation = state.draftRelation.trim()
        val note = state.draftNote.trim()
        val weight = state.draftWeight.coerceIn(0, 100)
        // 只有分量真的被改过才标记 manual；改称呼不该冻结自动分量。
        val weightSource = if (weight != card.weight) "manual" else card.weightSource
        state = state.copy(isSavingPerson = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val owner = resolveOwner()
                val repository = MemoryPersonRepository.get(appContext)
                val current = repository.get(owner.key, userId) ?: repository.ensureDefault(owner.key, userId)
                repository.upsert(
                    current.copy(
                        displayName = name,
                        addressName = address,
                        relationLabel = relation,
                        note = note,
                        weight = weight,
                        weightBand = MemoryWeightCalculator.band(weight),
                        weightSource = weightSource,
                    ),
                )
            }
            withContext(Dispatchers.Main) {
                state = state.copy(
                    isSavingPerson = false,
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.person_memory_saved
                        else R.string.person_memory_save_failed,
                    ),
                )
            }
            if (result.isSuccess) refresh()
        }
    }

    fun returnWeightToAuto() {
        val userId = state.selectedUserId ?: return
        if (state.isResettingWeight) return
        state = state.copy(isResettingWeight = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val owner = resolveOwner()
                MemoryPersonRepository.get(appContext).returnWeightToAuto(owner.key, userId)
            }
            withContext(Dispatchers.Main) {
                state = state.copy(
                    isResettingWeight = false,
                    draftWeight = result.getOrNull()?.weight?.coerceIn(0, 100) ?: state.draftWeight,
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.person_memory_weight_reset
                        else R.string.person_memory_weight_reset_failed,
                    ),
                )
            }
            if (result.isSuccess) refresh()
        }
    }

    fun removeCard() {
        val userId = state.selectedUserId ?: return
        if (userId == "local" || state.isRemovingCard) return
        state = state.copy(isRemovingCard = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val removed = runCatching {
                val owner = resolveOwner()
                MemoryPersonRepository.get(appContext).remove(owner.key, userId)
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                state = state.copy(
                    isRemovingCard = false,
                    selectedUserId = if (removed) null else state.selectedUserId,
                    notice = appContext.getString(
                        if (removed) R.string.person_memory_remove_card_done
                        else R.string.person_memory_remove_card_failed,
                    ),
                )
            }
            if (removed) refresh()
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

    /**
     * 召回测试：有会话时走 `MemoryRecallService`（FTS + 向量 + 打分 + MMR），
     * 没有会话归属时退化为纯向量近似，并在提示里说明只跑到一半。
     */
    fun runRecall() {
        val query = state.recallQuery.trim()
        if (query.isEmpty() || state.isTestingRecall) return
        state = state.copy(isTestingRecall = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val conversationId = currentConversationId()
            val outcome = runCatching {
                val owner = resolveOwner()
                if (!conversationId.isNullOrBlank()) {
                    val repository = MemoryRepository.get(appContext)
                    val sources = MemorySourceRepository.get(appContext)
                    val policy = CompanionMemoryPolicyRepository(appContext)
                    val result = MemoryRecallService(
                        repository = repository,
                        sources = sources,
                        localEmbeddingSearch = ai.xiaole.app.data.repository.memory.MemoryEmbeddingModelRepository.get(appContext),
                        routingEnabled = policy::isLayeredRecallEnabled,
                        beforeRecall = { recallOwner -> policy.maintain(recallOwner, sources, repository) },
                    ).recall(
                        conversationId = conversationId,
                        owner = owner.key,
                        query = query,
                        contextItems = MAX_RECALL_ITEMS,
                    )
                    RecallOutcome(
                        hits = (result.core + result.relevant)
                            .distinctBy { it.atomId }
                            .map { hit ->
                                RecallHitUi(
                                    score = formatScore(hit.score),
                                    text = hit.text,
                                    kind = hit.kind,
                                    fromVector = false,
                                )
                            },
                        partial = false,
                    )
                } else {
                    val atoms = MemoryRepository.get(appContext).activeAtoms(owner.key)
                    RecallOutcome(
                        hits = MemoryVectorRetriever.search(query, atoms, limit = MAX_RECALL_ITEMS)
                            .map { (atom, cosine) ->
                                RecallHitUi(
                                    score = formatScore(cosine),
                                    text = atom.representation,
                                    kind = atom.memoryKind,
                                    fromVector = true,
                                )
                            },
                        partial = true,
                    )
                }
            }
            withContext(Dispatchers.Main) {
                state = outcome.fold(
                    onSuccess = { value ->
                        state.copy(
                            isTestingRecall = false,
                            recallResults = value.hits,
                            notice = if (value.partial) {
                                appContext.getString(R.string.person_memory_recall_needs_conversation)
                            } else {
                                null
                            },
                        )
                    },
                    onFailure = { failure ->
                        AndroidAgentLogger.warnThrottled("person_memory_recall_failed") {
                            "Person memory recall test failed: type=${failure.safeLogType()}"
                        }
                        state.copy(
                            isTestingRecall = false,
                            notice = appContext.getString(R.string.person_memory_load_failed),
                        )
                    },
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

    private fun memoryCount(
        userId: String,
        displayName: String,
        addressName: String,
        atoms: List<MemoryAtom>,
    ): Int {
        // 本机唯一用户（local）的事实全部属于 TA；其它人物按称呼匹配相关记忆条数。
        if (userId == "local") return atoms.size
        val tokens = listOf(displayName, addressName).filter { it.length >= 2 }
        if (tokens.isEmpty()) return 0
        return atoms.count { atom ->
            tokens.any { token -> atom.representation.contains(token, ignoreCase = true) }
        }
    }

    private fun formatScore(score: Double): String =
        String.format(Locale.ROOT, "%.2f", score)

    private suspend fun resolveOwner(): OwnerLabel {
        scopeOverride?.let { selected ->
            val characterId = selected.characterId
                ?: return OwnerLabel(MemoryOwnerKey.Assistant, appContext.getString(R.string.companion_life_default_role))
            val name = selected.characterName?.takeIf { it.isNotBlank() }
                ?: runCatching { CharacterRepository.get(characterId)?.card?.name }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: appContext.getString(R.string.companion_life_unknown_role)
            return OwnerLabel(MemoryOwnerKey.character(characterId), name)
        }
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
    private data class RecallOutcome(val hits: List<RecallHitUi>, val partial: Boolean)
    private data class Loaded(
        val label: String,
        val atoms: List<MemoryAtom>,
        val people: List<ai.xiaole.app.agent.memory.people.MemoryPerson>,
        val summaries: List<ai.xiaole.app.data.db.memory.MemorySummaryEntity>,
        val anniversaries: List<ai.xiaole.app.data.repository.companion.CompanionAnniversary>,
    )

    companion object {
        private const val MAX_FACTS = 200
        private const val MAX_SUMMARIES = 20
        private const val MAX_RECALL_ITEMS = 10
    }
}
