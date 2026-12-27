package io.github.luy.xiaoleai.ui.screens.plugins

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.library.ManagedGroup
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.PreferenceGroupItem
import io.github.luy.xiaoleai.ui.components.plugin.PluginActionHost
import io.github.luy.xiaoleai.ui.navigation.AppRoute
import io.github.luy.xiaoleai.ui.components.TopBarActionButton
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.model.AgentSkillsAction
import io.github.luy.xiaoleai.ui.model.AgentSkillsUiState
import io.github.luy.xiaoleai.ui.model.SkillItemUi
import io.github.luy.xiaoleai.ui.model.canDeletePlugin
import io.github.luy.xiaoleai.ui.screens.library.CreateManagedGroupDialog
import io.github.luy.xiaoleai.ui.screens.library.ManagedGroupHeader
import io.github.luy.xiaoleai.ui.screens.library.MoveManagedItemDialog
import io.github.luy.xiaoleai.ui.screens.skills.SkillInstallDialogs
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PluginsScreen(
    onNavigate: (AppRoute) -> Unit,
    state: AgentSkillsUiState,
    groups: List<ManagedGroup>,
    groupBusy: Boolean,
    groupNotice: String?,
    onCreateGroup: (String) -> Unit,
    onMoveGroup: (String, Int) -> Unit,
    onMovePluginToGroup: (String, String) -> Unit,
    onImportPlugin: (String) -> Unit,
    onExportPlugin: (String, String) -> Unit,
    onAction: (AgentSkillsAction) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenHub: () -> Unit = {},
    onBack: () -> Unit,
) {
    val haptics = rememberMapleHaptics()
    val operationPending = state.isImporting || state.busySkillId != null || state.isUpdatingGroups || groupBusy
    val plugins = remember(state.skills) { state.skills.filter { it.installed } }
    var deleteTarget by remember { mutableStateOf<SkillItemUi?>(null) }
    var retainedDeleteTarget by remember { mutableStateOf<SkillItemUi?>(null) }
    if (deleteTarget != null) retainedDeleteTarget = deleteTarget
    var showCreateGroup by rememberSaveable { mutableStateOf(false) }
    var moveTarget by remember { mutableStateOf<SkillItemUi?>(null) }
    var collapsedGroups by rememberSaveable { mutableStateOf(emptyList<String>()) }

    var exportingId by remember { mutableStateOf<String?>(null) }
    val zipExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { onExportPlugin(exportingId.orEmpty(), it.toString()) }
        exportingId = null
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportPlugin(uri.toString())
    }

    val groupedIds = remember(groups) { groups.flatMap { it.memberIds }.toSet() }
    val ungrouped = plugins.filter { it.id !in groupedIds }
    val groupsWithMembers = remember(groups, plugins) {
        val byId = plugins.associateBy { it.id }
        groups.map { group -> group to group.memberIds.mapNotNull(byId::get) }
    }

    PluginActionHost {
        PluginSections(
            onNavigate = onNavigate,
            onBack = onBack,
            extensionActions = {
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
            extensionOverlay = {
                val overlayBackdrop = currentGlassOverlayBackdrop()
                val activeDelete = deleteTarget ?: retainedDeleteTarget
                SkillInstallDialogs(state = state, onAction = onAction)
                CreateManagedGroupDialog(
                    show = showCreateGroup,
                    groups = groups,
                    enabled = !operationPending,
                    onDismiss = { showCreateGroup = false },
                    onCreate = { name ->
                        showCreateGroup = false
                        onCreateGroup(name)
                    },
                )
                MoveManagedItemDialog(
                    itemName = moveTarget?.name,
                    currentGroupId = moveTarget?.id?.let { id -> groups.firstOrNull { id in it.memberIds }?.id },
                    groups = groups,
                    enabled = !operationPending,
                    onDismiss = { moveTarget = null },
                    onMove = { groupId ->
                        moveTarget?.let { plugin -> onMovePluginToGroup(plugin.id, groupId) }
                        moveTarget = null
                    },
                )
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
            if (state.isLoading && plugins.isEmpty()) {
                item(key = "plugin_loading") {
                    MapleLoadingState(
                        text = stringResource(R.string.maple_state_loading),
                        modifier = mapleAnimateItem(),
                    )
                }
            } else if (plugins.isEmpty()) {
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
                groupsWithMembers.forEachIndexed { groupIndex, (group, members) ->
                    val expanded = group.id !in collapsedGroups
                    item(key = "plugin_group:${group.id}", contentType = "plugin_group_header") {
                        PreferenceGroupItem(
                            isFirst = true,
                            isLast = !expanded || members.isEmpty(),
                            modifier = mapleAnimateItem(),
                        ) {
                            ManagedGroupHeader(
                                group = group,
                                memberCount = members.size,
                                expanded = expanded,
                                enabled = !operationPending,
                                canMoveUp = groupIndex > 0,
                                canMoveDown = groupIndex < groupsWithMembers.lastIndex,
                                onExpand = {
                                    collapsedGroups = if (expanded) collapsedGroups + group.id else collapsedGroups - group.id
                                },
                                onMove = { offset -> onMoveGroup(group.id, offset) },
                            )
                        }
                    }
                    if (expanded && members.isEmpty()) {
                        item(key = "plugin_group_empty:${group.id}") {
                            PreferenceGroupItem(
                                isFirst = false,
                                isLast = true,
                                modifier = mapleAnimateItem(),
                            ) {
                                Text(
                                    text = stringResource(R.string.maple_managed_group_empty),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.fillMaxWidth().padding(MapleDimens.CardContentPadding),
                                )
                            }
                        }
                    }
                    if (expanded) {
                        itemsIndexed(members, key = { _, plugin -> "plugin:${plugin.id}" }, contentType = { _, _ -> "plugin" }) { index, plugin ->
                            PreferenceGroupItem(
                                isFirst = false,
                                isLast = index == members.lastIndex,
                                modifier = mapleAnimateItem(),
                            ) {
                                PluginSwitchRow(
                                    plugin = plugin,
                                    enabled = !operationPending,
                                    onToggle = { enabled ->
                                        haptics.toggle(enabled)
                                        onAction(AgentSkillsAction.ToggleSkill(plugin.id, enabled))
                                    },
                                    onExport = if (plugin.canDeletePlugin) {
                                        { exportingId = plugin.id; zipExporter.launch("${plugin.name}.zip") }
                                    } else null,
                                    onMove = if (plugin.canDeletePlugin) ({ moveTarget = plugin }) else null,
                                    onDelete = if (plugin.canDeletePlugin) ({ deleteTarget = plugin }) else null,
                                )
                            }
                        }
                    }
                }
                if (ungrouped.isNotEmpty()) {
                    item(key = "plugin_ungrouped_title") {
                        SmallTitle(
                            text = stringResource(R.string.maple_managed_group_ungrouped),
                            modifier = mapleAnimateItem(),
                        )
                    }
                    itemsIndexed(ungrouped, key = { _, p -> "plugin:${p.id}" }, contentType = { _, _ -> "plugin" }) { index, plugin ->
                        PreferenceGroupItem(
                            isFirst = index == 0,
                            isLast = index == ungrouped.lastIndex,
                            modifier = mapleAnimateItem(),
                        ) {
                            PluginSwitchRow(
                                plugin = plugin,
                                enabled = !operationPending,
                                onToggle = { enabled ->
                                    haptics.toggle(enabled)
                                    onAction(AgentSkillsAction.ToggleSkill(plugin.id, enabled))
                                },
                                onExport = if (plugin.canDeletePlugin) {
                                    { exportingId = plugin.id; zipExporter.launch("${plugin.name}.zip") }
                                } else null,
                                onMove = if (plugin.canDeletePlugin) ({ moveTarget = plugin }) else null,
                                onDelete = if (plugin.canDeletePlugin) ({ deleteTarget = plugin }) else null,
                            )
                        }
                    }
                }
            }

            settingsGroup(key = "plugin-import-export", titleRes = R.string.maple_plugin_transfer_title) {
                MapleArrowPreference(
                    title = stringResource(R.string.maple_plugin_import_zip),
                    summary = stringResource(R.string.maple_plugin_import_zip_summary),
                    icon = MapleIcons.Import,
                    onClick = {
                        if (!operationPending) {
                            haptics.click()
                            zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        }
                    },
                )

            }
            settingsGroup(key = "plugin-group-settings", titleRes = R.string.maple_managed_group_settings) {
                MapleArrowPreference(
                    title = stringResource(R.string.maple_managed_group_create),
                    summary = stringResource(R.string.maple_plugin_group_create_summary),
                    icon = Icons.Rounded.Folder,
                    onClick = {
                        if (!operationPending) {
                            haptics.click()
                            showCreateGroup = true
                        }
                    },
                )
            }

            if (groupNotice != null) {
                item(key = "plugin_group_error") {
                    MapleInlineError(message = groupNotice, modifier = Modifier.padding(horizontal = MapleDimens.CardContentPadding))
                }
            }
        }
    }
}
