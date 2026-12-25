package io.github.luy.xiaoleai.ui.screens.plugins

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.PreferenceGroupItem
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.TopBarActionButton
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.model.AgentSkillsAction
import io.github.luy.xiaoleai.ui.model.AgentSkillsUiState
import io.github.luy.xiaoleai.ui.model.SkillItemUi
import io.github.luy.xiaoleai.ui.model.canDeletePlugin
import io.github.luy.xiaoleai.ui.screens.skills.SkillInstallDialogs
import io.github.luy.xiaoleai.ui.screens.skills.SkillSwitchRow
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.glass.GlassDialog

/** 插件页：只显示从插件库安装的扩展包（来源 plugin），与 Skills 页共用安装与启停流程。 */
@Composable
internal fun PluginsScreen(
    state: AgentSkillsUiState,
    onAction: (AgentSkillsAction) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenHub: () -> Unit = {},
    onBack: () -> Unit,
) {
    val haptics = rememberMapleHaptics()
    val operationPending = state.isImporting || state.busySkillId != null || state.isUpdatingGroups
    val plugins = remember(state.skills) { state.skills.filter { it.installed } }
    var deleteTarget by remember { mutableStateOf<SkillItemUi?>(null) }
    var retainedDeleteTarget by remember { mutableStateOf<SkillItemUi?>(null) }
    if (deleteTarget != null) retainedDeleteTarget = deleteTarget

    ScaffoldPage(
        title = stringResource(R.string.route_plugins),
        onBack = onBack,
        actions = {
            TopBarActionButton(
                icon = MapleIcons.GridView,
                contentDescription = stringResource(R.string.community_center_entry),
                onClick = onOpenHub,
            )
            TopBarActionButton(
                icon = Icons.Rounded.Storefront,
                contentDescription = stringResource(R.string.maple_plugin_library_entry),
                onClick = onOpenLibrary,
            )
        },
        overlay = {
            val overlayBackdrop = currentGlassOverlayBackdrop()
            val activeDelete = deleteTarget ?: retainedDeleteTarget
            SkillInstallDialogs(state = state, onAction = onAction)
            GlassDialog(
                show = deleteTarget != null,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.maple_plugin_delete_title),
                summary = activeDelete?.let { stringResource(R.string.maple_plugin_delete_summary, it.name) },
                onDismissRequest = { deleteTarget = null },
                onDismissFinished = { if (deleteTarget == null) retainedDeleteTarget = null },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.maple_plugin_delete_confirm),
                    destructive = true,
                    confirmEnabled = !operationPending && activeDelete != null,
                    onCancel = { deleteTarget = null },
                    onConfirm = {
                        val target = activeDelete
                        deleteTarget = null
                        if (target != null) onAction(AgentSkillsAction.DeleteSkill(target.id))
                    },
                )
            }
        },
    ) {
        settingsGroup(key = "plugin-library") {
            MapleArrowPreference(
                title = stringResource(R.string.maple_plugin_library_entry),
                summary = stringResource(R.string.maple_plugin_library_entry_summary),
                icon = Icons.Rounded.Storefront,
                onClick = onOpenLibrary,
            )
        }

        if (plugins.isEmpty()) {
            item(key = "plugin_empty") {
                ListEmptyState(
                    title = stringResource(R.string.maple_plugin_empty_title),
                    summary = stringResource(R.string.maple_plugin_empty_summary),
                    icon = Icons.Rounded.Extension,
                    modifier = mapleAnimateItem(),
                )
            }
        } else {
            item(key = "plugin_installed_title") {
                SmallTitle(
                    text = stringResource(R.string.maple_plugin_installed_count, plugins.size),
                    modifier = mapleAnimateItem(),
                )
            }
            itemsIndexed(
                plugins,
                key = { _, plugin -> "plugin:${plugin.id}" },
                contentType = { _, _ -> "plugin" },
            ) { index, plugin ->
                PreferenceGroupItem(
                    isFirst = index == 0,
                    isLast = index == plugins.lastIndex,
                    modifier = mapleAnimateItem(),
                ) {
                    SkillSwitchRow(
                        skill = plugin,
                        enabled = !operationPending,
                        onToggle = { enabled ->
                            haptics.toggle(enabled)
                            onAction(AgentSkillsAction.ToggleSkill(plugin.id, enabled))
                        },
                        onDelete = if (plugin.canDeletePlugin) ({ deleteTarget = plugin }) else null,
                    )
                }
            }
        }

        if (state.skills.isEmpty() && state.isLoading) {
            item(key = "plugin_loading") {
                MapleLoadingState(
                    text = stringResource(R.string.maple_state_loading),
                    modifier = mapleAnimateItem(),
                )
            }
        }
    }
}
