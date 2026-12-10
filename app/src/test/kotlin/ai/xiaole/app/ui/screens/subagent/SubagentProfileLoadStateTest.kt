package ai.xiaole.app.ui.screens.subagent

import org.junit.Assert.assertEquals
import org.junit.Test

class SubagentProfileLoadStateTest {
    @Test
    fun profileListPresentationDistinguishesLoadingErrorEmptyAndContent() {
        assertEquals(SubagentProfilesPresentation.LOADING, subagentProfilesPresentation(true, null, emptyList<Any>()))
        assertEquals(SubagentProfilesPresentation.ERROR, subagentProfilesPresentation(false, "read failed", emptyList<Any>()))
        assertEquals(SubagentProfilesPresentation.EMPTY, subagentProfilesPresentation(false, null, emptyList<Any>()))
        assertEquals(SubagentProfilesPresentation.CONTENT, subagentProfilesPresentation(false, null, listOf(Any())))
    }
}
