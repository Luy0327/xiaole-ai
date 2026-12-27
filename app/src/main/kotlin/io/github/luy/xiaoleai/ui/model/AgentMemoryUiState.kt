package io.github.luy.xiaoleai.ui.model

import androidx.compose.runtime.Immutable
import io.github.luy.xiaoleai.data.repository.AgentMemoryStore

@Immutable
data class AgentMemoryUiState(
    val enabled: Boolean = true,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val draft: String = "",
    val savedContent: String = "",
    val draftBytes: Int = 0,
    val maxBytes: Int = AgentMemoryStore.MAX_FILE_BYTES,
    val coreBudgetChars: Int = 8_000,
    val notice: String? = null,
    val loadError: String? = null,
    val autoUpdate: Boolean = false,
) {
    val hasUnsavedChanges: Boolean get() = draft != savedContent
    val canSave: Boolean
        get() = !isLoading && loadError == null && !isSaving && hasUnsavedChanges &&
            draftBytes <= maxBytes
}
