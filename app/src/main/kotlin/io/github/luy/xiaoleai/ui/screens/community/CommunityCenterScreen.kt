package io.github.luy.xiaoleai.ui.screens.community

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.library.CommunityCenterProjection
import io.github.luy.xiaoleai.data.library.CommunityItemKind
import io.github.luy.xiaoleai.data.library.CommunityItemManifest
import io.github.luy.xiaoleai.data.library.CommunityLibraryState
import io.github.luy.xiaoleai.data.library.GitHubAccountState
import io.github.luy.xiaoleai.data.library.LibraryKind
import io.github.luy.xiaoleai.data.library.CommunityLocalItem
import io.github.luy.xiaoleai.data.library.CommunityLocalProjection
import io.github.luy.xiaoleai.data.library.CommunityLocalSource
import io.github.luy.xiaoleai.data.library.LibraryLoad
import io.github.luy.xiaoleai.data.library.LibrarySubmission
import io.github.luy.xiaoleai.data.library.isBusy
import io.github.luy.xiaoleai.data.library.valueOrNull
import io.github.luy.xiaoleai.data.model.McpServerSetting
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.PreferenceGroupItem
import io.github.luy.xiaoleai.ui.components.TopBarActionButton
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.StatusText
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.screens.library.LibraryLazyList
import io.github.luy.xiaoleai.ui.screens.library.LibraryTabbedPage
import io.github.luy.xiaoleai.ui.screens.library.labelRes
import io.github.luy.xiaoleai.ui.screens.library.openUrl
import io.github.luy.xiaoleai.ui.screens.library.tone
import io.github.luy.xiaoleai.ui.screens.library.rememberCommunityLibraryStore
import java.io.File
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.ScrollBehavior

private const val TAB_PREVIEW = 0
private const val TAB_MINE = 1

/**
 * 五类社区库共用页面：路由决定类型，进入后只有“预览 / 我的”。
 *
 * 预览是社区目录；我的聚合该类型全部本地内容，并按社区 id 关联投稿与审核状态。
 */
@Composable
internal fun CommunityCenterScreen(
    kindValue: String,
    skills: List<io.github.luy.xiaoleai.ui.model.SkillItemUi> = emptyList(),
    characters: List<io.github.luy.xiaoleai.agent.roleplay.CharacterProfile> = emptyList(),
    mcpServers: List<McpServerSetting> = emptyList(),
    pluginPackages: List<String> = emptyList(),
    onInstallSkillArchive: (File) -> Unit,
    onImportCharacter: (File) -> Unit,
    onAddMcpConfiguration: suspend (McpServerSetting) -> Unit,
    onInstallPlugin: (CommunityItemManifest, File) -> Unit,
    onBack: () -> Unit,
) {
    val store = rememberCommunityLibraryStore()
    val state by store.state.collectAsStateWithLifecycle()
    val kind = CommunityItemKind.fromWire(kindValue) ?: CommunityItemKind.SystemPrompt
    val catalog = state.catalog
    val index = catalog.valueOrNull
    val community = index?.let { CommunityCenterProjection.itemsFor(it, kind) }.orEmpty()
    val localItems = localItemsFor(
        kind = kind,
        savedPrompts = state.savedPrompts.valueOrNull.orEmpty(),
        skills = skills,
        characters = characters,
        mcpServers = mcpServers,
        pluginPackages = pluginPackages,
    )
    val mine = CommunityLocalProjection.merge(kind, localItems, community, includeCommunityOnly = false)
    val submissions = submissionsFor(state, kind)
    var tab by rememberSaveable { mutableStateOf(TAB_PREVIEW) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val detail = community.firstOrNull { it.id == selectedId }
    val listStates = listOf(rememberLazyListState(), rememberLazyListState())

    LaunchedEffect(store, kind) {
        store.refreshCommunityCatalog(force = false)
    }
    LaunchedEffect(tab, state.account, kind) {
        if (tab != TAB_MINE || state.account !is GitHubAccountState.SignedIn) return@LaunchedEffect
        val libraryKind = kind.libraryKind ?: return@LaunchedEffect
        store.refreshSubmissions(libraryKind)
        store.refreshReviewQueue(libraryKind)
    }

    LibraryTabbedPage(
        title = stringResource(kind.labelRes),
        tabs = listOf(
            stringResource(R.string.community_center_tab_preview),
            stringResource(R.string.community_center_tab_mine),
        ),
        selectedTab = tab,
        onSelectTab = { tab = it },
        onBack = onBack,
        listStates = listStates,
        actions = {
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
                onInstallPlugin = onInstallPlugin,
                onDismiss = { selectedId = null },
            )
        },
    ) { selected, contentPadding, scrollBehavior, sidePadding ->
        when (selected) {
            TAB_PREVIEW -> PreviewList(
                kind = kind,
                catalog = catalog,
                items = community,
                configured = state.catalogConfigured,
                onRefresh = { store.refreshCommunityCatalog() },
                onOpen = { selectedId = it.id },
                contentPadding = contentPadding,
                scrollBehavior = scrollBehavior,
                sidePadding = sidePadding,
                listState = listStates[TAB_PREVIEW],
            )
            else -> MineList(
                kind = kind,
                items = mine,
                submissions = submissions,
                onOpen = { item -> item.communityId?.let { selectedId = it } },
                contentPadding = contentPadding,
                scrollBehavior = scrollBehavior,
                sidePadding = sidePadding,
                listState = listStates[TAB_MINE],
            )
        }
    }
}

