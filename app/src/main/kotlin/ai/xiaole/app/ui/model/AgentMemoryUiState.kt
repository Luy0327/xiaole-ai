package ai.xiaole.app.ui.model

import androidx.compose.runtime.Immutable
import ai.xiaole.app.data.repository.AgentMemoryStore

@Immutable
data class StructuredFactUi(
    val atomId: String,
    val revision: Int,
    val text: String,
    val pinned: Boolean,
    val kind: String = "",
)

@Immutable
data class MemoryTimelineItemUi(
    val sourceId: String,
    val eventType: String,
    val content: String,
    val occurredAt: Long?,
    val layer: String,
)

@Immutable
data class MemoryRecallItemUi(
    val atomId: String,
    val revision: Int,
    val text: String,
    val layer: String,
    val score: Double,
)

@Immutable
data class MemoryRecallPreviewUi(
    val intent: String,
    val orderedLayers: List<String>,
    val keywordCandidateCount: Int,
    val vectorCandidateCount: Int,
    val routingEnabled: Boolean,
    val items: List<MemoryRecallItemUi>,
    val comparisonItems: List<MemoryRecallItemUi>,
)

@Immutable
data class MemoryDomainConsentUi(
    val domain: String,
    val enabled: Boolean,
    val retentionDays: Int,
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
data class LocalMemoryEmbeddingUiState(
    val phase: String = "available",
    val installed: Boolean = false,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
    val indexedAtoms: Int = 0,
    val totalAtoms: Int = 0,
    val errorCode: String? = null,
)

@Immutable
data class AgentMemoryUiState(
    val scope: MemoryScopeUi = MemoryScopeUi.Assistant,
    val availableRoleScope: MemoryScopeUi? = null,
    val enabled: Boolean = true,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSummarizing: Boolean = false,
    val isMaintaining: Boolean = false,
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
    val memoryTimeline: List<MemoryTimelineItemUi> = emptyList(),
    val memorySearchQuery: String = "",
    val isMemorySearching: Boolean = false,
    val isCorrectingMemory: Boolean = false,
    val isPolicyUpdating: Boolean = false,
    val layeredRecallEnabled: Boolean = false,
    val localEmbedding: LocalMemoryEmbeddingUiState = LocalMemoryEmbeddingUiState(),
    val memoryDomainConsents: List<MemoryDomainConsentUi> = emptyList(),
    val remoteReflectEventsEnabled: Boolean = false,
    val memoryRecallPreview: MemoryRecallPreviewUi? = null,
    val proposals: List<MemoryProposalUi> = emptyList(),
    val auditInjections: List<String> = emptyList(),
    val auditChanges: List<String> = emptyList(),
    val injectionCount7d: Int = 0,
    val notice: String? = null,
) {
    val readOnly: Boolean get() = scope.isReadOnly
    val hasUnsavedChanges: Boolean get() = draft != savedContent
    val canSave: Boolean
        get() = !readOnly && !isLoading && !isSaving && hasUnsavedChanges &&
            draftBytes <= maxBytes
}
