package io.github.luy.xiaoleai.ui.screens.works

import io.github.luy.xiaoleai.data.model.WorkCategory
import io.github.luy.xiaoleai.data.model.WorkSummary

internal enum class WorkSort { UPDATED, TITLE }

internal fun visibleWorks(
    works: List<WorkSummary>,
    query: String,
    category: WorkCategory?,
    sort: WorkSort,
): List<WorkSummary> {
    val keyword = query.trim()
    val byTitle = compareBy<WorkSummary, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id }
    val order = when (sort) {
        WorkSort.UPDATED -> compareByDescending<WorkSummary> { it.updatedAt }.then(byTitle)
        WorkSort.TITLE -> byTitle
    }
    return works.filter { work ->
        (category == null || work.category == category) && work.title.contains(keyword, ignoreCase = true)
    }.sortedWith(order)
}

internal fun List<WorkSummary>.selectedWork(id: String?): WorkSummary? =
    firstOrNull { it.id == id } ?: firstOrNull()
