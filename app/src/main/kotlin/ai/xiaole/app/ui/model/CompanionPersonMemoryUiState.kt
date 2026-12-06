package ai.xiaole.app.ui.model

import androidx.compose.runtime.Immutable

@Immutable
data class PersonFactUi(
    val atomId: String,
    val revision: Int,
    val text: String,
    val pinned: Boolean,
    val kind: String,
    val dimension: String,
)

@Immutable
data class PersonSummaryUi(
    val summaryId: String,
    val content: String,
    val state: String,
    val windowEnd: Long,
)

@Immutable
data class PersonAnniversaryUi(
    val label: String,
    val month: Int,
    val day: Int,
)

@Immutable
data class PersonProfileUi(
    val userId: String,
    val displayName: String,
    val relationLabel: String,
    val weight: Int,
)

@Immutable
data class CompanionPersonMemoryUiState(
    val isLoading: Boolean = true,
    val ownerLabel: String = "",
    val facts: List<PersonFactUi> = emptyList(),
    val summaries: List<PersonSummaryUi> = emptyList(),
    val anniversaries: List<PersonAnniversaryUi> = emptyList(),
    val people: List<PersonProfileUi> = emptyList(),
    val recallQuery: String = "",
    val recallResults: List<String> = emptyList(),
    val isTestingRecall: Boolean = false,
    val notice: String? = null,
)
