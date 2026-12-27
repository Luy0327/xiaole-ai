package io.github.luy.xiaoleai.ui.screens.community

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import io.github.luy.xiaoleai.data.library.LibraryKindState
import io.github.luy.xiaoleai.data.library.LibraryReviewItem
import io.github.luy.xiaoleai.data.library.LibrarySubmission
import io.github.luy.xiaoleai.data.library.isBusy
import io.github.luy.xiaoleai.data.library.valueOrNull
import io.github.luy.xiaoleai.data.model.McpServerSetting
import io.github.luy.xiaoleai.ui.components.ChoiceChip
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
import io.github.luy.xiaoleai.ui.components.maple.StatusText
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.screens.library.LibraryLazyList
import io.github.luy.xiaoleai.ui.screens.library.LibraryTabbedPage
import io.github.luy.xiaoleai.ui.screens.library.labelRes
import io.github.luy.xiaoleai.ui.screens.library.libraryAccountItem
import io.github.luy.xiaoleai.ui.screens.library.libraryReviewItems
import io.github.luy.xiaoleai.ui.screens.library.openUrl
import io.github.luy.xiaoleai.ui.screens.library.tone
import io.github.luy.xiaoleai.ui.screens.library.rememberCommunityLibraryStore
import java.io.File
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.basic.ScrollBehavior

private const val TAB_PREVIEW = 0
private const val TAB_MINE = 1

/**
 * 六类社区库共用页面：路由决定类型，进入后只有“预览 / 我的”。
 *
 * 预览是社区目录；我的聚合该类型全部本地内容，并按社区 id 关联投稿与审核状态。
 */
@Composable
internal fun CommunityCenterScreen(
    kindValue: String,
    skills: List<io.github.luy.xiaoleai.ui.model.SkillItemUi> = emptyList(),
    characters: List<io.github.luy.xiaoleai.agent.roleplay.CharacterProfile> = emptyList(),
    mcpServers: List<McpServerSetting> = emptyList(),
    rootModules: List<io.github.luy.xiaoleai.agent.root.RootModuleEntry> = emptyList(),
    onInstallSkillArchive: (File) -> Unit,
    onImportCharacter: (File) -> Unit,
    onAddMcpConfiguration: suspend (McpServerSetting) -> Unit,
    onInstallModule: (File) -> Unit = {},
    /** 插件扩展包安装：与 Skill 共用安装器，由调用方交给 AgentSkillsStore 并以 plugin 来源登记。 */
    onInstallPluginArchive: (File) -> Unit = {},
    onOpenHub: () -> Unit,
    onOpenAccounts: () -> Unit,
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
        rootModules = rootModules,
        communityTitles = community.associate { it.title.trim().lowercase() to it.id },
    )
    val mine = CommunityLocalProjection.merge(kind, localItems, community, includeCommunityOnly = false)
    val context = LocalContext.current
    val mineOpenHint = stringResource(R.string.community_center_local_item_detail_missing)
    val submissions = submissionsFor(state, kind)
    var tab by rememberSaveable { mutableStateOf(TAB_PREVIEW) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(CommunityListFilter.All) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val queryState = rememberTextFieldState(query)
    LaunchedEffect(queryState.text) {
        val next = queryState.text.toString()
        if (next != query) query = next
    }
    var localItemNotice by remember { mutableStateOf<String?>(null) }
    val detail = community.firstOrNull { it.id == selectedId }
    val listStates = listOf(rememberLazyListState(), rememberLazyListState())

    LaunchedEffect(store, kind) {
        store.refreshCommunityCatalog(force = false)
        if (kind == CommunityItemKind.SystemPrompt) store.reloadSavedPrompts()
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
            TopBarActionButton(
                icon = MapleIcons.GridView,
                contentDescription = stringResource(R.string.community_center_title),
                onClick = onOpenHub,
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
            localItemNotice?.let { message ->
                GlassDialog(
                    show = true,
                    backdrop = currentGlassOverlayBackdrop(),
                    title = stringResource(R.string.community_center_tab_mine),
                    summary = message,
                    onDismissRequest = { localItemNotice = null },
                ) {
                    DialogActions(
                        confirmText = stringResource(R.string.community_center_close),
                        onCancel = { localItemNotice = null },
                        onConfirm = { localItemNotice = null },
                    )
                }
            }
        },
    ) { selected, contentPadding, scrollBehavior, sidePadding ->
        when (selected) {
            TAB_PREVIEW -> PreviewList(
                kind = kind,
                catalog = catalog,
                items = community,
                configured = state.catalogConfigured,
                filter = filter,
                category = category,
                query = query,
                queryState = queryState,
                onFilterChange = { filter = it },
                onCategoryChange = { category = it },
                onRefresh = { store.refreshCommunityCatalog() },
                onOpen = { selectedId = it.id },
                contentPadding = contentPadding,
                scrollBehavior = scrollBehavior,
                sidePadding = sidePadding,
                listState = listStates[TAB_PREVIEW],
            )
            else -> MineList(
                kind = kind,
                account = state.account,
                onOpenAccounts = onOpenAccounts,
                libraryState = kind.libraryKind?.let { state.of(it) },
                items = mine,
                submissions = submissions,
                onRetryReview = {
                    kind.libraryKind?.let { libraryKind ->
                        store.refreshSubmissions(libraryKind)
                        store.refreshReviewQueue(libraryKind)
                    }
                },
                onOpenReview = { review -> openUrl(context, review.url) },
                onOpen = { item ->
                    val communityId = item.communityId
                    if (communityId != null) {
                        selectedId = communityId
                    } else {
                        localItemNotice = mineOpenHint
                    }
                },
                contentPadding = contentPadding,
                scrollBehavior = scrollBehavior,
                sidePadding = sidePadding,
                listState = listStates[TAB_MINE],
            )
        }
    }
}

