package io.github.luy.xiaoleai.ui.components.chat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.luy.xiaoleai.EtaApp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.plugin.ArmorPlugin
import io.github.luy.xiaoleai.agent.plugin.ArmorSelection
import io.github.luy.xiaoleai.data.model.AppearanceSettings
import io.github.luy.xiaoleai.data.model.AppearanceThemeMode
import io.github.luy.xiaoleai.data.model.ReasoningEffort
import io.github.luy.xiaoleai.ui.app.AgentAppTheme
import io.github.luy.xiaoleai.ui.model.AgentContextUsageUi
import io.github.luy.xiaoleai.ui.screenshots.SoftwareRuntimeShaderSupportShadow
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36], qualifiers = "zh-rCN-w392dp-h720dp-xhdpi",
    shadows = [SoftwareRuntimeShaderSupportShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class AgentArmorControlTest {
    @Test fun armorChoicesAndUltraAreIndependent() = exercise(dark = false)

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-xhdpi")
    fun compactBarKeepsBothControlsAndVersionChoicesReachable() = exercise(dark = true)

    private fun exercise(dark: Boolean) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).apply {
            get().setTheme(R.style.Theme_Eta)
        }.setup().visible()
        val activity = controller.get()
        val decor = activity.window.decorView
        val metrics = activity.resources.displayMetrics
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        val looper = shadowOf(Looper.getMainLooper())
        val mode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT
        var ultra by mutableStateOf(false)
        var armor by mutableStateOf(ArmorSelection.DEFAULT)
        val submissions = mutableListOf<String>()
        val title = activity.getString(R.string.maple_chat_armor)
        val gpt = activity.getString(R.string.maple_chat_armor_gpt)
        val fish = activity.getString(R.string.maple_chat_armor_fish)
        fun version(plugin: ArmorPlugin) = activity.getString(R.string.maple_chat_armor_selection,
            activity.getString(plugin.profile.title), activity.getString(plugin.title))
        fun settle() {
            repeat(52) {
                Snapshot.sendApplyNotifications()
                looper.idleFor(Duration.ofMillis(16))
                clock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                decor.forceLayout()
                root(decor)?.measureAndLayoutForTest()
                decor.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY))
                decor.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
            }
        }
        fun nodes() = requireNotNull(root(decor)).semanticsOwner.rootSemanticsNode.nodes()
        fun controls() = nodes().filter { it.config.contains(SemanticsActions.OnClick) }.toList()
        fun dropdown(plugin: ArmorPlugin) = nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(version(plugin)) == true
        }
        fun button(description: String) = controls().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true
        } ?: error("Missing $description: ${controls().map { it.config.getOrNull(SemanticsProperties.ContentDescription) }}")
        fun SemanticsNode.click() {
            assertTrue(config[SemanticsActions.OnClick].action!!.invoke())
            settle()
        }
        fun toggle() = controls().first { it.config.getOrNull(SemanticsProperties.Role) == Role.Switch }.click()
        fun capture(name: String) {
            val directory = System.getProperty("maple.screenshots.dir")?.let(::File) ?: return
            directory.mkdirs()
            val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            try {
                decor.draw(Canvas(bitmap))
                File(directory, "armor-$mode-$name.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
        }
        try {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            activity.setContent(parent = recomposer) {
                CompositionLocalProvider(LocalDensity provides Density(2f, if (dark) 1.3f else 1f), LocalSquircleEnabled provides false) {
                    AgentAppTheme(AppearanceSettings(themeMode = mode, progressiveBlurEnabled = false), provideGlassHost = true) {
                        Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background).padding(14.dp),
                            contentAlignment = Alignment.BottomCenter) {
                            AgentChatInputBar(
                                input = "", isCompacting = false, contextUsage = AgentContextUsageUi(100, 800),
                                showContextUsage = true, isStreaming = false, reasoningEffort = ReasoningEffort.DEFAULT,
                                availableReasoningEfforts = listOf(ReasoningEffort.DEFAULT), pendingImages = emptyList(),
                                pendingFileReferences = emptyList(), isEditingMessage = false, editHasLaterTurns = false,
                                preserveFollowingMessages = false, onReasoningEffortChange = {}, onCompactContext = {},
                                canCompactContext = false, onSubmit = { submissions += it }, onStop = {}, onAttachImage = {},
                                onRemoveImage = {}, onAttachFiles = {}, onAttachFolder = {}, onAttachFilePath = {},
                                onRemoveFileReference = {}, onCancelMessageEdit = {}, ultraMode = ultra,
                                armor = armor, onArmorChange = { armor = it },
                                goalMode = AgentGoalModeUi(available = true),
                            )
                        }
                    }
                }
            }
            settle()
            val flag = button(activity.getString(R.string.goal_button, activity.getString(R.string.goal_button_state_off)))
            val thinking = button(activity.getString(R.string.chat_reasoning_effort,
                activity.getString(R.string.maple_chat_effort_name_default)))
            val devil = button(title)
            assertTrue(flag.boundsInWindow.right <= devil.boundsInWindow.left)
            assertTrue(devil.boundsInWindow.right <= thinking.boundsInWindow.left)
            assertTrue(thinking.boundsInWindow.width >= metrics.density * 30)
            capture("bar")
            devil.click()
            capture("off")
            assertTrue(button(gpt).config.contains(SemanticsProperties.Disabled))
            assertTrue(dropdown(ArmorPlugin.DEEPSEEK).boundsInWindow.bottom < devil.boundsInWindow.top)
            assertTrue(dropdown(ArmorPlugin.SOL_56).nodes().none { it.config.contains(SemanticsActions.OnClick) })
            toggle()
            assertTrue(button(gpt).config[SemanticsProperties.Selected])
            dropdown(ArmorPlugin.SOL_56).nodes().first { it.config.contains(SemanticsActions.OnClick) }.click()
            capture("versions")
            fun choose(plugin: ArmorPlugin) {
                controls().single { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == activity.getString(plugin.title) } == true
                }.click()
                assertEquals(plugin, armor.activePlugin)
                assertEquals(version(plugin), button(title).config[SemanticsProperties.StateDescription])
            }
            choose(ArmorPlugin.ASTRA)
            capture("gpt")
            button(fish).click()
            assertTrue(button(fish).config[SemanticsProperties.Selected])
            assertTrue(!button(gpt).config[SemanticsProperties.Selected])
            assertEquals(version(ArmorPlugin.DEEPSEEK), button(title).config[SemanticsProperties.StateDescription])
            dropdown(ArmorPlugin.DEEPSEEK).nodes().first { it.config.contains(SemanticsActions.OnClick) }.click()
            capture("fish-versions")
            choose(ArmorPlugin.LAODA)
            val versionRow = requireNotNull(root(decor)).semanticsOwner.unmergedRootSemanticsNode.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any {
                    it.text == activity.getString(ArmorPlugin.LAODA.title)
                } == true
            }
            assertTrue(versionRow.boundsInWindow.bottom < devil.boundsInWindow.top)
            capture("fish")
            ultra = true
            settle()
            capture("ultra-fish")
            button(gpt).click()
            assertEquals(version(ArmorPlugin.ASTRA), button(title).config[SemanticsProperties.StateDescription])
            capture("ultra-gpt")
            toggle()
            assertEquals(null, armor.activePlugin)
            assertTrue(button(gpt).config.contains(SemanticsProperties.Disabled))
            capture("ultra")
            toggle()
            assertTrue(dropdown(ArmorPlugin.ASTRA).nodes().any { it.config.contains(SemanticsActions.OnClick) })
            assertEquals(version(ArmorPlugin.ASTRA), button(title).config[SemanticsProperties.StateDescription])
            button(fish).click()
            assertEquals(ArmorPlugin.LAODA, armor.activePlugin)
            assertTrue(!button(activity.getString(R.string.chat_reasoning_effort,
                activity.getString(R.string.maple_chat_effort_name_ultra))).boundsInWindow.isEmpty)
            assertEquals(emptyList<String>(), submissions)
        } finally {
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
            looper.idle()
        }
    }

    private fun root(view: View): ViewRootForTest? {
        if (view is ViewRootForTest) return view
        if (view is ViewGroup) repeat(view.childCount) { root(view.getChildAt(it))?.let { child -> return child } }
        return null
    }

    private fun SemanticsNode.nodes(): Sequence<SemanticsNode> = sequence {
        yield(this@nodes)
        children.forEach { yieldAll(it.nodes()) }
    }
}
