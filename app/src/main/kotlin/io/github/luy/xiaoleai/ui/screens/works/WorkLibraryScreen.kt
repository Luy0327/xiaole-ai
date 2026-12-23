package io.github.luy.xiaoleai.ui.screens.works

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.repository.WorkRepository
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup

@Composable
internal fun WorkLibraryScreen(
    onBack: () -> Unit,
    onOpenWork: (String) -> Unit,
) {
    val worksFlow = remember { WorkRepository.observeSummaries() }
    val works by worksFlow.collectAsStateWithLifecycle(initialValue = null)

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
            else -> settingsGroup(key = "works_list", titleRes = R.string.maple_work_list_title) {
                list.forEach { work ->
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
