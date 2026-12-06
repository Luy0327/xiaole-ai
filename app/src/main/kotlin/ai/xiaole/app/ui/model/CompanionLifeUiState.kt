package ai.xiaole.app.ui.model

import androidx.compose.runtime.Immutable

@Immutable
data class CompanionLifePlanUi(
    val planId: String,
    val title: String,
    val done: Boolean,
)

@Immutable
data class CompanionLifeUiState(
    val isLoading: Boolean = true,
    val isWritingJournal: Boolean = false,
    val ownerLabel: String = "",
    val energy: Int = 60,
    val mood: Int = 60,
    val fatigue: Int = 0,
    val sleepState: String = "awake",
    val plans: List<CompanionLifePlanUi> = emptyList(),
    val diary: String = "",
    val dream: String = "",
    val growth: List<String> = emptyList(),
    val notice: String? = null,
)

@Immutable
data class CompanionAnniversaryUi(
    val label: String,
    val month: Int,
    val day: Int,
)

@Immutable
data class CompanionRelationshipUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSending: Boolean = false,
    val ownerLabel: String = "",
    val nickname: String = "",
    val relationLabel: String = "",
    val interaction: String = "",
    val boundary: String = "",
    val birthday: String = "",
    val anniversaries: List<CompanionAnniversaryUi> = emptyList(),
    val recentContacts: List<String> = emptyList(),
    val relationshipChanges: List<String> = emptyList(),
    val draftLabel: String = "",
    val draftDate: String = "",
    val proactiveEnabled: Boolean = true,
    val proactiveIntensity: Int = 1,
    val inAppDelivery: Boolean = true,
    val voiceDelivery: Boolean = false,
    val notice: String? = null,
)
