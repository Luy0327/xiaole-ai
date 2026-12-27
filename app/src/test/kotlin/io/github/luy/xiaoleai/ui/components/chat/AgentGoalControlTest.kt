package io.github.luy.xiaoleai.ui.components.chat

import android.graphics.Bitmap
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.core.graphics.ColorUtils
import androidx.core.view.allViews
import androidx.core.view.drawToBitmap
import io.github.luy.xiaoleai.EtaApp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentTaskMode
import io.github.luy.xiaoleai.data.model.AppearanceSettings
import io.github.luy.xiaoleai.data.model.AppearanceThemeMode
import io.github.luy.xiaoleai.ui.app.AgentAppTheme
import io.github.luy.xiaoleai.ui.screenshots.SoftwareRuntimeShaderSupportShadow
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36], qualifiers = "zh-rCN-w392dp-h720dp-xhdpi",
    shadows = [SoftwareRuntimeShaderSupportShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AgentGoalControlTest {
    @Test fun executionSwitchAndBothSlidersAreIndependent() = exercise(dark = false)

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-xhdpi")
    fun compactLayoutKeepsTheSwitchNextToItsTitle() = exercise(dark = true)

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h720dp-xhdpi")
    fun englishTaskModesFitWithoutEllipsis() = exercise(dark = false)

    private fun exercise(dark: Boolean) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val decor = activity.window.decorView
        val metrics = activity.resources.displayMetrics
        val looper = shadowOf(Looper.getMainLooper())
        var settings by mutableStateOf(AgentBehaviorSettings())
        val mode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT
        fun root() = decor.allViews.filterIsInstance<ViewRootForTest>().first()
        fun settle() {
            repeat(10) {
                Snapshot.sendApplyNotifications()
                looper.idleFor(Duration.ofMillis(60))
                decor.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY))
                decor.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
                root().measureAndLayoutForTest()
            }
        }
        fun nodes(merged: Boolean) = root().semanticsOwner.getAllSemanticsNodes(mergingEnabled = merged)
        fun label(resource: Int, merged: Boolean = false) = nodes(merged).first { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == activity.getString(resource) }
        }
        fun choose(resource: Int) {
            assertTrue(label(resource, merged = true).config[SemanticsActions.OnClick].action!!.invoke())
            settle()
        }
        val taskLabels = listOf(R.string.maple_task_rules, R.string.maple_task_default, R.string.maple_task_goal)
        fun assertVisibleSelection() {
            val bitmap = root().view.drawToBitmap()
            try {
                val backgrounds = taskLabels.map { resource ->
                    val node = label(resource)
                    val layouts = mutableListOf<TextLayoutResult>()
                    assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                    val layout = layouts.single()
                    assertTrue("${activity.getString(resource)} truncated at ${layout.size}",
                        !layout.hasVisualOverflow && !layout.isLineEllipsized(0))
                    val bounds = node.boundsInRoot
                    val row = bounds.top.toInt() + 1
                    bitmap.getPixel(bounds.center.x.toInt(), row)
                }
                val selected = backgrounds[settings.taskMode.ordinal]
                backgrounds.forEachIndexed { index, color ->
                    if (index != settings.taskMode.ordinal) {
                        assertTrue("${settings.taskMode} indicator blends into the track: $backgrounds",
                            ColorUtils.calculateContrast(selected, color) >= 2.0)
                    }
                }
            } finally {
                bitmap.recycle()
            }
        }
        fun drag(from: Int, to: Int) {
            val start = label(from).boundsInRoot.center
            val end = label(to).boundsInRoot.center
            val downTime = SystemClock.uptimeMillis()
            fun dispatch(action: Int, position: Float) {
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, position, start.y, 0)
                try {
                    root().view.dispatchTouchEvent(event)
                } finally {
                    event.recycle()
                }
                looper.idleFor(Duration.ofMillis(20))
            }
            dispatch(MotionEvent.ACTION_DOWN, start.x)
            repeat(10) { dispatch(MotionEvent.ACTION_MOVE, start.x + (end.x - start.x) * (it + 1) / 10f) }
            dispatch(MotionEvent.ACTION_UP, end.x)
            settle()
        }
        try {
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(2f, if (dark) 1.3f else 1f), LocalSquircleEnabled provides false) {
                    AgentAppTheme(AppearanceSettings(themeMode = mode, progressiveBlurEnabled = false)) {
                        Column(Modifier.background(MiuixTheme.colorScheme.background)) {
                            RunModeSection(
                                settings = settings,
                                onBehaviorModeChange = { settings = settings.copy(behaviorMode = it) },
                                onTaskModeChange = { settings = settings.copy(taskMode = it) },
                                onResourceModeChange = { settings = settings.copy(resourceMode = it) },
                            )
                        }
                    }
                }
            }
            settle()
            val title = label(R.string.maple_behavior_mode_title).boundsInRoot
            val rules = label(R.string.maple_task_rules).boundsInRoot
            val middle = label(R.string.maple_task_default).boundsInRoot
            val goal = label(R.string.maple_task_goal).boundsInRoot
            assertTrue("$title / $rules / $middle / $goal", title.right <= rules.left && rules.center.y in title.top..title.bottom)
            assertTrue(rules.right <= middle.left && middle.right <= goal.left && goal.right <= metrics.widthPixels)
            assertTrue(label(R.string.maple_resource_mode_title).boundsInRoot.top > title.bottom)
            assertTrue(nodes(false).none { it.config.contains(SemanticsActions.SetText) })
            System.getProperty("maple.screenshots.dir")?.let { directory ->
                val bitmap = root().view.drawToBitmap()
                val locale = activity.resources.configuration.locales[0].language
                File(directory, "goal-modes-$mode-$locale.png").apply { parentFile?.mkdirs() }.outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            }
            assertVisibleSelection()
            drag(R.string.maple_task_default, R.string.maple_task_goal)
            assertEquals(AgentTaskMode.GOAL, settings.taskMode)
            assertVisibleSelection()
            drag(R.string.maple_task_goal, R.string.maple_task_rules)
            assertEquals(AgentTaskMode.PLAN, settings.taskMode)
            assertVisibleSelection()
            choose(R.string.maple_task_default)
            assertEquals(AgentTaskMode.DEFAULT, settings.taskMode)
            assertVisibleSelection()
            choose(R.string.maple_task_rules)
            choose(R.string.maple_behavior_partner)
            choose(R.string.maple_resource_unlimited)
            assertEquals(AgentBehaviorSettings(AgentBehaviorMode.PARTNER, AgentResourceMode.UNLIMITED, AgentTaskMode.PLAN), settings)
        } finally {
            controller.pause().stop().destroy()
            looper.idle()
        }
    }
}