@Composable
private fun PreviewList(
    kind: CommunityItemKind,
    catalog: LibraryLoad<io.github.luy.xiaoleai.data.library.CommunityCatalogIndex>,
    items: List<CommunityItemManifest>,
    configured: Boolean,
    onRefresh: () -> Unit,
    onOpen: (CommunityItemManifest) -> Unit,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    sidePadding: Dp,
    listState: androidx.compose.foundation.lazy.LazyListState,
) {
    LibraryLazyList(listState, contentPadding, scrollBehavior, sidePadding) {
        when {
            !configured -> item(key = "not_configured") {
                ListEmptyState(
                    title = stringResource(R.string.community_center_not_configured_title),
                    summary = stringResource(R.string.community_center_not_configured_summary),
                    icon = MapleIcons.GridView,
                    modifier = mapleAnimateItem(),
                )
            }
            catalog is LibraryLoad.Loading -> item(key = "loading") {
                MapleLoadingState(text = stringResource(R.string.community_center_loading), modifier = mapleAnimateItem())
            }
            catalog is LibraryLoad.Failed -> item(key = "failed") {
                MapleErrorState(
                    title = stringResource(R.string.community_center_error_title),
                    message = catalog.reason,
                    onAction = onRefresh,
                    modifier = mapleAnimateItem(),
                )
            }
            else -> {
                (catalog as? LibraryLoad.Ready)?.error?.let { error ->
                    item(key = "refresh_error") {
                        MapleErrorState(message = error, onAction = onRefresh, modifier = mapleAnimateItem())
                    }
                }
                if (items.isEmpty()) {
                    item(key = "empty") {
                        ListEmptyState(
                            title = stringResource(R.string.community_center_empty_title),
                            summary = stringResource(R.string.community_center_empty_summary),
                            icon = MapleIcons.GridView,
                            modifier = mapleAnimateItem(),
                        )
                    }
                } else {
                    item(key = "count") {
                        SmallTitle(text = items.size.toString(), modifier = mapleAnimateItem())
                    }
                    items.forEachIndexed { position, item ->
                        item(key = "community_${item.kind}_${item.id}") {
                            PreferenceGroupItem(
                                isFirst = position == 0,
                                isLast = position == items.lastIndex,
                                modifier = mapleAnimateItem(),
                            ) {
                                MapleArrowPreference(
                                    title = item.title,
                                    summary = item.summary,
                                    onClick = { onOpen(item) },
                                    endActions = { StatusText(text = stringResource(R.string.community_center_item_version, item.version)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MineList(
    kind: CommunityItemKind,
    items: List<CommunityLocalItem>,
    submissions: List<LibrarySubmission>,
    onOpen: (CommunityLocalItem) -> Unit,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    sidePadding: Dp,
    listState: androidx.compose.foundation.lazy.LazyListState,
) {
    val context = LocalContext.current
    LibraryLazyList(listState, contentPadding, scrollBehavior, sidePadding) {
        if (items.isEmpty()) {
            item(key = "mine_empty") {
                ListEmptyState(
                    title = stringResource(R.string.community_center_mine_empty),
                    summary = stringResource(R.string.community_center_mine_empty_summary),
                    icon = MapleIcons.GridView,
                    modifier = mapleAnimateItem(),
                )
            }
        } else {
            item(key = "mine_title") {
                SmallTitle(text = stringResource(R.string.community_center_mine_title, stringResource(kind.labelRes)), modifier = mapleAnimateItem())
            }
            items.forEachIndexed { position, item ->
                item(key = "mine_${item.id}") {
                    PreferenceGroupItem(
                        isFirst = position == 0,
                        isLast = position == items.lastIndex,
                        modifier = mapleAnimateItem(),
                    ) {
                        MapleArrowPreference(
                            title = item.title,
                            summary = item.summary,
                            onClick = { onOpen(item) },
                            endActions = {
                                StatusText(
                                    text = item.status ?: if (item.source == CommunityLocalSource.Local) {
                                        stringResource(R.string.community_center_mine_local)
                                    } else {
                                        stringResource(R.string.community_center_mine_published)
                                    },
                                    tone = if (item.source == CommunityLocalSource.Local) MapleTone.Neutral else MapleTone.Positive,
                                )
                            },
                        )
                    }
                }
            }
        }
        if (submissions.isNotEmpty()) {
            item(key = "submission_title") {
                SmallTitle(text = stringResource(R.string.community_center_submissions), modifier = mapleAnimateItem())
            }
            submissions.forEachIndexed { position, submission ->
                item(key = "submission_${submission.number}") {
                    PreferenceGroupItem(
                        isFirst = position == 0,
                        isLast = position == submissions.lastIndex,
                        modifier = mapleAnimateItem(),
                    ) {
                        MapleArrowPreference(
                            title = submission.title,
                            summary = submission.updatedAt,
                            onClick = { openUrl(context, submission.url) },
                            endActions = {
                                StatusText(
                                    text = stringResource(submission.status.labelRes),
                                    tone = submission.status.tone,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun localItemsFor(
    kind: CommunityItemKind,
    savedPrompts: List<io.github.luy.xiaoleai.data.library.SavedPrompt>,
    skills: List<io.github.luy.xiaoleai.ui.model.SkillItemUi>,
    characters: List<io.github.luy.xiaoleai.agent.roleplay.CharacterProfile>,
    mcpServers: List<McpServerSetting>,
    pluginPackages: List<String>,
): List<CommunityLocalItem> = when (kind) {
    CommunityItemKind.SystemPrompt -> savedPrompts.map {
        CommunityLocalItem(
            kind = kind,
            id = it.id,
            title = it.name.ifBlank { it.body.lineSequence().firstOrNull().orEmpty() },
            summary = it.description,
            communityId = it.sourceId,
        )
    }
    CommunityItemKind.Skill -> skills.filter { it.installed }.map {
        CommunityLocalItem(kind = kind, id = it.id, title = it.name, summary = it.description)
    }
    CommunityItemKind.Character -> characters.map {
        CommunityLocalItem(kind = kind, id = it.id, title = it.card.name, summary = it.card.description)
    }
    CommunityItemKind.Mcp -> mcpServers.map {
        CommunityLocalItem(kind = kind, id = it.id, title = it.name, summary = it.url.ifBlank { it.stdio?.command.orEmpty() })
    }
    CommunityItemKind.Plugin -> pluginPackages.map { packageName ->
        CommunityLocalItem(
            kind = kind,
            id = packageName,
            title = packageName,
            summary = "",
            communityId = packageName,
        )
    }
}

private fun submissionsFor(
    state: CommunityLibraryState,
    kind: CommunityItemKind,
): List<LibrarySubmission> = when (kind) {
    CommunityItemKind.SystemPrompt -> state.prompts.submissions.valueOrNull.orEmpty()
    CommunityItemKind.Skill -> state.skills.submissions.valueOrNull.orEmpty()
    // 统一仓库尚未提供 MCP、角色卡、插件的投稿协议；这里不展示不属于该类型的状态。
    else -> emptyList()
}

/** 提示词与 Skill 仍有旧库投稿协议；其余三类等统一仓库协议。 */
private val CommunityItemKind.libraryKind: LibraryKind?
    get() = when (this) {
        CommunityItemKind.SystemPrompt -> LibraryKind.Prompts
        CommunityItemKind.Skill -> LibraryKind.Skills
        else -> null
    }

private val CommunityItemKind.labelRes: Int
    get() = when (this) {
        CommunityItemKind.SystemPrompt -> R.string.community_center_kind_system_prompt
        CommunityItemKind.Skill -> R.string.community_center_kind_skill
        CommunityItemKind.Mcp -> R.string.community_center_kind_mcp
        CommunityItemKind.Character -> R.string.community_center_kind_character
        CommunityItemKind.Plugin -> R.string.community_center_kind_plugin
    }
