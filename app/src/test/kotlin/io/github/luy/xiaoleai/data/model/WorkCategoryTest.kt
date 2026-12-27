package io.github.luy.xiaoleai.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkCategoryTest {
    @Test fun explicitTitleTakesPriorityOverSourceCode() {
        assertEquals(WorkCategory.TOOL, WorkCategory.detect("记账工具", "const game = false"))
        assertEquals(WorkCategory.TOOL, WorkCategory.detect("計算器", null))
        assertEquals(WorkCategory.GAME, WorkCategory.detect("跳躍遊戲", null))
    }

    @Test fun genericScriptWordsAreNotCategories() {
        assertEquals(WorkCategory.OTHER, WorkCategory.detect("Happy", "root.appendChild(wrapper)"))
        assertEquals(WorkCategory.OTHER, WorkCategory.detect("Notes", "const tooltip = 1"))
        assertEquals(WorkCategory.APP, WorkCategory.detect("Notes", "\"path\":\"app.js\""))
        assertEquals(WorkCategory.GAME, WorkCategory.detect("Demo", "<title>Snake</title>"))
    }
}
