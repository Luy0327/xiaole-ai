package ai.xiaole.app.ui.model

import ai.xiaole.app.data.model.ReasoningEffort

sealed interface AgentHomeAction {
    data object LoadEarlierMessages : AgentHomeAction
    data class HistoryViewportChanged(val atLatest: Boolean) : AgentHomeAction
    data object RetryConversationLoad : AgentHomeAction
    data object CompactContext : AgentHomeAction
    data class ReasoningEffortChanged(val effort: ReasoningEffort) : AgentHomeAction
    data class ModelSelected(val modelId: String) : AgentHomeAction
    data class SubmitMessage(val text: String) : AgentHomeAction
    data class InterruptAndSubmitMessage(val text: String) : AgentHomeAction
    data class SteerQueuedMessage(val id: String) : AgentHomeAction
    data class RecallQueuedMessage(val id: String, val currentDraftText: String) : AgentHomeAction
    data class RemoveQueuedMessage(val id: String) : AgentHomeAction
    data object StopRun : AgentHomeAction
    data class ImageAttached(val uri: String) : AgentHomeAction
    data class RemoveImage(val id: String) : AgentHomeAction
    data class FilesAttached(val uris: List<String>) : AgentHomeAction
    data class FolderAttached(val uri: String) : AgentHomeAction
    data class FilePathAttached(val path: String) : AgentHomeAction
    data class RemoveFileReference(val id: String) : AgentHomeAction
    data class EditMessage(val id: String) : AgentHomeAction
    data object CancelMessageEdit : AgentHomeAction
    data class DeleteMessage(val id: String) : AgentHomeAction
    data class RegenerateMessage(val id: String) : AgentHomeAction
    data class BranchConversation(val conversationId: String, val messageId: String) : AgentHomeAction
    data class SelectReplyCandidate(val id: String, val index: Int) : AgentHomeAction
    data object OpenCapabilities : AgentHomeAction
    data object OpenSkills : AgentHomeAction
    data object OpenPermissions : AgentHomeAction
    data object OpenSystemEnhance : AgentHomeAction
    data object OpenSettings : AgentHomeAction
    data object OpenBrowser : AgentHomeAction
    data object ExpandRunTrace : AgentHomeAction
}

sealed interface AgentSkillsAction {
    data object NavigateBack : AgentSkillsAction
    data class ImportZip(val uri: String) : AgentSkillsAction
    data object ConfirmZipReplacement : AgentSkillsAction
    data object CancelZipReplacement : AgentSkillsAction
    data object DismissNotice : AgentSkillsAction
    data class ToggleSkill(val skillId: String, val enabled: Boolean) : AgentSkillsAction
    data class DeleteSkill(val skillId: String) : AgentSkillsAction
    data class ReinstallBuiltin(val skillId: String) : AgentSkillsAction
}

sealed interface AgentMemoryAction {
    data object NavigateBack : AgentMemoryAction
    data class SelectScope(val scope: MemoryScopeUi) : AgentMemoryAction
    data class ToggleEnabled(val enabled: Boolean) : AgentMemoryAction
    data class DraftChanged(val content: String) : AgentMemoryAction
    data object Save : AgentMemoryAction
    data object Clear : AgentMemoryAction
    data object Summarize : AgentMemoryAction
    data object MaintainMemory : AgentMemoryAction
    data object EditPerson : AgentMemoryAction
    data object CancelPersonEdit : AgentMemoryAction
    data class PersonNameChanged(val value: String) : AgentMemoryAction
    data class PersonAddressChanged(val value: String) : AgentMemoryAction
    data class PersonRelationChanged(val value: String) : AgentMemoryAction
    data class PersonNoteChanged(val value: String) : AgentMemoryAction
    data class PersonWeightChanged(val value: Int) : AgentMemoryAction
    data object SavePerson : AgentMemoryAction
    data class ExportTo(val uri: String) : AgentMemoryAction
    data class ImportFrom(val uri: String) : AgentMemoryAction
    data class ExportAuditTo(val uri: String) : AgentMemoryAction
    data object ClearAudit : AgentMemoryAction
    data class AcceptProposal(val proposalId: String) : AgentMemoryAction
    data class RejectProposal(val proposalId: String) : AgentMemoryAction
    data class ForgetStructuredFact(val atomId: String, val revision: Int) : AgentMemoryAction
    data class SearchMemory(val query: String) : AgentMemoryAction
    data class SetMemoryDomainEnabled(val domain: String, val enabled: Boolean) : AgentMemoryAction
    data class SetRemoteReflectEventsEnabled(val enabled: Boolean) : AgentMemoryAction
    data class ToggleLayeredRecall(val enabled: Boolean) : AgentMemoryAction
    data object DownloadLocalEmbeddingModel : AgentMemoryAction
    data object RemoveLocalEmbeddingModel : AgentMemoryAction
    data class CorrectStructuredFact(val atomId: String, val revision: Int, val text: String) : AgentMemoryAction
    data class ConfigureExternalSource(val type: String, val enabled: Boolean? = null, val autoAccept: Boolean? = null) : AgentMemoryAction
    data object SyncExternalSources : AgentMemoryAction
    data class ForgetExternalSource(val sourceId: String) : AgentMemoryAction
    data object ForgetExternalAdapter : AgentMemoryAction
    data object DismissNotice : AgentMemoryAction
}