private enum class CommunityListFilter { All, Official, Free }

@Composable
private fun CommunityFilterRow(
    kind: CommunityItemKind,
    filter: CommunityListFilter,
    categories: List<String>,
    category: String?,
    onFilterChange: (CommunityListFilter) -> Unit,
    onCategoryChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MapleDimens.PageHorizontal)
            .padding(bottom = MapleDimens.GroupSpacing),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding),
        ) {
            val filters = listOf(
                CommunityListFilter.All to stringResource(R.string.community_center_filter_all),
                CommunityListFilter.Official to stringResource(R.string.community_center_filter_official),
                CommunityListFilter.Free to stringResource(R.string.community_center_filter_free),
            )
            filters.forEach { (value, label) ->
                ChoiceChip(
                    text = label,
                    selected = filter == value,
                    onClick = { onFilterChange(value) },
                )
            }
        }
        if (categories.isNotEmpty()) {
            Spacer(Modifier.height(MapleDimens.IconEndPadding))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding),
            ) {
                ChoiceChip(
                    text = stringResource(R.string.community_center_filter_all_categories),
                    selected = category == null,
                    onClick = { onCategoryChange(null) },
                )
                categories.forEach { value ->
                    ChoiceChip(
                        text = value,
                        selected = category == value,
                        onClick = { onCategoryChange(value) },
                    )
                }
            }
        }
        if (kind == CommunityItemKind.Plugin || kind == CommunityItemKind.Module) {
            Spacer(Modifier.height(MapleDimens.IconEndPadding))
            Text(
                text = stringResource(
                    if (kind == CommunityItemKind.Module) {
                        R.string.community_center_module_risk_hint
                    } else {
                        R.string.community_center_plugin_sort_hint
                    },
                ),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun communityStatusLabel(status: String): String = stringResource(
    when (status) {
        "enabled" -> R.string.community_center_local_status_enabled
        "disabled" -> R.string.community_center_local_status_disabled
        "pending_update" -> R.string.community_center_local_status_pending_update
        "pending_removal" -> R.string.community_center_local_status_pending_removal
        else -> R.string.community_center_mine_local
    },
)

@Composable
private fun moduleRiskLabel(risk: String): String = stringResource(
    when (risk) {
        "high" -> R.string.community_center_risk_high
        "medium" -> R.string.community_center_risk_medium
        "low" -> R.string.community_center_risk_low
        else -> R.string.community_center_risk_unknown
    },
)

@Composable
private fun PreviewList(
    kind: CommunityItemKind,
    catalog: LibraryLoad<io.github.luy.xiaoleai.data.library.CommunityCatalogIndex>,
    items: List<CommunityItemManifest>,
    configured: Boolean,
    filter: CommunityListFilter,
    category: String?,
    query: String,
    queryState: androidx.compose.foundation.text.input.TextFieldState,
    onFilterChange: (CommunityListFilter) -> Unit,
    onCategoryChange: (String?) -> Unit,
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
                val categories = items.mapNotNull { it.category }.distinct().sorted()
                val visible = items.filter { item ->
                    val matchesFilter = when (filter) {
                        CommunityListFilter.All -> true
                        CommunityListFilter.Official -> item.isOfficial
                        CommunityListFilter.Free -> item.isFree
                    }
                    val matchesCategory = category == null || item.category == category
                    val matchesQuery = query.trim().isEmpty() ||
                        item.title.contains(query.trim(), ignoreCase = true) ||
                        item.summary.contains(query.trim(), ignoreCase = true) ||
                        item.tags.any { it.contains(query.trim(), ignoreCase = true) }
                    matchesFilter && matchesCategory && matchesQuery
                }
                if (kind == CommunityItemKind.Plugin || kind == CommunityItemKind.Module) {
                    item(key = "library_search") {
                        Column(modifier = Modifier.padding(horizontal = MapleDimens.PageHorizontal)) {
                            GlassTextField(
                                state = queryState,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                label = stringResource(R.string.community_center_search_in_library),
                                useLabelAsPlaceholder = true,
                                modifier = Modifier.fillMaxWidth().padding(bottom = MapleDimens.GroupSpacing),
                            )
                        }
                    }
                }
                if (kind == CommunityItemKind.Plugin || kind == CommunityItemKind.Module) {
                    item(key = "filters") {
                        CommunityFilterRow(
                            kind = kind,
                            filter = filter,
                            categories = categories,
                            category = category,
                            onFilterChange = onFilterChange,
                            onCategoryChange = onCategoryChange,
                            modifier = mapleAnimateItem(),
                        )
                    }
                }
                if (visible.isEmpty()) {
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
                        SmallTitle(
                            text = stringResource(R.string.community_center_hub_count, visible.size),
                            modifier = mapleAnimateItem(),
                        )
                    }
                    visible.forEachIndexed { position, item ->
                        item(key = "community_${item.kind}_${item.id}") {
                            PreferenceGroupItem(
                                isFirst = position == 0,
                                isLast = position == visible.lastIndex,
                                modifier = mapleAnimateItem(),
                            ) {
                                MapleArrowPreference(
                                    title = item.title,
                                    summary = item.summary,
                                    onClick = { onOpen(item) },
                                    endActions = {
                                        val riskLevel = item.riskLevel
                                        StatusText(
                                            text = when {
                                                riskLevel != null -> moduleRiskLabel(riskLevel)
                                                item.isOfficial -> stringResource(R.string.community_center_badge_official)
                                                item.tags.contains("paid") -> stringResource(R.string.community_center_badge_paid)
                                                else -> stringResource(R.string.community_center_item_version, item.version)
                                            },
                                            tone = when {
                                                riskLevel == "high" -> MapleTone.Danger
                                                riskLevel == "medium" -> MapleTone.Warning
                                                item.isOfficial -> MapleTone.Positive
                                                else -> MapleTone.Neutral
                                            },
                                        )
                                    },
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
    account: GitHubAccountState,
    onOpenAccounts: () -> Unit,
    libraryState: LibraryKindState?,
    items: List<CommunityLocalItem>,
    submissions: List<LibrarySubmission>,
    onRetryReview: () -> Unit,
    onOpenReview: (LibraryReviewItem) -> Unit,
    onOpen: (CommunityLocalItem) -> Unit,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    sidePadding: Dp,
    listState: androidx.compose.foundation.lazy.LazyListState,
) {
    val context = LocalContext.current
    LibraryLazyList(listState, contentPadding, scrollBehavior, sidePadding) {
        libraryAccountItem(account, onOpenAccounts)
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
                                val localStatus = item.status?.let { communityStatusLabel(it) }
                                StatusText(
                                    text = localStatus ?: if (item.source == CommunityLocalSource.Local) {
                                        stringResource(R.string.community_center_mine_local)
                                    } else {
                                        stringResource(R.string.community_center_mine_published)
                                    },
                                    tone = when {
                                        item.status in setOf("enabled", "pending_update") -> MapleTone.Positive
                                        item.status in setOf("disabled", "pending_removal") -> MapleTone.Warning
                                        item.source == CommunityLocalSource.Local -> MapleTone.Neutral
                                        else -> MapleTone.Positive
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }
        if (libraryState != null) {
            libraryReviewItems(
                kind = kind.libraryKind ?: LibraryKind.Skills,
                state = libraryState,
                onRetry = onRetryReview,
                onOpen = onOpenReview,
            )
        }
        if (submissions.isNotEmpty()) {
            item(key = "submission_spacer") {
                Spacer(Modifier.height(MapleDimens.GroupSpacing))
            }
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
