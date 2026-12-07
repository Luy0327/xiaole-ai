package ai.xiaole.app.ui.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.xiaole.app.R
import ai.xiaole.app.agent.memory.AgentMemoryContextBuilder
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.agent.memory.core.MemorySourceSyncCoordinator
import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.repository.AgentMemoryRepository
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import ai.xiaole.app.data.repository.memory.MemoryArchiveRepository
import ai.xiaole.app.data.repository.memory.MemoryPersonRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.ui.model.AgentMemoryUiState
import ai.xiaole.app.ui.model.MemoryProposalUi
import ai.xiaole.app.ui.model.StructuredFactUi
import ai.xiaole.app.ui.model.ExternalMemoryGroupUi
import ai.xiaole.app.ui.model.ExternalMemorySourceUi
import ai.xiaole.app.data.db.memory.MemorySourceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class LoadedMemory(
    val snapshot: ai.xiaole.app.data.repository.AgentMemorySnapshot,
    val enabled: Boolean,
    val coreBudget: Int,
    val facts: List<String>,
    val factItems: List<StructuredFactUi>,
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

/** 记忆页的读取、编辑与保存状态；与会话和 Agent run 无共享状态。 */
internal class AgentMemoryStore(
    context: Context,
    private val scope: CoroutineScope,
    private val currentConversationId: () -> String? = { null },
) {
    private val appContext = context.applicationContext
    private val sourceSync = MemorySourceSyncCoordinator(appContext)

    private var hasLoadedOnce = false

    var memoryState by mutableStateOf(AgentMemoryUiState())
        private set

    fun refreshMemory() {
        if (!hasLoadedOnce) {
            memoryState = memoryState.copy(isLoading = true, notice = null)
        }
        scope.launch(Dispatchers.IO) {
            runCatching {
                val snapshot = AgentMemoryRepository.snapshot()
                val enabled = AgentMemoryRepository.isEnabled()
                val contextWindow = RuntimeConfigRepository.currentRuntimeConfig()?.contextWindow
                val atomItems = MemoryRepository.get(appContext)
                    .activeAtoms(MemoryOwnerKey.Assistant)
                    .filter { it.memoryKind == "assertion" || it.pinned || it.factKey != null }
                    .distinctBy { it.representation }
                    .take(8)
                val facts = atomItems.map { it.representation }
                val factItems = atomItems.map {
                    StructuredFactUi(it.atomId, it.revision, it.representation, it.pinned)
                }
                val proposals = MemoryRepository.get(appContext)
                    .pendingProposals(MemoryOwnerKey.Assistant)
                    .mapNotNull { proposal ->
                        val representation = runCatching { JSONObject(proposal.payloadJson) }
                            .getOrNull()
                            ?.optString("representation")
                            .orEmpty()
                        representation.takeIf(String::isNotBlank)?.let {
                            MemoryProposalUi(proposal.proposalId, it, proposal.confidence)
                        }
                    }
                val auditRepository = MemoryRepository.get(appContext)
                val injections = auditRepository.recentInjections(MemoryOwnerKey.Assistant, 5)
                    .map { formatAudit(it) }
                val changes = auditRepository.recentChanges(MemoryOwnerKey.Assistant, 5)
                    .map { formatAudit(it) }
                val injectionCount7d = auditRepository.injectionCountSince(
                    MemoryOwnerKey.Assistant,
                    System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000,
                )
                val person = MemoryPersonRepository.get(appContext).get(MemoryOwnerKey.Assistant)
                LoadedMemory(
                    snapshot = snapshot,
                    enabled = enabled,
                    coreBudget = AgentMemoryContextBuilder.coreBudgetChars(contextWindow),
                    facts = facts,
                    factItems = factItems,
                    proposals = proposals,
                    auditInjections = injections,
                    auditChanges = changes,
                    injectionCount7d = injectionCount7d,
                    personName = person?.displayName.orEmpty(),
                    personRelation = person?.relationLabel.orEmpty(),
                    personWeight = person?.weight ?: 0,
                    personAddress = person?.addressName.orEmpty(),
                    personNote = person?.note.orEmpty(),
                    externalGroups = loadExternalSources(),
                )
            }.fold(
                onSuccess = { loaded ->
                    val snapshot = loaded.snapshot
                    val enabled = loaded.enabled
                    val coreBudget = loaded.coreBudget
                    val facts = loaded.facts
                    withContext(Dispatchers.Main) {
                        val keepDraft = hasLoadedOnce && memoryState.hasUnsavedChanges
                        val nextDraft = if (keepDraft) memoryState.draft else snapshot.content
                        val nextBytes = if (keepDraft) memoryState.draftBytes else snapshot.byteSize
                        hasLoadedOnce = true
                        val editingPerson = memoryState.isEditingPerson
                        memoryState = AgentMemoryUiState(
                            enabled = enabled,
                            externalMemoryGroups = loaded.externalGroups,
                            externalMemoryBusy = memoryState.externalMemoryBusy,
                            isLoading = false,
                            draft = nextDraft,
                            savedContent = snapshot.content,
                            draftBytes = nextBytes,
                            coreBudgetChars = coreBudget,
                            structuredFacts = facts,
                            structuredFactItems = loaded.factItems,
                            proposals = loaded.proposals,
                            auditInjections = loaded.auditInjections,
                            auditChanges = loaded.auditChanges,
                            injectionCount7d = loaded.injectionCount7d,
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
                        memoryState = memoryState.copy(
                            isLoading = false,
                            notice = appContext.getString(R.string.state_ui_failed_to_read_memory_please_try_again_later_caeaa6),
                        )
                    }
                },
            )
        }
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

    fun syncExternalSources() = updateExternalSources { sourceSync.sync(manual = true) }

    fun forgetExternalSource(sourceId: String) = updateExternalSources {
        MemoryRepository.get(appContext).forgetExternalSource(MemoryOwnerKey.Assistant, sourceId)
    }

    fun forgetExternalAdapter() = updateExternalSources {
        MemoryRepository.get(appContext).forgetAdapter(MemoryOwnerKey.Assistant, MemorySourceSyncCoordinator.TYPES.toSet())
    }

    private fun updateExternalSources(action: suspend () -> Unit) {
        if (memoryState.externalMemoryBusy) return
        memoryState = memoryState.copy(externalMemoryBusy = true)
        scope.launch {
            try {
                val groups = withContext(Dispatchers.IO) { action(); loadExternalSources() }
                memoryState = memoryState.copy(externalMemoryGroups = groups)
                refreshMemory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                memoryState = memoryState.copy(notice = appContext.getString(R.string.memory_external_error))
            } finally {
                memoryState = memoryState.copy(externalMemoryBusy = false)
            }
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

    fun saveMemory() {
        if (!memoryState.canSave) return
        val target = memoryState.draft
        memoryState = memoryState.copy(isSaving = true, notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching { AgentMemoryRepository.replaceAll(target) }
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
            runCatching { AgentMemoryRepository.replaceAll("") }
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

    fun editPerson() {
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
        memoryState = memoryState.copy(personDraftName = value.take(100))
    }

    fun updatePersonAddress(value: String) {
        memoryState = memoryState.copy(personDraftAddress = value.take(100))
    }

    fun updatePersonRelation(value: String) {
        memoryState = memoryState.copy(personDraftRelation = value.take(240))
    }

    fun updatePersonNote(value: String) {
        memoryState = memoryState.copy(personDraftNote = value.take(2_000))
    }

    fun updatePersonWeight(value: Int) {
        memoryState = memoryState.copy(personDraftWeight = value.coerceIn(0, 100))
    }

    fun savePerson() {
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val repository = MemoryPersonRepository.get(appContext)
                val current = repository.ensureDefault(MemoryOwnerKey.Assistant)
                repository.upsert(
                    current.copy(
                        displayName = memoryState.personDraftName.trim(),
                        addressName = memoryState.personDraftAddress.trim(),
                        relationLabel = memoryState.personDraftRelation.trim(),
                        note = memoryState.personDraftNote.trim(),
                        weight = memoryState.personDraftWeight,
                        weightSource = "manual",
                        weightBand = weightBand(memoryState.personDraftWeight),
                    ),
                )
            }
            withContext(Dispatchers.Main) {
                memoryState = memoryState.copy(
                    isEditingPerson = result.isFailure,
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.memory_person_saved
                        else R.string.memory_person_save_failed,
                    ),
                )
            }
            if (result.isSuccess) refreshMemory()
        }
    }

    private fun weightBand(weight: Int): String = when {
        weight >= 80 -> "intimate"
        weight >= 60 -> "close"
        weight >= 40 -> "familiar"
        weight >= 20 -> "acquaintance"
        else -> "stranger"
    }

    fun exportAuditTo(uri: String) {
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val output = appContext.contentResolver.openOutputStream(android.net.Uri.parse(uri))
                    ?: error("audit_export_open_failed")
                output.use { stream ->
                    stream.write(
                        MemoryArchiveRepository.get(appContext)
                            .exportAudit(MemoryOwnerKey.Assistant)
                            .toByteArray(Charsets.UTF_8),
                    )
                }
            }
            withContext(Dispatchers.Main) {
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
        scope.launch(Dispatchers.IO) {
            val cleared = runCatching {
                MemoryRepository.get(appContext).clearInjections(MemoryOwnerKey.Assistant)
            }.getOrDefault(0)
            withContext(Dispatchers.Main) {
                memoryState = memoryState.copy(
                    notice = appContext.getString(R.string.memory_audit_cleared, cleared),
                )
            }
            refreshMemory()
        }
    }

    fun acceptProposal(proposalId: String) {
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                MemoryRepository.get(appContext)
                    .acceptProposal(MemoryOwnerKey.Assistant, proposalId)
            }.getOrNull()
            val accepted = result is ai.xiaole.app.agent.memory.core.MemoryWriteResult.Committed ||
                result is ai.xiaole.app.agent.memory.core.MemoryWriteResult.Replayed
            withContext(Dispatchers.Main) {
                memoryState = memoryState.copy(
                    notice = appContext.getString(
                        if (accepted) R.string.memory_proposal_accepted
                        else R.string.memory_proposal_accept_failed,
                    ),
                )
            }
            refreshMemory()
        }
    }

    fun rejectProposal(proposalId: String) {
        scope.launch(Dispatchers.IO) {
            val rejected = runCatching {
                MemoryRepository.get(appContext)
                    .rejectProposal(MemoryOwnerKey.Assistant, proposalId)
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                memoryState = memoryState.copy(
                    notice = appContext.getString(
                        if (rejected) R.string.memory_proposal_rejected
                        else R.string.memory_proposal_reject_failed,
                    ),
                )
            }
            refreshMemory()
        }
    }

    fun exportTo(uri: String) {
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val output = appContext.contentResolver.openOutputStream(android.net.Uri.parse(uri))
                    ?: error("memory_export_open_failed")
                output.use { stream ->
                    stream.write(
                        MemoryArchiveRepository.get(appContext)
                            .export(MemoryOwnerKey.Assistant)
                            .toByteArray(Charsets.UTF_8),
                    )
                }
            }
            withContext(Dispatchers.Main) {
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
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val input = appContext.contentResolver.openInputStream(android.net.Uri.parse(uri))
                    ?: error("memory_import_open_failed")
                val text = input.use { stream -> stream.readBytes().toString(Charsets.UTF_8) }
                MemoryArchiveRepository.get(appContext)
                    .import(MemoryOwnerKey.Assistant, text)
            }
            withContext(Dispatchers.Main) {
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
            }
            if (result.isSuccess) refreshMemory()
        }
    }

    fun forgetStructuredFact(atomId: String, revision: Int) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                MemoryRepository.get(appContext).forget(MemoryOwnerKey.Assistant, atomId, revision)
            }.fold(
                onSuccess = { forgotten ->
                    withContext(Dispatchers.Main) {
                        memoryState = memoryState.copy(
                            notice = appContext.getString(
                                if (forgotten) R.string.memory_fact_forgotten else R.string.memory_fact_forget_failed,
                            ),
                        )
                    }
                    if (forgotten) refreshMemory()
                },
                onFailure = { failure ->
                    AndroidAgentLogger.warnThrottled("memory_fact_forget_failed") {
                        "Memory fact forget failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        memoryState = memoryState.copy(notice = appContext.getString(R.string.memory_fact_forget_failed))
                    }
                },
            )
        }
    }

    fun summarizeNow() {
        if (memoryState.isSummarizing) return
        val conversationId = currentConversationId()
        if (conversationId.isNullOrBlank()) {
            memoryState = memoryState.copy(notice = appContext.getString(R.string.memory_summary_need_conversation))
            return
        }
        memoryState = memoryState.copy(isSummarizing = true, notice = null)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val model = RuntimeConfigRepository.currentRuntimeConfig()?.model.orEmpty()
                val roleplayJson = XiaoleDatabase.get(appContext).conversationDao().roleplayJson(conversationId)
                val owner = MemoryOwners.forRoleplayJson(roleplayJson)
                ai.xiaole.app.agent.memory.assertions.MemorySummaryService.get(appContext)
                    .summarizeConversation(owner, conversationId, model)
            }.fold(
                onSuccess = { result ->
                    withContext(Dispatchers.Main) {
                        memoryState = memoryState.copy(
                            isSummarizing = false,
                            notice = appContext.getString(
                                if (result == null) R.string.memory_summary_no_new
                                else R.string.memory_summary_done,
                            ),
                        )
                    }
                    refreshMemory()
                },
                onFailure = { failure ->
                    AndroidAgentLogger.warnThrottled("memory_summary_manual_failed") {
                        "Manual memory summary failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        memoryState = memoryState.copy(
                            isSummarizing = false,
                            notice = appContext.getString(R.string.memory_summary_failed),
                        )
                    }
                },
            )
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