sealed interface CompanionLifeAction {
    data object NavigateBack : CompanionLifeAction
    data class TogglePlan(val planId: String) : CompanionLifeAction
    data object WriteJournal : CompanionLifeAction
    data object DismissNotice : CompanionLifeAction
}

sealed interface CompanionRelationshipAction {
    data object NavigateBack : CompanionRelationshipAction
    data class NicknameChanged(val value: String) : CompanionRelationshipAction
    data class RelationChanged(val value: String) : CompanionRelationshipAction
    data class InteractionChanged(val value: String) : CompanionRelationshipAction
    data class BoundaryChanged(val value: String) : CompanionRelationshipAction
    data class BirthdayChanged(val value: String) : CompanionRelationshipAction
    data object SaveProfile : CompanionRelationshipAction
    data class AnniversaryLabelChanged(val value: String) : CompanionRelationshipAction
    data class AnniversaryDateChanged(val value: String) : CompanionRelationshipAction
    data object AddAnniversary : CompanionRelationshipAction
    data object SendProactive : CompanionRelationshipAction
    data class ToggleProactive(val enabled: Boolean) : CompanionRelationshipAction
    data class ProactiveIntensityChanged(val intensity: Int) : CompanionRelationshipAction
    data class QuietStartChanged(val hour: Int) : CompanionRelationshipAction
    data class QuietEndChanged(val hour: Int) : CompanionRelationshipAction
    data class ToggleInAppDelivery(val enabled: Boolean) : CompanionRelationshipAction
    data class ToggleVoiceDelivery(val enabled: Boolean) : CompanionRelationshipAction
    data class DailyBudgetChanged(val budget: Int) : CompanionRelationshipAction
    data class MinIntervalChanged(val hours: Int) : CompanionRelationshipAction
    data object OpenProactiveSettings : CompanionRelationshipAction
    data object DismissNotice : CompanionRelationshipAction
}

sealed interface CompanionPersonMemoryAction {
    data object NavigateBack : CompanionPersonMemoryAction
    data class MergePerson(val userId: String) : CompanionPersonMemoryAction
    data class RecallQueryChanged(val value: String) : CompanionPersonMemoryAction
    data object RunRecall : CompanionPersonMemoryAction
    data class Forget(val atomId: String, val revision: Int) : CompanionPersonMemoryAction
    data class QueryChanged(val value: String) : CompanionPersonMemoryAction
    data class SortChanged(val sort: PersonSortUi) : CompanionPersonMemoryAction
    data class SelectPerson(val userId: String) : CompanionPersonMemoryAction
    data object ClosePerson : CompanionPersonMemoryAction
    data class NameChanged(val value: String) : CompanionPersonMemoryAction
    data class AddressChanged(val value: String) : CompanionPersonMemoryAction
    data class RelationChanged(val value: String) : CompanionPersonMemoryAction
    data class NoteChanged(val value: String) : CompanionPersonMemoryAction
    data class WeightChanged(val weight: Int) : CompanionPersonMemoryAction
    data object SavePerson : CompanionPersonMemoryAction
    data object ReturnWeightToAuto : CompanionPersonMemoryAction
    data object RemoveCard : CompanionPersonMemoryAction
    data object DismissNotice : CompanionPersonMemoryAction
}
