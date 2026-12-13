package ai.xiaole.app.ui.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.xiaole.app.R
import ai.xiaole.app.agent.memory.AgentMemoryContextBuilder
import ai.xiaole.app.agent.memory.core.MemoryEvidence
import ai.xiaole.app.agent.memory.core.MemoryLayer
import ai.xiaole.app.agent.memory.core.MemoryOperation
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryRecallService
import ai.xiaole.app.agent.memory.core.MemorySourceSyncCoordinator
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.repository.AgentMemoryRepository
import ai.xiaole.app.data.repository.AgentMemorySnapshot
import ai.xiaole.app.data.repository.CharacterMemoryRepository
import ai.xiaole.app.data.repository.CharacterRepository
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import ai.xiaole.app.data.repository.memory.MemoryArchiveRepository
import ai.xiaole.app.data.repository.memory.MemoryEmbeddingModelRepository
import ai.xiaole.app.data.repository.memory.MemoryEmbeddingModelStatus
import ai.xiaole.app.data.repository.memory.CompanionMemoryDomain
import ai.xiaole.app.data.repository.memory.CompanionMemoryPolicyRepository
import ai.xiaole.app.data.repository.memory.CompanionMemoryEventBackfillRepository
import ai.xiaole.app.data.repository.memory.MemoryMaintenanceRepository
import ai.xiaole.app.data.repository.memory.MemoryPersonRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import ai.xiaole.app.ui.model.AgentMemoryUiState
import ai.xiaole.app.ui.model.LocalMemoryEmbeddingUiState
import ai.xiaole.app.ui.model.MemoryScopeUi
import ai.xiaole.app.ui.model.MemoryProposalUi
import ai.xiaole.app.ui.model.StructuredFactUi
import ai.xiaole.app.ui.model.MemoryRecallItemUi
import ai.xiaole.app.ui.model.MemoryRecallPreviewUi
import ai.xiaole.app.ui.model.MemoryDomainConsentUi
import ai.xiaole.app.ui.model.MemoryTimelineItemUi
import ai.xiaole.app.ui.model.ExternalMemoryGroupUi
import ai.xiaole.app.ui.model.ExternalMemorySourceUi
import ai.xiaole.app.ui.model.memoryScopeFromRoleplayJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class LoadedMemory(
    val scope: MemoryScopeUi,
    val availableRoleScope: MemoryScopeUi?,
    val documentSnapshot: AgentMemorySnapshot?,
    val enabled: Boolean,
    val coreBudget: Int,
    val facts: List<String>,
    val factItems: List<StructuredFactUi>,
    val timeline: List<MemoryTimelineItemUi>,
    val domainConsents: List<MemoryDomainConsentUi>,
    val remoteReflectEventsEnabled: Boolean,
    val layeredRecallEnabled: Boolean,
    val proposals: List<MemoryProposalUi>,
    val auditInjections: List<String>,
    val auditChanges: List<String>,
    val injectionCount7d: Int,
    val personName: String,
    val personRelation: String,
    val personWeight: Int,
    val personAddress: String,
    val personNote: String,
    val externalGroups: List<ExternalMemoryGroupUi>,
)

internal fun memoryWriteCompletionIsCurrent(startRevision: Int, currentRevision: Int, startConversation: String?, currentConversation: String?) =
    startRevision == currentRevision && startConversation == currentConversation

internal fun memoryWriteAllowed(scope: MemoryScopeUi) = scope.isAssistant

internal fun memorySummaryOwnerMatches(scope: MemoryScopeUi, targetCharacterId: String?): Boolean =
    scope.characterId == targetCharacterId

/** 结构化记忆面板展示的类型；软笔记与经历也要可见，只有纯摘要补充片段不展示。 */
private val MEMORY_FACT_KINDS = setOf("assertion", "fact", "experience", "note")

