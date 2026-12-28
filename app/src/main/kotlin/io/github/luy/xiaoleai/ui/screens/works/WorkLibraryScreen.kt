package io.github.luy.xiaoleai.ui.screens.works

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.WorkCategory
import io.github.luy.xiaoleai.data.model.WorkSummary
import io.github.luy.xiaoleai.data.repository.WorkRepository
import io.github.luy.xiaoleai.ui.components.CommunityHubTopBarEntry
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleExpand
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MapleMotion
import io.github.luy.xiaoleai.ui.components.maple.MaplePrimaryButton
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.color
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.components.maple.rememberHapticClick
import io.github.luy.xiaoleai.ui.components.rememberDraftTextFieldState
import io.github.luy.xiaoleai.ui.layout.WidePageContent
import io.github.luy.xiaoleai.ui.layout.horizontalCutoutPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.SportsEsports

private sealed interface WorkLibraryLoadState {
    data object Loading : WorkLibraryLoadState
    data class Ready(val works: List<WorkSummary>) : WorkLibraryLoadState
    data class Failed(val message: String) : WorkLibraryLoadState
}

@Composable
internal fun WorkLibraryScreen(
    onBack: () -> Unit,
    onOpenWork: (String) -> Unit,
    onOpenCommunityHub: () -> Unit = {},
) {
    var retryKey by remember { mutableIntStateOf(0) }
    val loadState by produceState<WorkLibraryLoadState>(WorkLibraryLoadState.Loading, retryKey) {
        value = WorkLibraryLoadState.Loading
        try {
            WorkRepository.observeSummaries().collect { value = WorkLibraryLoadState.Ready(it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            value = WorkLibraryLoadState.Failed(
                failure.localizedMessage?.takeIf(String::isNotBlank) ?: failure.javaClass.simpleName,
            )
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var categoryWire by rememberSaveable { mutableStateOf("all") }
    var sort by rememberSaveable { mutableStateOf(WorkSort.UPDATED) }
    var selectedWorkId by rememberSaveable { mutableStateOf<String?>(null) }
    val queryState = rememberDraftTextFieldState(query) { query = it }
    val works = (loadState as? WorkLibraryLoadState.Ready)?.works.orEmpty()
    val filtered = remember(works, query, categoryWire, sort) {
        visibleWorks(works, query, WorkCategory.entries.firstOrNull { it.wire == categoryWire }, sort)
    }
    val selected = filtered.selectedWork(selectedWorkId)
    val rows = remember(filtered) { filtered.chunked(2) }
    val categoryOptions = listOf(
        "all" to stringResource(R.string.maple_work_filter_all),
        WorkCategory.APP.wire to stringResource(R.string.maple_work_type_app),
        WorkCategory.GAME.wire to stringResource(R.string.maple_work_type_game),
        WorkCategory.TOOL.wire to stringResource(R.string.maple_work_type_tool),
        WorkCategory.IMAGE.wire to stringResource(R.string.maple_work_type_image),
        WorkCategory.VIDEO.wire to stringResource(R.string.maple_work_type_video),
        WorkCategory.NOVEL.wire to stringResource(R.string.maple_work_type_novel),
        WorkCategory.DOCUMENT.wire to stringResource(R.string.maple_work_type_document),
        WorkCategory.AUDIO.wire to stringResource(R.string.maple_work_type_audio),
        WorkCategory.OTHER.wire to stringResource(R.string.maple_work_type_other),
    )
    val sortOptions = listOf(
        stringResource(R.string.maple_work_sort_updated),
        stringResource(R.string.maple_work_sort_title),
    )

    ScaffoldPage(
        title = stringResource(R.string.maple_work_route_title),
        onBack = onBack,
        actions = { CommunityHubTopBarEntry(onClick = onOpenCommunityHub) },
        bottomBar = {
            WidePageContent { sidePadding ->
                MapleExpand(visible = selected != null, modifier = Modifier.navigationBarsPadding()) {
                    MaplePrimaryButton(
                        text = stringResource(R.string.maple_work_open_run),
                        onClick = { selected?.let { onOpenWork(it.id) } },
                        enabled = selected != null,
                        modifier = Modifier.fillMaxWidth().horizontalCutoutPadding().padding(
                            horizontal = sidePadding + MapleDimens.PageHorizontal,
                            vertical = MapleDimens.PageTopSpacing,
                        ),
                    )
                }
            }
        },
    ) {
        when (val current = loadState) {
            WorkLibraryLoadState.Loading -> item(key = "works_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_work_loading))
            }
            is WorkLibraryLoadState.Failed -> item(key = "works_error") {
                MapleErrorState(message = current.message, onAction = { retryKey++ })
            }
            is WorkLibraryLoadState.Ready -> {
                if (current.works.isEmpty()) {
                    item(key = "works_empty") {
                        ListEmptyState(
                            title = stringResource(R.string.maple_work_empty_title),
                            summary = stringResource(R.string.maple_work_empty_summary),
                        )
                    }
                } else {
                    item(key = "works_search") {
                        TextField(
                            state = queryState,
                            modifier = Modifier.padding(
                                horizontal = MapleDimens.PageHorizontal,
                                vertical = MapleDimens.PageTopSpacing,
                            ),
                            label = stringResource(R.string.maple_work_search_label),
                            useLabelAsPlaceholder = true,
                            lineLimits = TextFieldLineLimits.SingleLine,
                        )
                    }
                    item(key = "works_filters") {
                        Column(
                            modifier = Modifier.padding(horizontal = MapleDimens.PageHorizontal),
                            verticalArrangement = Arrangement.spacedBy(MapleDimens.WorkGridGap),
                        ) {
                            GlassDropdownPreference(
                                title = stringResource(R.string.maple_work_filter_type),
                                items = categoryOptions.map { it.second },
                                selectedIndex = categoryOptions.indexOfFirst { it.first == categoryWire }.coerceAtLeast(0),
                                backdrop = null,
                                onSelectedIndexChange = { index ->
                                    categoryOptions.getOrNull(index)?.first?.let { categoryWire = it }
                                },
                            )
                            GlassDropdownPreference(
                                title = stringResource(R.string.maple_work_sort),
                                items = sortOptions,
                                selectedIndex = sort.ordinal,
                                backdrop = null,
                                onSelectedIndexChange = { index ->
                                    sort = if (index == 1) WorkSort.TITLE else WorkSort.UPDATED
                                },
                            )
                        }
                    }
                    if (filtered.isEmpty()) {
                        item(key = "works_search_empty") {
                            ListEmptyState(
                                title = stringResource(R.string.maple_work_search_empty_title),
                                summary = stringResource(R.string.maple_work_search_empty_summary),
                            )
                        }
                    } else {
                        items(rows, key = { "works_row_${it.first().id}" }) { row ->
                            Row(
                                modifier = mapleAnimateItem().fillMaxWidth().padding(
                                    horizontal = MapleDimens.PageHorizontal,
                                ).padding(top = MapleDimens.WorkGridGap),
                                horizontalArrangement = Arrangement.spacedBy(MapleDimens.WorkGridGap),
                            ) {
                                row.forEach { work ->
                                    WorkGridCard(
                                        work = work,
                                        selected = work.id == selected?.id,
                                        onSelect = { selectedWorkId = work.id },
                                        onOpen = { onOpenWork(work.id) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (row.size == 1) Box(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkGridCard(
    work: WorkSummary,
    selected: Boolean,
    onSelect: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = when (work.category) {
        WorkCategory.GAME -> MiuixTheme.colorScheme.primary
        WorkCategory.TOOL -> MiuixTheme.colorScheme.secondary
        WorkCategory.APP -> MapleTone.Positive.color()
        WorkCategory.IMAGE, WorkCategory.VIDEO, WorkCategory.NOVEL, WorkCategory.DOCUMENT, WorkCategory.AUDIO ->
            MiuixTheme.colorScheme.secondary
        WorkCategory.OTHER -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val background by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.14f) else MiuixTheme.colorScheme.surface,
        animationSpec = MapleMotion.standard(),
        label = "WorkSelection",
    )
    Card(
        modifier = modifier,
        colors = CardDefaults.defaultColors(color = background),
        pressFeedbackType = PressFeedbackType.Sink,
        onClick = rememberHapticClick(onSelect),
    ) {
        Column(modifier = Modifier.padding(MapleDimens.CardContentPadding)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MapleDimens.WorkCoverHeight),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when (work.category) {
                        WorkCategory.GAME -> Icons.Rounded.SportsEsports
                        WorkCategory.TOOL -> Icons.Rounded.Build
                        WorkCategory.APP -> Icons.Rounded.Apps
                        WorkCategory.IMAGE, WorkCategory.VIDEO, WorkCategory.NOVEL, WorkCategory.DOCUMENT, WorkCategory.AUDIO ->
                            Icons.Rounded.MoreHoriz
                        WorkCategory.OTHER -> Icons.Rounded.MoreHoriz
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(MapleDimens.IconSize),
                )
            }
            Text(
                text = work.title,
                style = MiuixTheme.textStyles.body1,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(work.category.labelRes()),
                style = MiuixTheme.textStyles.footnote2,
                color = accent,
                maxLines = 1,
            )
            work.currentVersion?.let { version ->
                Text(
                    text = stringResource(R.string.maple_work_version_label, version),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            MapleInlineButton(
                text = stringResource(R.string.maple_work_open),
                onClick = onOpen,
                primary = true,
                modifier = Modifier.padding(top = MapleDimens.IconEndPadding),
            )
        }
    }
}

private fun WorkCategory.labelRes(): Int = when (this) {
    WorkCategory.APP -> R.string.maple_work_type_app
    WorkCategory.GAME -> R.string.maple_work_type_game
    WorkCategory.TOOL -> R.string.maple_work_type_tool
    WorkCategory.IMAGE -> R.string.maple_work_type_image
    WorkCategory.VIDEO -> R.string.maple_work_type_video
    WorkCategory.NOVEL -> R.string.maple_work_type_novel
    WorkCategory.DOCUMENT -> R.string.maple_work_type_document
    WorkCategory.AUDIO -> R.string.maple_work_type_audio
    WorkCategory.OTHER -> R.string.maple_work_type_other
}
