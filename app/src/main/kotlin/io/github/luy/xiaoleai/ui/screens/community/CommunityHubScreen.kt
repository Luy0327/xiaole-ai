package io.github.luy.xiaoleai.ui.screens.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.library.CommunityArtifactTask
import io.github.luy.xiaoleai.data.library.CommunityCatalogIndex
import io.github.luy.xiaoleai.data.library.CommunityItemKind
import io.github.luy.xiaoleai.data.library.CommunityItemManifest
import io.github.luy.xiaoleai.data.library.CommunityLibraryState
import io.github.luy.xiaoleai.data.library.LibraryLoad
import io.github.luy.xiaoleai.data.library.isBusy
import io.github.luy.xiaoleai.data.library.valueOrNull
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.PreferenceGroupItem
import io.github.luy.xiaoleai.ui.components.TopBarActionButton
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.SettingsIcon
import io.github.luy.xiaoleai.ui.components.maple.StatusText
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.components.maple.maplePressScale
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.screens.library.GitHubAccountPreference
import io.github.luy.xiaoleai.ui.screens.library.LibraryLazyList
import io.github.luy.xiaoleai.ui.screens.library.LibraryTabbedPage
import io.github.luy.xiaoleai.ui.screens.library.labelRes
import io.github.luy.xiaoleai.ui.screens.library.rememberCommunityLibraryStore
import io.github.luy.xiaoleai.data.library.CommunityLocalItem
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 社区中心主页：搜索、我的、2×3 分类入口、精选推荐与真实索引状态。
 *
 * 六类内容仍由各自“预览 / 我的”页维护；主页只负责聚合入口、搜索和快速下载。
 * 下载、校验与失败原因由 App 级 CommunityLibraryStore 持有，页面不做假进度。
 */
@Composable
internal fun CommunityHubScreen(
    localCounts: Map<CommunityItemKind, Int>,
    localItems: Map<CommunityItemKind, List<CommunityLocalItem>> = emptyMap(),
    onOpenKind: (CommunityItemKind) -> Unit,
    onOpenAccounts: () -> Unit,
    onInstallSkillArchive: (java.io.File) -> Unit,
    onImportCharacter: (java.io.File) -> Unit,
    onAddMcpConfiguration: suspend (io.github.luy.xiaoleai.data.model.McpServerSetting) -> Unit,
    onInstallModule: (java.io.File) -> Unit,
    onInstallPluginArchive: (java.io.File) -> Unit,
    onBack: () -> Unit,
) {
    val store = rememberCommunityLibraryStore()
    val state by store.state.collectAsStateWithLifecycle()
    val catalog = state.catalog
    val index = catalog.valueOrNull
    val listState = rememberLazyListState()
    var showMine by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val detail = index?.items?.firstOrNull { it.id == selectedId }
    val queryState = rememberTextFieldState()
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(queryState.text) {
        val next = queryState.text.toString()
        if (next != query) query = next
    }
    LaunchedEffect(store) {
        store.refreshCommunityCatalog(force = false)
        store.reloadSavedPrompts()
    }

    LibraryTabbedPage(
        title = stringResource(R.string.community_center_title),
        tabs = emptyList(),
        selectedTab = 0,
        onSelectTab = {},
        onBack = onBack,
        listStates = listOf(listState),
        actions = {
            TopBarActionButton(
                icon = Icons.Rounded.AccountCircle,
                contentDescription = if (showMine) {
                    stringResource(R.string.community_center_close)
                } else {
                    stringResource(R.string.community_center_tab_mine)
                },
                onClick = { showMine = !showMine },
            )
            TopBarActionButton(
                icon = MapleIcons.Refresh,
                contentDescription = stringResource(R.string.community_center_refresh),
                enabled = state.catalogConfigured && !catalog.isBusy(),
                onClick = { store.refreshCommunityCatalog() },
            )
        },
        overlay = {
            CommunityItemDetailDialog(
                item = detail,
                store = store,
                onInstallSkillArchive = onInstallSkillArchive,
                onImportCharacter = onImportCharacter,
                onAddMcpConfiguration = onAddMcpConfiguration,
                onInstallModule = onInstallModule,
                onInstallPluginArchive = onInstallPluginArchive,
                onDismiss = { selectedId = null },
            )
            if (showMine) {
                CommunityMineSheet(
                    state = state,
                    index = index,
                    localCounts = localCounts,
                    onOpenAccounts = {
                        showMine = false
                        onOpenAccounts()
                    },
                    onOpenKind = {
                        showMine = false
                        onOpenKind(it)
                    },
                    onDismiss = { showMine = false },
                )
            }
        },
    ) { _, contentPadding, scrollBehavior, sidePadding ->
        LibraryLazyList(listState, contentPadding, scrollBehavior, sidePadding) {
            item(key = "hub_search") {
                val itemModifier = mapleAnimateItem()
                    .fillMaxWidth()
                    .padding(horizontal = MapleDimens.PageHorizontal)
                    .padding(bottom = MapleDimens.GroupSpacing)
                GlassTextField(
                    state = queryState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = stringResource(R.string.community_center_search_hint),
                    useLabelAsPlaceholder = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.community_center_search_clear),
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { queryState.setTextAndPlaceCursorAtEnd("") },
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    },
                    modifier = itemModifier,
                )
            }
            hubBody(
                catalog = catalog,
                index = index,
                configured = state.catalogConfigured,
                localCounts = localCounts,
                query = query,
                task = state.artifactTask,
                localSearchItems = localItems.values.flatten(),
                onRetry = { store.refreshCommunityCatalog() },
                onOpenKind = onOpenKind,
                onOpenItem = { item -> selectedId = item.id },
            )
        }
    }
}

