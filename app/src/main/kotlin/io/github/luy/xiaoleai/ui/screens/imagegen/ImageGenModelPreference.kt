package io.github.luy.xiaoleai.ui.screens.imagegen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.Model
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference

@Composable
internal fun ImageGenModelPreference(
    models: List<Model>,
    currentModel: String,
    enabled: Boolean,
    onSelected: (String) -> Unit,
    allowCustom: Boolean = true,
) {
    val custom = stringResource(R.string.imagegen_preset_custom_model)
    val selected = models.indexOfFirst { it.modelId == currentModel.trim() }
    val labels = models.map { model ->
        if (model.displayName == model.modelId) model.modelId else "${model.displayName} (${model.modelId})"
    } + if (allowCustom) listOf(custom) else emptyList()
    GlassDropdownPreference(
        title = stringResource(R.string.maple_imagegen_available_models),
        items = labels,
        selectedIndex = if (selected >= 0) selected else if (allowCustom) models.size else 0,
        onSelectedIndexChange = { index -> models.getOrNull(index)?.let { onSelected(it.modelId) } },
        enabled = enabled,
        backdrop = currentGlassOverlayBackdrop(),
    )
}
