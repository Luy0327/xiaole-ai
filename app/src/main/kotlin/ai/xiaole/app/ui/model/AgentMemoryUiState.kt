package ai.xiaole.app.ui.model

import androidx.compose.runtime.Immutable
import ai.xiaole.app.data.repository.AgentMemoryStore

@Immutable
data class StructuredFactUi(
    val atomId: String,
    val revision: Int,
    val text: String,
    val pinned: Boolean,
)

@Immutable
data class MemoryProposalUi(
    val proposalId: String,
    val text: String,
    val confidence: Double,
)

@Immutable
data class ExternalMemorySourceUi(
    val id: String,
    val text: String,
    val occurredAt: Long?,
)

@Immutable
data class ExternalMemoryGroupUi(
    val type: String,
    val enabled: Boolean,
    val autoAccept: Boolean,
    val lastSyncAt: Long?,
    val status: String,
    val errorCode: String?,
    val sources: List<ExternalMemorySourceUi>,
)

@Immutable
data class AgentMemoryUiState(
    val enabled: Boolean = true,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSummarizing: Boolean = false,
    val externalMemoryGroups: List<ExternalMemoryGroupUi> = emptyList(),
    val externalMemoryBusy: Boolean = false,
    val draft: String = "",
    val savedContent: String = "",
    val draftBytes: Int = 0,
    val maxBytes: Int = AgentMemoryStore.MAX_FILE_BYTES,
    val coreBudgetChars: Int = 8_000,
    val personName: String = "",
    val personRelation: String = "",
    val personWeight: Int = 0,
    val personAddress: String = "",
    val personNote: String = "",
    val isEditingPerson: Boolean = false,
    val personDraftName: String = "",
    val personDraftAddress: String = "",
    val personDraftRelation: String = "",
    val personDraftNote: String = "",
    val personDraftWeight: Int = 0,
    val structuredFacts: List<String> = emptyList(),
    val structuredFactItems: List<StructuredFactUi> = emptyList(),
    val proposals: List<MemoryProposalUi> = emptyList(),
    val auditInjections: List<String> = emptyList(),
    val auditChanges: List<String> = emptyList(),
    val injectionCount7d: Int = 0,
    val notice: String? = null,
) {
    val hasUnsavedChanges: Boolean get() = draft != savedContent
    val canSave: Boolean
        get() = !isLoading && !isSaving && hasUnsavedChanges &&
            draftBytes <= maxBytes
}
