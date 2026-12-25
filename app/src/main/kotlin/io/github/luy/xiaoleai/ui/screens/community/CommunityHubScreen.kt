package io.github.luy.xiaoleai.ui.screens.community

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.library.CommunityItemKind
import io.github.luy.xiaoleai.data.library.LibraryLoad
import io.github.luy.xiaoleai.data.library.isBusy
import io.github.luy.xiaoleai.data.library.valueOrNull
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.PreferenceGroupItem
import io.github.luy.xiaoleai.ui.components.TopBarActionButton
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.SettingsGroupCard
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.screens.library.LibraryLazyList
import io.github.luy.xiaoleai.ui.screens.library.LibraryTabbedPage
import io.github.luy.xiaoleai.ui.screens.library.rememberCommunityLibraryStore
import top.yukonga.miuix.kmp.basic.SmallTitle

/**
 * 社区中心：跨五类内容的入口页。
 *
 * 每个模块自己的内容库仍是主入口；“社区中心”只负责把五类库放在一处，
 * 点进去后仍是各类型自己的“预览 / 我的”。
 */
@Composable
internal fun CommunityHubScreen(
    localCounts: Map<CommunityItemKind, Int>,
    onOpenKind: (CommunityItemKind) -> Unit,
    onBack: () -> Unit,
) {
    val store = rememberCommunityLibraryStore()
    val state by store.state.collectAsStateWithLifecycle()
    val catalog = state.catalog
    val index = catalog.valueOrNull
    val listState = rememberLazyListState()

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
                icon = MapleIcons.Refresh,
                contentDescription = stringResource(R.string.community_center_refresh),
                enabled = state.catalogConfigured && !catalog.isBusy(),
                onClick = { store.refreshCommunityCatalog() },
            )
        },
    ) { _, contentPadding, scrollBehavior, sidePadding ->
        LibraryLazyList(listState, contentPadding, scrollBehavior, sidePadding) {
            hubItems(
                catalog = catalog,
                indexCounts = CommunityItemKind.entries.associateWith { kind ->
                    val community = index?.items?.count { it.itemKind == kind } ?: 0
                    community + (localCounts[kind] ?: 0)
                },
                configured = state.catalogConfigured,
                onRetry = { store.refreshCommunityCatalog() },
                onOpenKind = onOpenKind,
            )
        }
    }
}

private fun LazyListScope.hubKindEntries(
    indexCounts: Map<CommunityItemKind, Int>,
    onOpenKind: (CommunityItemKind) -> Unit,
) {
    item(key = "hub_kinds_title") {
        SmallTitle(
            text = stringResource(R.string.community_center_hub_kinds),
            modifier = mapleAnimateItem(),
        )
    }
    CommunityItemKind.entries.forEachIndexed { position, kind ->
        item(key = "hub_${kind.wireValue}") {
            PreferenceGroupItem(
                isFirst = position == 0,
                isLast = position == CommunityItemKind.entries.lastIndex,
                modifier = mapleAnimateItem(),
            ) {
                MapleArrowPreference(
                    title = stringResource(kind.labelRes),
                    summary = stringResource(
                        R.string.community_center_hub_count,
                        indexCounts[kind] ?: 0,
                    ),
                    onClick = { onOpenKind(kind) },
                )
            }
        }
    }
}

private fun LazyListScope.hubItems(
    catalog: LibraryLoad<io.github.luy.xiaoleai.data.library.CommunityCatalogIndex>,
    indexCounts: Map<CommunityItemKind, Int>,
    configured: Boolean,
    onRetry: () -> Unit,
    onOpenKind: (CommunityItemKind) -> Unit,
) {
    when {
        !configured -> {
            item(key = "hub_not_configured") {
                ListEmptyState(
                    title = stringResource(R.string.community_center_not_configured_title),
                    summary = stringResource(R.string.community_center_not_configured_summary),
                    icon = MapleIcons.GridView,
                    modifier = mapleAnimateItem(),
                )
            }
            // 目录没配置时仍能进入各分类的“我的”，本地内容不依赖社区仓库。
            hubKindEntries(indexCounts = indexCounts, onOpenKind = onOpenKind)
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
        else -> {
            (catalog as? LibraryLoad.Ready)?.error?.let { error ->
                item(key = "hub_refresh_error") {
                    MapleErrorState(message = error, onAction = onRetry, modifier = mapleAnimateItem())
                }
            }
            hubKindEntries(indexCounts = indexCounts, onOpenKind = onOpenKind)
            item(key = "hub_hint") {
                SmallTitle(text = stringResource(R.string.community_center_hub_hint), modifier = mapleAnimateItem())
            }
        }
    }
}