/** 记忆页的读取、编辑与保存状态；与会话和 Agent run 无共享状态。 */
internal class AgentMemoryStore(
    context: Context,
    private val scope: CoroutineScope,
    private val currentConversationId: () -> String? = { null },
) {
    private val appContext = context.applicationContext
    private val sourceSync = MemorySourceSyncCoordinator(appContext)
    private val embeddingModel = MemoryEmbeddingModelRepository.get(appContext)

    private var hasLoadedOnce = false
    private var lastLoadedScope: MemoryScopeUi? = null
    private var scopeRevision = 0
    private var preferredScope: MemoryScopeUi = MemoryScopeUi.Assistant

    private fun isCurrent(revision: Int, conversationId: String?): Boolean =
        memoryWriteCompletionIsCurrent(revision, scopeRevision, conversationId, currentConversationId())

    var memoryState by mutableStateOf(AgentMemoryUiState())
        private set

    fun refreshMemory() {
        scopeRevision++
        val requestedScope = preferredScope
        val requestedRevision = scopeRevision
        val requestedConversation = currentConversationId()
        if (!hasLoadedOnce) {
            memoryState = memoryState.copy(isLoading = true, notice = null)
        }
        scope.launch(Dispatchers.IO) {
            runCatching {
                val availableRoleScope = currentAvailableRoleScope(requestedConversation)
                val currentScope = when {
                    requestedScope.isAssistant -> MemoryScopeUi.Assistant
                    requestedScope == availableRoleScope -> requestedScope
                    else -> MemoryScopeUi.Assistant
                }
                val documentSnapshot = if (currentScope.isAssistant) AgentMemoryRepository.snapshot() else null
                val enabled = if (currentScope.isAssistant) AgentMemoryRepository.isEnabled() else true
                val contextWindow = RuntimeConfigRepository.currentRuntimeConfig()?.contextWindow
                val owner = currentScope.ownerKey()
                val memoryRepository = MemoryRepository.get(appContext)
                val sourceRepository = MemorySourceRepository.get(appContext)
                val policy = CompanionMemoryPolicyRepository(appContext)
                embeddingModel.refreshStatus()
                policy.maintain(owner, sourceRepository, memoryRepository)
                val domainConsents = CompanionMemoryDomain.userConfigurable.map { domain ->
                    MemoryDomainConsentUi(
                        domain = domain.wireName,
                        enabled = policy.isEventEnabled(owner, domain),
                        retentionDays = domain.retentionDays,
                    )
                }
                val layeredRecallEnabled = policy.isLayeredRecallEnabled(owner)
                val remoteReflectEventsEnabled = policy.isRemoteReflectEventsEnabled(owner)
                val timeline = sourceRepository
                    .recentCompanionEvents(owner)
                    .map { source ->
                        val eventType = runCatching { JSONObject(source.metadataJson).optString("event_type") }
                            .getOrDefault("")
                        MemoryTimelineItemUi(
                            sourceId = source.sourceId,
                            eventType = eventType,
                            content = source.content,
                            occurredAt = source.occurredAt,
                            layer = MemoryLayer.from("experience", eventType).wireName,
                        )
                    }
                val atomItems = memoryRepository
                    .activeAtoms(owner)
                    .filter { atom ->
                        // 面板要能看到断言、事实、经历与软笔记；只有纯摘要片段才隐藏。
                        atom.memoryKind in MEMORY_FACT_KINDS || atom.pinned || atom.factKey != null
                    }
                    .distinctBy { it.representation }
                    .take(8)
                val facts = atomItems.map { it.representation }
                val factItems = atomItems.map {
                    StructuredFactUi(it.atomId, it.revision, it.representation, it.pinned, it.memoryKind)
                }
                val proposals = memoryRepository
                    .pendingProposals(owner)
                    .mapNotNull { proposal ->
                        val representation = runCatching { JSONObject(proposal.payloadJson) }
                            .getOrNull()
                            ?.optString("representation")
                            .orEmpty()
                        representation.takeIf(String::isNotBlank)?.let {
                            MemoryProposalUi(proposal.proposalId, it, proposal.confidence)
                        }
                    }
                val auditRepository = memoryRepository
                val injections = auditRepository.recentInjections(owner, 5)
                    .map { formatAudit(it) }
                val changes = auditRepository.recentChanges(owner, 5)
                    .map { formatAudit(it) }
                val injectionCount7d = auditRepository.injectionCountSince(
                    owner,
                    System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000,
                )
                val personScopeOwner = if (currentScope.isReadOnly) owner else MemoryOwnerKey.Assistant
                val scopePerson = MemoryPersonRepository.get(appContext).get(personScopeOwner)
                LoadedMemory(
                    scope = currentScope,
                    availableRoleScope = availableRoleScope,
                    documentSnapshot = documentSnapshot,
                    enabled = enabled,
                    coreBudget = AgentMemoryContextBuilder.coreBudgetChars(contextWindow),
                    facts = facts,
                    factItems = factItems,
                    timeline = timeline,
                    domainConsents = domainConsents,
                    remoteReflectEventsEnabled = remoteReflectEventsEnabled,
                    layeredRecallEnabled = layeredRecallEnabled,
                    proposals = proposals,
                    auditInjections = injections,
                    auditChanges = changes,
                    injectionCount7d = injectionCount7d,
                    personName = scopePerson?.displayName.orEmpty(),
                    personRelation = scopePerson?.relationLabel.orEmpty(),
                    personWeight = scopePerson?.weight ?: 0,
                    personAddress = scopePerson?.addressName.orEmpty(),
                    personNote = scopePerson?.note.orEmpty(),
                    externalGroups = if (currentScope.isAssistant) loadExternalSources() else emptyList(),
                )
            }.fold(
                onSuccess = { loaded ->
                    val snapshot = loaded.documentSnapshot
                    val enabled = loaded.enabled
                    val coreBudget = loaded.coreBudget
                    val facts = loaded.facts
                    withContext(Dispatchers.Main) {
                        if (!isCurrent(requestedRevision, requestedConversation)) return@withContext
                        val keepDraft = hasLoadedOnce && lastLoadedScope == loaded.scope && memoryState.hasUnsavedChanges
                        val nextDraft = if (keepDraft) memoryState.draft else snapshot?.content.orEmpty()
                        val nextBytes = if (keepDraft) memoryState.draftBytes else snapshot?.byteSize ?: 0
                        hasLoadedOnce = true
                        lastLoadedScope = loaded.scope
                        val editingPerson = memoryState.isEditingPerson && !loaded.scope.isReadOnly
                        memoryState = AgentMemoryUiState(
                            scope = loaded.scope,
                            availableRoleScope = loaded.availableRoleScope,
                            enabled = enabled && loaded.scope.isAssistant,
                            externalMemoryGroups = loaded.externalGroups,
                            externalMemoryBusy = memoryState.externalMemoryBusy,
                            isLoading = false,
                            draft = nextDraft,
                            savedContent = snapshot?.content.orEmpty(),
                            draftBytes = nextBytes,
                            coreBudgetChars = coreBudget,
                            structuredFacts = facts,
                            structuredFactItems = loaded.factItems,
                            memoryTimeline = loaded.timeline,
                            memoryDomainConsents = loaded.domainConsents,
                            remoteReflectEventsEnabled = loaded.remoteReflectEventsEnabled,
                            layeredRecallEnabled = loaded.layeredRecallEnabled,
                            localEmbedding = embeddingModel.status.value.toUiState(),
                            proposals = if (loaded.scope.isAssistant) loaded.proposals else emptyList(),
                            auditInjections = if (loaded.scope.isAssistant) loaded.auditInjections else emptyList(),
                            auditChanges = if (loaded.scope.isAssistant) loaded.auditChanges else emptyList(),
                            injectionCount7d = if (loaded.scope.isAssistant) loaded.injectionCount7d else 0,
                            personName = loaded.personName,
                            personRelation = loaded.personRelation,
                            personWeight = loaded.personWeight,
                            personAddress = loaded.personAddress,
                            personNote = loaded.personNote,
                            isEditingPerson = editingPerson,
                            personDraftName = if (editingPerson) memoryState.personDraftName else loaded.personName,
                            personDraftAddress = if (editingPerson) memoryState.personDraftAddress else loaded.personAddress,
                            personDraftRelation = if (editingPerson) memoryState.personDraftRelation else loaded.personRelation,
                            personDraftNote = if (editingPerson) memoryState.personDraftNote else loaded.personNote,
                            personDraftWeight = if (editingPerson) memoryState.personDraftWeight else loaded.personWeight,
                            notice = memoryState.notice,
                        )
                    }
                },
                onFailure = { throwable ->
                    AndroidAgentLogger.warnThrottled("agent_memory_ui_load_failed") {
                        "Agent memory UI load failed: type=${throwable.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        if (!isCurrent(requestedRevision, requestedConversation)) return@withContext
                        memoryState = memoryState.copy(
                            isLoading = false,
                            notice = appContext.getString(R.string.state_ui_failed_to_read_memory_please_try_again_later_caeaa6),
                        )
                    }
                },
            )
        }
    }

    fun downloadLocalEmbeddingModel() {
        if (memoryState.readOnly) return
        embeddingModel.startDownloadAndIndex()
    }

    fun removeLocalEmbeddingModel() {
        if (memoryState.readOnly) return
        embeddingModel.removeDownloadedModel()
    }

    fun searchMemory(query: String) {
        val cleanQuery = query.trim().take(500)
        memoryState = memoryState.copy(memorySearchQuery = cleanQuery, memoryRecallPreview = null)
        if (cleanQuery.isBlank() || memoryState.isLoading || memoryState.isMemorySearching) return
        val owner = memoryState.scope.ownerKey()
        val revision = scopeRevision
        val conversationId = currentConversationId()
        memoryState = memoryState.copy(isMemorySearching = true, notice = null)
        val memoryRepository = MemoryRepository.get(appContext)
        scope.launch(Dispatchers.IO) {
            val result = try {
                val memorySources = MemorySourceRepository.get(appContext)
                val memoryPolicy = CompanionMemoryPolicyRepository(appContext)
                Result.success(
                    MemoryRecallService(
                        repository = memoryRepository,
                        sources = memorySources,
                        localEmbeddingSearch = embeddingModel,
                        routingEnabled = memoryPolicy::isLayeredRecallEnabled,
                        beforeRecall = { recallOwner ->
                            memoryPolicy.maintain(recallOwner, memorySources, memoryRepository)
                        },
                    ).recallOwner(
                        owner = owner,
                        query = cleanQuery,
                        coreItems = 0,
                        coreChars = 0,
                        contextItems = 12,
                        contextChars = 12_000,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                val preview = result.getOrNull()?.let { recall ->
                    MemoryRecallPreviewUi(
                        intent = recall.trace.intent.wireName,
                        orderedLayers = recall.trace.orderedLayers.map { it.wireName },
                        keywordCandidateCount = recall.trace.keywordCandidateCount,
                        vectorCandidateCount = recall.trace.vectorCandidateCount,
                        routingEnabled = recall.trace.routingEnabled,
                        items = recall.relevant.map { item ->
                            MemoryRecallItemUi(
                                atomId = item.atomId,
                                revision = item.revision,
                                text = item.text,
                                layer = item.layer.wireName,
                                score = item.score,
                            )
                        },
                        comparisonItems = recall.trace.comparisonSelected.map { item ->
                            MemoryRecallItemUi(
                                atomId = item.atomId,
                                revision = item.revision,
                                text = item.text,
                                layer = item.layer.wireName,
                                score = item.score,
                            )
                        },
                    )
                }
                memoryState = memoryState.copy(
                    isMemorySearching = false,
                    memoryRecallPreview = preview,
                    notice = if (result.isFailure) appContext.getString(R.string.memory_workbench_search_failed) else null,
                )
            }
        }
    }

    fun setMemoryDomainEnabled(domainWire: String, enabled: Boolean) {
        if (memoryState.isPolicyUpdating) return
        val domain = CompanionMemoryDomain.userConfigurable.firstOrNull { it.wireName == domainWire } ?: return
        val owner = memoryState.scope.ownerKey()
        val startRevision = scopeRevision
        val conversationId = currentConversationId()
        memoryState = memoryState.copy(isPolicyUpdating = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val policy = CompanionMemoryPolicyRepository(appContext)
            val memory = MemoryRepository.get(appContext)
            val notice = try {
                policy.initialize(owner, memory)
                policy.setEventEnabled(owner, domain, enabled)
                if (enabled) {
                    val report = CompanionMemoryEventBackfillRepository(appContext).backfill(owner, domain)
                    appContext.getString(
                        R.string.memory_workbench_backfill_result,
                        report.indexed,
                        report.attempted,
                        report.rejected,
                    )
                } else {
                    val removed = memory.forgetCompanionEvents(owner, domain.eventTypes)
                    appContext.getString(R.string.memory_workbench_domain_disabled, removed)
                }
            } catch (cancelled: CancellationException) {
                withContext(Dispatchers.Main) {
                    if (isCurrent(startRevision, conversationId)) {
                        memoryState = memoryState.copy(isPolicyUpdating = false)
                    }
                }
                throw cancelled
            } catch (_: Exception) {
                if (enabled) {
                    policy.setEventEnabled(owner, domain, false)
                    runCatching { memory.forgetCompanionEvents(owner, domain.eventTypes) }
                }
                appContext.getString(R.string.memory_workbench_policy_failed)
            }
            withContext(Dispatchers.Main) {
                if (!isCurrent(startRevision, conversationId)) return@withContext
                memoryState = memoryState.copy(isPolicyUpdating = false, notice = notice)
                refreshMemory()
            }
        }
    }

    fun setLayeredRecallEnabled(enabled: Boolean) {
        if (memoryState.isPolicyUpdating) return
        val owner = memoryState.scope.ownerKey()
        val startRevision = scopeRevision
        val conversationId = currentConversationId()
        memoryState = memoryState.copy(isPolicyUpdating = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val result = runCatching { CompanionMemoryPolicyRepository(appContext).setLayeredRecallEnabled(owner, enabled) }
            withContext(Dispatchers.Main) {
                if (!isCurrent(startRevision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    isPolicyUpdating = false,
                    layeredRecallEnabled = result.isSuccess && enabled,
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.memory_workbench_routing_saved
                        else R.string.memory_workbench_policy_failed,
                    ),
                )
            }
        }
    }

    fun setRemoteReflectEventsEnabled(enabled: Boolean) {
        if (memoryState.isPolicyUpdating) return
        val owner = memoryState.scope.ownerKey()
        val startRevision = scopeRevision
        val conversationId = currentConversationId()
        memoryState = memoryState.copy(isPolicyUpdating = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                CompanionMemoryPolicyRepository(appContext).setRemoteReflectEventsEnabled(owner, enabled)
            }
            withContext(Dispatchers.Main) {
                if (!isCurrent(startRevision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    isPolicyUpdating = false,
                    remoteReflectEventsEnabled = result.isSuccess && enabled,
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.memory_workbench_routing_saved
                        else R.string.memory_workbench_policy_failed,
                    ),
                )
            }
        }
    }

    fun correctStructuredFact(atomId: String, revision: Int, text: String) {
        if (!memoryWriteAllowed(memoryState.scope) || memoryState.isCorrectingMemory) return
        val correctedText = text.trim().take(8_192)
        if (atomId.isBlank() || revision < 1 || correctedText.isBlank()) return
        val owner = memoryState.scope.ownerKey()
        val startRevision = scopeRevision
        val conversationId = currentConversationId()
        memoryState = memoryState.copy(isCorrectingMemory = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val result = try {
                val repository = MemoryRepository.get(appContext)
                val atom = repository.atom(owner, atomId)
                    ?: throw IllegalStateException("memory not found")
                if (atom.revision != revision) throw IllegalStateException("memory revision changed")
                if (atom.representation == correctedText) return@launch finishCorrection(startRevision, conversationId, true)
                val now = System.currentTimeMillis()
                val textHash = MemorySourceRepository.sha256(correctedText)
                val eventId = "manual-correction:$atomId:$revision:$textHash:$now"
                val sourceText = "用户手动确认修正记忆：$correctedText"
                val sourceId = MemorySourceRepository.get(appContext).captureCompanionEvent(
                    owner = owner,
                    eventId = eventId,
                    eventType = "memory_correction",
                    content = sourceText,
                    occurredAt = now,
                ) ?: throw IllegalArgumentException("correction source rejected")
                val write = repository.write(
                    MemoryWriteRequest(
                        owner = owner,
                        subject = atom.subject,
                        predicate = atom.predicate,
                        objectText = correctedText.take(4_096),
                        representation = correctedText,
                        confidence = 1.0,
                        importance = atom.importance,
                        factKey = atom.factKey,
                        operation = MemoryOperation.CORRECT,
                        targetAtomId = atom.atomId,
                        expectedRevision = atom.revision,
                        operationKey = "manual-correction:$atomId:$revision:$textHash:$now",
                        sourceIds = listOf(sourceId),
                        memoryKind = atom.memoryKind,
                        dimension = atom.dimension,
                        evidence = listOf(MemoryEvidence(sourceId, 0, sourceText.length)),
                    ),
                )
                when (write) {
                    is MemoryWriteResult.Committed, is MemoryWriteResult.Replayed -> true
                    else -> throw IllegalStateException("memory correction rejected")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                false
            }
            finishCorrection(startRevision, conversationId, result)
        }
    }

    private suspend fun finishCorrection(revision: Int, conversationId: String?, saved: Boolean) {
        withContext(Dispatchers.Main) {
            if (!isCurrent(revision, conversationId)) return@withContext
            memoryState = memoryState.copy(
                isCorrectingMemory = false,
                notice = appContext.getString(
                    if (saved) R.string.memory_workbench_correction_saved
                    else R.string.memory_workbench_correction_failed,
                ),
            )
            if (saved) refreshMemory()
        }
    }

    fun selectScope(scope: MemoryScopeUi) {
        val selected = if (scope.isAssistant) MemoryScopeUi.Assistant else scope
        if (selected.isReadOnly && selected != memoryState.availableRoleScope) return
        preferredScope = selected
        if (selected == memoryState.scope) return
        scopeRevision++
        hasLoadedOnce = false
        memoryState = AgentMemoryUiState(
            scope = selected,
            availableRoleScope = memoryState.availableRoleScope,
            isLoading = true,
            isEditingPerson = false,
        )
        refreshMemory()
    }

    fun refreshScopeAvailability() {
        val conversationId = currentConversationId()
        scope.launch(Dispatchers.IO) {
            val available = currentAvailableRoleScope(conversationId)
            withContext(Dispatchers.Main) {
                if (conversationId == currentConversationId() && available != memoryState.availableRoleScope) {
                    val selected = memoryState.scope
                    if (selected.isReadOnly && selected != available) {
                        preferredScope = MemoryScopeUi.Assistant
                        scopeRevision++
                        hasLoadedOnce = false
                        memoryState = AgentMemoryUiState(
                            scope = MemoryScopeUi.Assistant,
                            availableRoleScope = available,
                            isLoading = true,
                        )
                    } else {
                        memoryState = memoryState.copy(availableRoleScope = available)
                    }
                    refreshMemory()
                }
            }
        }
    }

    private suspend fun currentAvailableRoleScope(conversationId: String? = currentConversationId()): MemoryScopeUi? {
        val id = conversationId?.takeIf(String::isNotBlank) ?: return null
        val roleplay = runCatching {
            XiaoleDatabase.get(appContext).conversationDao().roleplayJson(id)
        }.getOrNull()
        val characterId = memoryScopeFromRoleplayJson(roleplay, null)?.characterId ?: return null
        val characterName = runCatching { CharacterRepository.get(characterId)?.card?.name }.getOrNull()
        return memoryScopeFromRoleplayJson(roleplay, characterName)
    }

    private fun MemoryScopeUi.ownerKey(): MemoryOwnerKey = characterId?.let(MemoryOwnerKey::character)
        ?: MemoryOwnerKey.Assistant

    private fun replaceScopedMemory(scope: MemoryScopeUi, content: String): AgentMemorySnapshot {
        val characterId = scope.characterId
        return if (characterId == null) AgentMemoryRepository.replaceAll(content)
        else CharacterMemoryRepository.replaceAll(appContext, characterId, content)
    }

    private suspend fun loadExternalSources(): List<ExternalMemoryGroupUi> {
        val dao = XiaoleDatabase.get(appContext).memoryDao()
        return MemorySourceSyncCoordinator.TYPES.mapNotNull { type ->
            val state = dao.sourceSyncState(MemoryOwnerKey.Assistant.value, type.wire)
            val sources = dao.recentExternalSources(MemoryOwnerKey.Assistant.value, type.wire, 5)
            if (!AgentToolCapabilities.isColorOsDevice() && state == null && sources.isEmpty()) return@mapNotNull null
            ExternalMemoryGroupUi(type.wire, state?.enabled == true, state?.autoAccept == true,
                state?.lastSyncAt, state?.status.orEmpty(), state?.errorCode,
                sources.map { ExternalMemorySourceUi(it.sourceId, it.content, it.occurredAt) })
        }
    }

    fun configureExternalSource(type: String, enabled: Boolean?, autoAccept: Boolean?) = updateExternalSources {
        val sourceType = MemorySourceSyncCoordinator.TYPES.firstOrNull { it.wire == type } ?: return@updateExternalSources
        sourceSync.configure(sourceType, enabled, autoAccept)
    }

    fun syncExternalSources() = updateExternalSources {
        sourceSync.sync(manual = true)
    }

    fun forgetExternalSource(sourceId: String) = updateExternalSources {
        MemoryRepository.get(appContext).forgetExternalSource(MemoryOwnerKey.Assistant, sourceId)
    }

    fun forgetExternalAdapter() = updateExternalSources {
        MemoryRepository.get(appContext).forgetAdapter(MemoryOwnerKey.Assistant, MemorySourceSyncCoordinator.TYPES.toSet())
    }

    private fun updateExternalSources(action: suspend () -> Unit) {
        if (memoryState.readOnly || memoryState.externalMemoryBusy) return
        val revision = scopeRevision
        val conversationId = currentConversationId()
        memoryState = memoryState.copy(externalMemoryBusy = true)
        scope.launch {
            try {
                val groups = withContext(Dispatchers.IO) { action(); loadExternalSources() }
                if (!isCurrent(revision, conversationId)) return@launch
                memoryState = memoryState.copy(externalMemoryGroups = groups)
                refreshMemory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isCurrent(revision, conversationId)) memoryState = memoryState.copy(notice = appContext.getString(R.string.memory_external_error))
            } finally {
                if (isCurrent(revision, conversationId)) memoryState = memoryState.copy(externalMemoryBusy = false)
            }
        }
    }

    fun updateMemoryDraft(content: String) {
        if (memoryState.readOnly) return
        memoryState = memoryState.copy(
            draft = content,
            draftBytes = content.toByteArray(Charsets.UTF_8).size,
            notice = null,
        )
    }

    fun setMemoryEnabled(enabled: Boolean) {
        if (memoryState.readOnly) return
        val revision = scopeRevision
        val conversationId = currentConversationId()
        scope.launch(Dispatchers.IO) {
            runCatching { AgentMemoryRepository.setEnabled(enabled) }
                .fold(
                    onSuccess = {
                        withContext(Dispatchers.Main) {
                            if (!isCurrent(revision, conversationId)) return@withContext
                            memoryState = memoryState.copy(enabled = enabled, notice = null)
                        }
                    },
                    onFailure = { throwable ->
                        AndroidAgentLogger.warnThrottled("agent_memory_toggle_failed") {
                            "Agent memory setting update failed: type=${throwable.safeLogType()}"
                        }
                        withContext(Dispatchers.Main) {
                            if (!isCurrent(revision, conversationId)) return@withContext
                            memoryState = memoryState.copy(notice = appContext.getString(R.string.state_ui_memory_switch_failed_to_save_83b5d6))
                        }
                    },
                )
        }
    }

    fun saveMemory() {
        if (memoryState.readOnly || !memoryState.canSave) return
        val writeRevision = scopeRevision
        val conversationId = currentConversationId()
        val targetScope = memoryState.scope
        val target = memoryState.draft
        memoryState = memoryState.copy(isSaving = true, notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching { replaceScopedMemory(targetScope, target) }
                .fold(
                    onSuccess = { snapshot ->
                        withContext(Dispatchers.Main) {
                            if (!isCurrent(writeRevision, conversationId)) return@withContext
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
                            if (!isCurrent(writeRevision, conversationId)) return@withContext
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
        if (memoryState.readOnly || memoryState.isSaving) return
        val writeRevision = scopeRevision
        val conversationId = currentConversationId()
        val targetScope = memoryState.scope
        memoryState = memoryState.copy(isSaving = true, notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching { replaceScopedMemory(targetScope, "") }
                .fold(
                    onSuccess = {
                        withContext(Dispatchers.Main) {
                            if (!isCurrent(writeRevision, conversationId)) return@withContext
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
                            if (!isCurrent(writeRevision, conversationId)) return@withContext
                            memoryState = memoryState.copy(
                                isSaving = false,
                                notice = throwable.message ?: appContext.getString(R.string.state_ui_memory_clearing_failed_7f0aba),
                            )
                        }
                    },
                )
        }
    }

    fun editPerson() {
        if (memoryState.readOnly) return
        memoryState = memoryState.copy(
            isEditingPerson = true,
            personDraftName = memoryState.personName,
            personDraftAddress = memoryState.personAddress,
            personDraftRelation = memoryState.personRelation,
            personDraftNote = memoryState.personNote,
            personDraftWeight = memoryState.personWeight,
            notice = null,
        )
    }

    fun cancelPersonEdit() {
        memoryState = memoryState.copy(isEditingPerson = false, notice = null)
    }

    fun updatePersonName(value: String) {
        if (memoryState.readOnly) return
        memoryState = memoryState.copy(personDraftName = value.take(100))
    }

    fun updatePersonAddress(value: String) {
        if (memoryState.readOnly) return
        memoryState = memoryState.copy(personDraftAddress = value.take(100))
    }

    fun updatePersonRelation(value: String) {
        if (memoryState.readOnly) return
        memoryState = memoryState.copy(personDraftRelation = value.take(240))
    }

    fun updatePersonNote(value: String) {
        if (memoryState.readOnly) return
        memoryState = memoryState.copy(personDraftNote = value.take(2_000))
    }

    fun updatePersonWeight(value: Int) {
        if (memoryState.readOnly) return
        memoryState = memoryState.copy(personDraftWeight = value.coerceIn(0, 100))
    }

    fun savePerson() {
        if (memoryState.readOnly) return
        val owner = memoryState.scope.ownerKey()
        val revision = scopeRevision
        val conversationId = currentConversationId()
        val name = memoryState.personDraftName.trim()
        val address = memoryState.personDraftAddress.trim()
        val relation = memoryState.personDraftRelation.trim()
        val note = memoryState.personDraftNote.trim()
        val weight = memoryState.personDraftWeight
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val repository = MemoryPersonRepository.get(appContext)
                val current = repository.ensureDefault(owner)
                repository.upsert(
                    current.copy(
                        displayName = name,
                        addressName = address,
                        relationLabel = relation,
                        note = note,
                        weight = weight,
                        weightSource = "manual",
                        weightBand = weightBand(weight),
                    ),
                )
            }
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    isEditingPerson = result.isFailure,
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.memory_person_saved
                        else R.string.memory_person_save_failed,
                    ),
                )
                if (result.isSuccess) refreshMemory()
            }
        }
    }

    // 档位统一由 MemoryWeightCalculator 定义，避免面板与人物卡注入块各用一套阈值。
    private fun weightBand(weight: Int): String =
        ai.xiaole.app.agent.memory.people.MemoryWeightCalculator.band(weight)

    fun exportAuditTo(uri: String) {
        if (memoryState.readOnly) return
        val revision = scopeRevision
        val conversationId = currentConversationId()
        val owner = memoryState.scope.ownerKey()
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val output = appContext.contentResolver.openOutputStream(android.net.Uri.parse(uri))
                    ?: error("audit_export_open_failed")
                output.use { stream ->
                    stream.write(
                        MemoryArchiveRepository.get(appContext)
                            .exportAudit(owner)
                            .toByteArray(Charsets.UTF_8),
                    )
                }
            }
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.memory_audit_exported
                        else R.string.memory_audit_export_failed,
                    ),
                )
            }
        }
    }

    fun clearAudit() {
        if (memoryState.readOnly) return
        val owner = memoryState.scope.ownerKey()
        val revision = scopeRevision
        val conversationId = currentConversationId()
        scope.launch(Dispatchers.IO) {
            val cleared = runCatching {
                MemoryRepository.get(appContext).clearInjections(owner)
            }.getOrDefault(0)
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    notice = appContext.getString(R.string.memory_audit_cleared, cleared),
                )
                refreshMemory()
            }
        }
    }

    fun acceptProposal(proposalId: String) {
        if (memoryState.readOnly) return
        val owner = memoryState.scope.ownerKey()
        val revision = scopeRevision
        val conversationId = currentConversationId()
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                MemoryRepository.get(appContext)
                    .acceptProposal(owner, proposalId)
            }.getOrNull()
            val accepted = result is ai.xiaole.app.agent.memory.core.MemoryWriteResult.Committed ||
                result is ai.xiaole.app.agent.memory.core.MemoryWriteResult.Replayed
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    notice = appContext.getString(
                        if (accepted) R.string.memory_proposal_accepted
                        else R.string.memory_proposal_accept_failed,
                    ),
                )
                refreshMemory()
            }
        }
    }

    fun rejectProposal(proposalId: String) {
        if (memoryState.readOnly) return
        val owner = memoryState.scope.ownerKey()
        val revision = scopeRevision
        val conversationId = currentConversationId()
        scope.launch(Dispatchers.IO) {
            val rejected = runCatching {
                MemoryRepository.get(appContext)
                    .rejectProposal(owner, proposalId)
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    notice = appContext.getString(
                        if (rejected) R.string.memory_proposal_rejected
                        else R.string.memory_proposal_reject_failed,
                    ),
                )
                refreshMemory()
            }
        }
    }

    fun exportTo(uri: String) {
        val owner = memoryState.scope.ownerKey()
        val revision = scopeRevision
        val conversationId = currentConversationId()
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val output = appContext.contentResolver.openOutputStream(android.net.Uri.parse(uri))
                    ?: error("memory_export_open_failed")
                output.use { stream ->
                    stream.write(
                        MemoryArchiveRepository.get(appContext)
                            .export(owner)
                            .toByteArray(Charsets.UTF_8),
                    )
                }
            }
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.memory_export_done
                        else R.string.memory_export_failed,
                    ),
                )
            }
        }
    }

    fun importFrom(uri: String) {
        if (memoryState.readOnly) return
        val owner = memoryState.scope.ownerKey()
        val revision = scopeRevision
        val conversationId = currentConversationId()
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val input = appContext.contentResolver.openInputStream(android.net.Uri.parse(uri))
                    ?: error("memory_import_open_failed")
                val text = input.use { stream -> stream.readBytes().toString(Charsets.UTF_8) }
                MemoryArchiveRepository.get(appContext)
                    .import(owner, text)
            }
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    isEditingPerson = false,
                    notice = result.fold(
                        onSuccess = { summary ->
                            appContext.getString(
                                R.string.memory_import_done,
                                summary.imported,
                                summary.skipped,
                            )
                        },
                        onFailure = {
                            appContext.getString(R.string.memory_import_failed)
                        },
                    ),
                )
                if (result.isSuccess) refreshMemory()
            }
        }
    }

    fun forgetStructuredFact(atomId: String, revision: Int) {
        if (memoryState.readOnly) return
        val owner = memoryState.scope.ownerKey()
        val scopeRevisionAtStart = scopeRevision
        val conversationId = currentConversationId()
        scope.launch(Dispatchers.IO) {
            runCatching {
                MemoryRepository.get(appContext).forget(owner, atomId, revision)
            }.fold(
                onSuccess = { forgotten ->
                    withContext(Dispatchers.Main) {
                        if (!isCurrent(scopeRevisionAtStart, conversationId)) return@withContext
                        memoryState = memoryState.copy(
                            notice = appContext.getString(
                                if (forgotten) R.string.memory_fact_forgotten else R.string.memory_fact_forget_failed,
                            ),
                        )
                        if (forgotten) refreshMemory()
                    }
                },
                onFailure = { failure ->
                    AndroidAgentLogger.warnThrottled("memory_fact_forget_failed") {
                        "Memory fact forget failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        if (!isCurrent(scopeRevisionAtStart, conversationId)) return@withContext
                        memoryState = memoryState.copy(notice = appContext.getString(R.string.memory_fact_forget_failed))
                    }
                },
            )
        }
    }

    fun summarizeNow() {
        if (memoryState.isSummarizing) return
        if (memoryState.readOnly) return
        val conversationId = currentConversationId()
        val targetScope = memoryState.scope
        val targetCharacterId = targetScope.characterId
        val owner = targetScope.ownerKey()
        val revision = scopeRevision
        if (conversationId.isNullOrBlank()) {
            memoryState = memoryState.copy(notice = appContext.getString(R.string.memory_summary_need_conversation))
            return
        }
        memoryState = memoryState.copy(isSummarizing = true, notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val model = RuntimeConfigRepository.currentRuntimeConfig()?.model.orEmpty()
                val roleplayJson = XiaoleDatabase.get(appContext).conversationDao().roleplayJson(conversationId)
                check(memorySummaryOwnerMatches(targetScope, memoryScopeFromRoleplayJson(roleplayJson, null)?.characterId)) { "memory_summary_owner_mismatch" }
                ai.xiaole.app.agent.memory.assertions.MemorySummaryService.get(appContext)
                    .summarizeConversation(owner, conversationId, model)
            }.fold(
                onSuccess = { result ->
                    withContext(Dispatchers.Main) {
                        if (!isCurrent(revision, conversationId)) return@withContext
                        memoryState = memoryState.copy(
                            isSummarizing = false,
                            notice = appContext.getString(
                                if (result == null) R.string.memory_summary_no_new
                                else R.string.memory_summary_done,
                            ),
                        )
                        refreshMemory()
                    }
                },
                onFailure = { failure ->
                    AndroidAgentLogger.warnThrottled("memory_summary_manual_failed") {
                        "Manual memory summary failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        if (!isCurrent(revision, conversationId)) return@withContext
                        memoryState = memoryState.copy(
                            isSummarizing = false,
                            notice = appContext.getString(R.string.memory_summary_failed),
                        )
                    }
                },
            )
        }
    }

    /**
     * 手动整理：按半衰期衰减活跃事实的显著度，并把低于阈值的归档。
     * 与后台每日整理共用同一实现，面板只提供一次性触发。
     */
    fun runMemoryDecay() {
        if (memoryState.readOnly || memoryState.isMaintaining) return
        val owner = memoryState.scope.ownerKey()
        val revision = scopeRevision
        val conversationId = currentConversationId()
        memoryState = memoryState.copy(isMaintaining = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val archived = runCatching {
                MemoryMaintenanceRepository.get(appContext).decay(owner)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (!isCurrent(revision, conversationId)) return@withContext
                memoryState = memoryState.copy(
                    isMaintaining = false,
                    notice = appContext.getString(
                        if (archived == null) R.string.memory_maintain_failed
                        else R.string.memory_maintain_done,
                        archived ?: 0,
                    ),
                )
                if (archived != null) refreshMemory()
            }
        }
    }

    private fun formatAudit(entry: ai.xiaole.app.data.repository.memory.MemoryAuditEntry): String {
        val time = java.text.DateFormat.getDateTimeInstance(
            java.text.DateFormat.SHORT,
            java.text.DateFormat.SHORT,
        ).format(java.util.Date(entry.occurredAt))
        return "$time · ${entry.kind} · ${entry.text.take(80)}"
    }

    fun dismissMemoryNotice() {
        memoryState = memoryState.copy(notice = null)
    }
}

private fun MemoryEmbeddingModelStatus.toUiState() = LocalMemoryEmbeddingUiState(
    phase = phase.name.lowercase(),
    installed = installed,
    downloadedBytes = downloadedBytes,
    totalBytes = totalBytes,
    indexedAtoms = indexedAtoms,
    totalAtoms = totalAtoms,
    errorCode = errorCode,
)
