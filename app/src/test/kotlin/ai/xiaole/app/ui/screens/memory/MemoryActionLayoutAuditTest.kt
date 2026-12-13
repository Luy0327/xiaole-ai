package ai.xiaole.app.ui.screens.memory

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceThemeMode
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.model.AgentMemoryUiState
import ai.xiaole.app.ui.model.ExternalMemoryGroupUi
import ai.xiaole.app.ui.model.ExternalMemorySourceUi
import ai.xiaole.app.ui.testing.ComposeAuditHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MemoryActionLayoutAuditTest {
    @Test
    fun memoryActionsRemainVisibleAndSourceControlsAvoidNestedClippingAtNarrowLargeText() {
        ComposeAuditHost(width = 320, height = 1800, fontScale = 1.3f).use { host ->
            val externalTypes = listOf("xiaobu_record", "xiaobu_order", "xiaobu_place")
            val state = AgentMemoryUiState(
                isLoading = false,
                enabled = true,
                savedContent = "# Core memory\nLong-term preferences",
                draft = "# Core memory\nLong-term preferences",
                externalMemoryGroups = externalTypes.map { type ->
                    ExternalMemoryGroupUi(
                        type = type,
                        enabled = false,
                        autoAccept = false,
                        lastSyncAt = null,
                        status = "",
                        errorCode = null,
                        sources = listOf(
                            ExternalMemorySourceUi("$type-1", "Example saved item", 0L),
                            ExternalMemorySourceUi("$type-2", "Another saved item", 1L),
                        ),
                    )
                },
            )
            host.setContent {
                AgentAppTheme(AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    AgentMemoryScreen(state = state, onAction = {})
                }
            }
            host.pump(100)

            val buttonLabels = listOf(
                R.string.ui_memory_summarize_now,
                R.string.memory_maintain,
                R.string.memory_export,
                R.string.memory_import,
                R.string.person_memory_open,
                R.string.memory_external_sync,
                R.string.memory_external_forget_all,
            ).map(host.activity::getString)
            val initialNodes = host.nodes()
            val characterScopeLabel = host.activity.getString(R.string.memory_scope_character)
            val characterScopeNode = initialNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == characterScopeLabel }
            } ?: error("current-role scope chip is missing")
            val scopeLayouts = mutableListOf<TextLayoutResult>()
            characterScopeNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(scopeLayouts)
            assertEquals("current-role scope label must stay on one line", 1, scopeLayouts.first().lineCount)
            val buttons = buttonLabels.map { label ->
                initialNodes.firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } &&
                        node.config.getOrNull(SemanticsActions.OnClick) != null
                } ?: error("memory action button is missing: $label")
            }
            buttons.forEachIndexed { index, button ->
                assertTrue(
                    "memory action ${buttonLabels[index]} must remain inside the 320dp viewport: ${button.boundsInWindow}",
                    button.boundsInWindow.left >= 0f && button.boundsInWindow.right <= host.width,
                )
                val layouts = mutableListOf<TextLayoutResult>()
                button.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                assertEquals("memory action label must not wrap internally", 1, layouts.first().lineCount)
            }
            val sourceTitle = host.activity.getString(R.string.memory_external_title)
            val initialTitle = initialNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == sourceTitle }
            } ?: error("Xiaobu source card title is missing")
            assertTrue("Xiaobu source card title must be fully laid out", initialTitle.boundsInWindow.width > 0f && initialTitle.boundsInWindow.height > 0f)

            val clippedSourceScroller = initialNodes.firstOrNull { node ->
                val bounds = node.boundsInWindow
                node.config.getOrNull(SemanticsActions.ScrollBy) != null &&
                    bounds.height <= 260f && bounds.width < host.width.toFloat() &&
                    bounds.top <= initialTitle.boundsInWindow.bottom && bounds.bottom > initialTitle.boundsInWindow.top
            }
            assertTrue("Xiaobu records must use the page scroll, not a clipped nested viewport", clippedSourceScroller == null)

            val forgetSourceLabel = host.activity.getString(R.string.memory_external_forget)
            val sourceForgetButtons = initialNodes.filter { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == forgetSourceLabel } &&
                    node.config.getOrNull(SemanticsActions.OnClick) != null
            }
            assertEquals("all imported source actions must remain present", externalTypes.size * 2, sourceForgetButtons.size)
            sourceForgetButtons.forEach { button ->
                assertTrue("source action must fit the viewport width", button.boundsInWindow.left >= 0f && button.boundsInWindow.right <= host.width)
                val layouts = mutableListOf<TextLayoutResult>()
                button.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                assertEquals("forget-source label must not wrap", 1, layouts.first().lineCount)
            }
            host.screenshot("memory-actions-narrow130-top")

            val pageScroll = initialNodes
                .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
                .maxByOrNull { it.boundsInWindow.height }
                ?: error("memory page must expose its outer scroll container")
            pageScroll.config[SemanticsActions.ScrollBy].action?.invoke(0f, 12000f)
            host.pump()
            val structuredButtons = buttonLabels.map { label ->
                host.nodes().firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } &&
                        node.config.getOrNull(SemanticsActions.OnClick) != null
                } ?: error("scrolled memory action button is missing: $label")
            }
            structuredButtons.forEachIndexed { index, button ->
                assertTrue(
                    "scrolled memory action must fit horizontally: " + button.boundsInWindow,
                    button.boundsInWindow.left >= 0f && button.boundsInWindow.right <= host.width,
                )
            }
            val documentName = host.nodes().firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "MEMORY.md" }
            } ?: error("memory document name must be visible")
            val documentNameLayout = mutableListOf<TextLayoutResult>()
            documentName.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(documentNameLayout)
            assertEquals("MEMORY.md must not wrap into broken fragments", 1, documentNameLayout.first().lineCount)
            val previewLabel = host.activity.getString(R.string.memory_mode_preview)
            val editLabel = host.activity.getString(R.string.memory_mode_edit)
            for (label in listOf(previewLabel, editLabel)) {
                val tab = host.nodes().firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                } ?: error("memory document tab is missing: $label")
                val tabLayouts = mutableListOf<TextLayoutResult>()
                tab.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(tabLayouts)
                assertEquals("memory document tab must not truncate or wrap: $label", 1, tabLayouts.first().lineCount)
            }
            host.screenshot("memory-structured-actions-narrow130")
        }
    }
}
