package io.github.luy.xiaoleai.ui.screens.works

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.repository.WorkRepository
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.TextField

@Composable
internal fun WorkLibraryScreen(
    onBack: () -> Unit,
    onOpenWork: (String) -> Unit,
) {
    val worksFlow = remember { WorkRepository.observeSummaries() }
    val works by worksFlow.collectAsStateWithLifecycle(initialValue = null)
    var query by rememberSaveable { mutableStateOf("") }
    val queryState = rememberDraftTextFieldState(query) { query = it }

    ScaffoldPage(
        title = stringResource(R.string.maple_work_route_title),
        onBack = onBack,
    ) {
        val list = works
        when {
            list == null -> item(key = "works_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_work_loading))
            }
            list.isEmpty() -> item(key = "works_empty") {
                ListEmptyState(
                    title = stringResource(R.string.maple_work_empty_title),
                    summary = stringResource(R.string.maple_work_empty_summary),
                )
            }
            else -> {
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
