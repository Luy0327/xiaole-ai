package io.github.luy.xiaoleai.ui.screens.works

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.WorkSummary
import io.github.luy.xiaoleai.data.repository.WorkRepository
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.TextField
import kotlinx.coroutines.flow.collect

private sealed interface WorkLibraryLoadState {
    data object Loading : WorkLibraryLoadState
    data class Ready(val works: List<WorkSummary>) : WorkLibraryLoadState
    data class Failed(val message: String) : WorkLibraryLoadState
}

@Composable
internal fun WorkLibraryScreen(
    onBack: () -> Unit,
    onOpenWork: (String) -> Unit,
) {
    var retryKey by remember { mutableIntStateOf(0) }
    val loadState by produceState<WorkLibraryLoadState>(WorkLibraryLoadState.Loading, retryKey) {
        try {
            WorkRepository.observeSummaries().collect { value = WorkLibraryLoadState.Ready(it) }
        } catch (failure: Throwable) {
            value = WorkLibraryLoadState.Failed(
                failure.localizedMessage?.takeIf(String::isNotBlank) ?: failure.javaClass.simpleName,
            )
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val queryState = rememberDraftTextFieldState(query) { query = it }

    ScaffoldPage(
        title = stringResource(R.string.maple_work_route_title),
        onBack = onBack,
    ) {
        when (val current = loadState) {
            WorkLibraryLoadState.Loading -> item(key = "works_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_work_loading))
            }
            is WorkLibraryLoadState.Failed -> item(key = "works_error") {
                MapleErrorState(message = current.message, onAction = { retryKey++ })
            }
            is WorkLibraryLoadState.Ready -> {
                val list = current.works
                if (list.isEmpty()) {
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
                            modifier = Modifier
                                .padding(horizontal = MapleDimens.PageHorizontal, vertical = MapleDimens.PageTopSpacing),
                            label = stringResource(R.string.maple_work_search_label),
                            useLabelAsPlaceholder = true,
                            lineLimits = TextFieldLineLimits.SingleLine,
                        )
                    }
                    val keyword = query.trim()
                    val filtered = if (keyword.isEmpty()) {
                        list
                    } else {
                        list.filter { it.title.contains(keyword, ignoreCase = true) }
                    }
                    if (filtered.isEmpty()) {
                        item(key = "works_search_empty") {
                            ListEmptyState(
                                title = stringResource(R.string.maple_work_search_empty_title),
                                summary = stringResource(R.string.maple_work_search_empty_summary),
                            )
                        }
                    } else {
                        settingsGroup(key = "works_list", titleRes = R.string.maple_work_list_title) {
                            filtered.forEach { work ->
                                MapleArrowPreference(
                                    title = work.title,
                                    summary = work.currentVersion?.let { version ->
                                        stringResource(R.string.maple_work_version_label, version)
                                    },
                                    onClick = { onOpenWork(work.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
