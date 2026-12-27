package io.github.luy.xiaoleai.ui.screens.works

import io.github.luy.xiaoleai.data.model.WorkCategory
import io.github.luy.xiaoleai.data.model.WorkSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkLibraryTest {
    private val tool = WorkSummary("1", "Zebra", 1, 30, WorkCategory.TOOL)
    private val game = WorkSummary("2", "alpha", 2, 10, WorkCategory.GAME)
    private val other = WorkSummary("3", "Beta", 3, 20, WorkCategory.GAME)
    private val works = listOf(game, tool, other)

    @Test fun runOnlyTargetsVisibleResults() {
        val filtered = visibleWorks(works, "  A ", WorkCategory.GAME, WorkSort.TITLE)
        assertEquals(listOf(game, other), filtered)
        assertEquals(game, filtered.selectedWork(tool.id))
        assertEquals(other, filtered.selectedWork(other.id))
        assertNull(visibleWorks(works, "Zebra", WorkCategory.GAME, WorkSort.UPDATED).selectedWork(tool.id))
    }

    @Test fun defaultSelectionFollowsSortingUntilUserSelects() {
        val recent = visibleWorks(works, "", null, WorkSort.UPDATED)
        assertEquals(listOf(tool, other, game), recent)
        assertEquals(tool, recent.selectedWork(null))
        assertEquals(game, visibleWorks(works, "", null, WorkSort.TITLE).selectedWork(null))
    }
}