private fun LazyListScope.hubBody(
    catalog: LibraryLoad<CommunityCatalogIndex>,
    index: CommunityCatalogIndex?,
    configured: Boolean,
    localCounts: Map<CommunityItemKind, Int>,
    query: String,
    task: CommunityArtifactTask?,
    localSearchItems: List<CommunityLocalItem>,
    onRetry: () -> Unit,
    onOpenKind: (CommunityItemKind) -> Unit,
    onOpenItem: (CommunityItemManifest) -> Unit,
) {
    val needle = query.trim()
    val allItems = index?.items.orEmpty()
    val localItems = localSearchItems
    val matchingLocal = if (needle.isEmpty()) {
        emptyList()
    } else {
        localItems.filter { item ->
            item.title.contains(needle, ignoreCase = true) ||
                item.summary.contains(needle, ignoreCase = true) ||
                item.id.contains(needle, ignoreCase = true)
        }
    }
    val matching = if (needle.isEmpty()) {
        allItems
    } else {
        allItems.filter { item ->
            item.title.contains(needle, ignoreCase = true) ||
                item.summary.contains(needle, ignoreCase = true) ||
                item.tags.any { it.contains(needle, ignoreCase = true) } ||
                item.itemKind?.wireValue?.contains(needle, ignoreCase = true) == true
        }
    }

    when {
        !configured -> item(key = "hub_not_configured") {
            ListEmptyState(
                title = stringResource(R.string.community_center_not_configured_title),
                summary = stringResource(R.string.community_center_not_configured_summary),
                icon = MapleIcons.GridView,
                modifier = mapleAnimateItem(),
            )
        }
        catalog is LibraryLoad.Loading -> item(key = "hub_loading") {
            MapleLoadingState(text = stringResource(R.string.community_center_loading), modifier = mapleAnimateItem())
        }
        catalog is LibraryLoad.Failed -> item(key = "hub_failed") {
            MapleErrorState(
                title = stringResource(R.string.community_center_error_title),
                message = catalog.reason,
                onAction = onRetry,
                modifier = mapleAnimateItem(),
            )
        }
        else -> (catalog as? LibraryLoad.Ready)?.error?.let { error ->
            item(key = "hub_refresh_error") {
                MapleErrorState(message = error, onAction = onRetry, modifier = mapleAnimateItem())
            }
        }
    }

    if (needle.isEmpty()) {
        item(key = "hub_kinds_title") {
            SmallTitle(text = stringResource(R.string.community_center_hub_kinds), modifier = mapleAnimateItem())
        }
        item(key = "hub_kinds_grid") {
            CommunityKindGrid(
                counts = CommunityItemKind.entries.associateWith { kind ->
                    allItems.count { it.itemKind == kind } + (localCounts[kind] ?: 0)
                },
                onOpenKind = onOpenKind,
            )
        }
        item(key = "hub_featured_spacer") { Spacer(Modifier.height(MapleDimens.GroupSpacing)) }
        item(key = "hub_featured_title") {
            SmallTitle(text = stringResource(R.string.community_center_featured), modifier = mapleAnimateItem())
        }
        if (allItems.isEmpty()) {
            item(key = "hub_featured_empty") {
                ListEmptyState(
                    title = stringResource(R.string.community_center_empty_title),
                    summary = stringResource(R.string.community_center_empty_summary),
                    modifier = mapleAnimateItem(),
                )
            }
        } else {
            item(key = "hub_featured_row") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding),
                    contentPadding = PaddingValues(horizontal = MapleDimens.PageHorizontal),
                ) {
                    val featured = allItems.sortedWith(
                        compareByDescending<CommunityItemManifest> { it.tags.contains("featured") }
                            .thenByDescending { it.version },
                    )
                    items(items = featured, key = { "featured_${it.kind}_${it.id}" }) { item ->
                        FeaturedCard(
                            item = item,
                            downloading = task is CommunityArtifactTask.Running && task.itemId == item.id,
                            downloaded = task is CommunityArtifactTask.Succeeded && task.itemId == item.id,
                            onDownload = { onOpenItem(item) },
                        )
                    }
                }
            }
        }
    } else {
        item(key = "hub_search_title") {
            SmallTitle(
                text = stringResource(R.string.community_center_search_result, matching.size),
                modifier = mapleAnimateItem(),
            )
        }
        if (matching.isEmpty() && matchingLocal.isEmpty()) {
            item(key = "hub_search_empty") {
                ListEmptyState(
                    title = stringResource(R.string.community_center_empty_title),
                    summary = stringResource(R.string.community_center_empty_summary),
                    icon = Icons.Rounded.Search,
                    modifier = mapleAnimateItem(),
                )
            }
        } else {
            if (matchingLocal.isNotEmpty()) {
                item(key = "local_search_title") {
                    SmallTitle(
                        text = stringResource(R.string.community_center_search_local_result, matchingLocal.size),
                        modifier = mapleAnimateItem(),
                    )
                }
                matchingLocal.forEachIndexed { position, local ->
                    item(key = "local_search_${local.kind.name}_${local.id}") {
                        PreferenceGroupItem(
                            isFirst = position == 0,
                            isLast = position == matchingLocal.lastIndex,
                            modifier = mapleAnimateItem(),
                        ) {
                            MapleArrowPreference(
                                title = local.title,
                                summary = local.summary,
                                icon = local.kind.icon(),
                                onClick = { onOpenKind(local.kind) },
                                endActions = {
                                    StatusText(text = stringResource(R.string.community_center_mine_local), tone = MapleTone.Neutral)
                                },
                            )
                        }
                    }
                }
            }
            if (matching.isNotEmpty()) {
                item(key = "online_search_title") {
                    SmallTitle(
                        text = stringResource(R.string.community_center_search_result, matching.size),
                        modifier = mapleAnimateItem(),
                    )
                }
            }
            matching.forEachIndexed { position, item ->
                item(key = "search_${item.kind}_${item.id}") {
                    PreferenceGroupItem(
                        isFirst = position == 0,
                        isLast = position == matching.lastIndex,
                        modifier = mapleAnimateItem(),
                    ) {
                        MapleArrowPreference(
                            title = item.title,
                            summary = item.summary,
                            icon = item.itemKind?.icon(),
                            onClick = { onOpenItem(item) },
                            endActions = {
                                StatusText(
                                    text = stringResource(R.string.community_center_item_version, item.version),
                                    tone = MapleTone.Accent,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunityKindGrid(
    counts: Map<CommunityItemKind, Int>,
    onOpenKind: (CommunityItemKind) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MapleDimens.PageHorizontal),
        verticalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding),
    ) {
        CommunityItemKind.entries.chunked(3).forEach { rowKinds ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowKinds.forEach { kind ->
                    CommunityKindCard(
                        kind = kind,
                        count = counts[kind] ?: 0,
                        onClick = { onOpenKind(kind) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - rowKinds.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CommunityKindCard(
    kind: CommunityItemKind,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = rememberMapleHaptics()
    val accent = kind.accent()
    Card(
        modifier = modifier
            .height(112.dp)
            .maplePressScale(interaction, pressedScale = 0.98f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptics.click()
                    onClick()
                },
            ),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .padding(MapleDimens.CardContentPadding),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = kind.icon(),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = accent,
                )
            }
            Column {
                Text(
                    text = stringResource(kind.labelRes),
                    style = MiuixTheme.textStyles.headline1,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.community_center_hub_count, count),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun FeaturedCard(
    item: CommunityItemManifest,
    downloading: Boolean,
    downloaded: Boolean,
    onDownload: () -> Unit,
) {
    val haptics = rememberMapleHaptics()
    val kind = item.itemKind ?: return
    Card(
        modifier = Modifier
            .width(236.dp)
            .clickable {
                haptics.click()
                onDownload()
            },
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(MapleDimens.CardContentPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsIcon(icon = kind.icon(), tint = kind.accent())
                Text(
                    text = stringResource(kind.labelRes),
                    style = MiuixTheme.textStyles.footnote1,
                    color = kind.accent(),
                    modifier = Modifier.weight(1f),
                )
                if (downloading) {
                    InfiniteProgressIndicator(
                        color = kind.accent(),
                        size = 16.dp,
                    )
                } else if (downloaded) {
                    Icon(
                        imageVector = MapleIcons.Ok,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = kind.accent(),
                    )
                }
            }
            Text(
                text = item.title,
                style = MiuixTheme.textStyles.headline1,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                text = item.summary,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun CommunityMineSheet(
    state: CommunityLibraryState,
    index: CommunityCatalogIndex?,
    localCounts: Map<CommunityItemKind, Int>,
    onOpenAccounts: () -> Unit,
    onOpenKind: (CommunityItemKind) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        show = true,
        backdrop = currentGlassOverlayBackdrop(),
        largeScreen = true,
        title = stringResource(R.string.community_center_tab_mine),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            GitHubAccountPreference(state.account, onOpenAccounts = onOpenAccounts)
            val total = localCounts.values.sum()
            Text(
                text = stringResource(R.string.community_center_mine_count, total),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            CommunityItemKind.entries.forEach { kind ->
                val community = index?.items?.count { it.itemKind == kind } ?: 0
                MapleArrowPreference(
                    title = stringResource(kind.labelRes),
                    summary = stringResource(
                        R.string.community_center_mine_kind_summary,
                        localCounts[kind] ?: 0,
                        community,
                    ),
                    icon = kind.icon(),
                    onClick = { onOpenKind(kind) },
                    endActions = {
                        StatusText(
                            text = stringResource(R.string.community_center_hub_count, community),
                            tone = MapleTone.Neutral,
                        )
                    },
                )
            }
            DialogActions(
                confirmText = stringResource(R.string.community_center_close),
                onCancel = onDismiss,
                onConfirm = onDismiss,
            )
        }
    }
}

private fun CommunityItemKind.icon(): ImageVector = when (this) {
    CommunityItemKind.SystemPrompt -> Icons.Rounded.Psychology
    CommunityItemKind.Skill -> Icons.Rounded.Tune
    CommunityItemKind.Mcp -> Icons.Rounded.Memory
    CommunityItemKind.Character -> Icons.Rounded.Person
    CommunityItemKind.Plugin -> Icons.Rounded.Extension
    CommunityItemKind.Module -> Icons.Rounded.FolderZip
}

@Composable
private fun CommunityItemKind.accent(): Color = when (this) {
    CommunityItemKind.SystemPrompt -> MiuixTheme.colorScheme.primary
    CommunityItemKind.Skill -> MiuixTheme.colorScheme.secondaryContainer
    CommunityItemKind.Mcp -> MiuixTheme.colorScheme.primary
    CommunityItemKind.Character -> MiuixTheme.colorScheme.primary
    CommunityItemKind.Plugin -> MiuixTheme.colorScheme.secondaryContainer
    CommunityItemKind.Module -> MiuixTheme.colorScheme.error
}
