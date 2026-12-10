package ai.xiaole.app.ui.model

import androidx.compose.runtime.Immutable

@Immutable
data class CompanionCreativeProjectUi(
    val id: String,
    val title: String,
    val workType: String,
    val status: String,
    val currentChars: Int,
    val targetChars: Int,
    val updatedAt: Long,
)

@Immutable
data class CompanionTogetherUi(
    val mode: String,
    val state: String,
    val startedAt: Long,
    val updatedAt: Long,
    val goal: String,
    val progress: String,
    val currentStep: String,
    val mediaTitle: String,
    val note: String,
)

@Immutable
data class CompanionStudioUiState(
    val isLoading: Boolean = true,
    val isAvailable: Boolean = false,
    val projects: List<CompanionCreativeProjectUi> = emptyList(),
    val together: CompanionTogetherUi? = null,
)
