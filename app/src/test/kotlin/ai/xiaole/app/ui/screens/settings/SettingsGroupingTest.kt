package ai.xiaole.app.ui.screens.settings

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class SettingsGroupingTest {
    @Test
    fun settingsSectionsFollowTheUserFacingInformationArchitecture() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val appInfo = activity.application.applicationInfo
        val previousLocaleConfig = ReflectionHelpers.getField<Int>(appInfo, "localeConfigRes")
        ReflectionHelpers.setField(appInfo, "localeConfigRes", R.xml.locales_config)

        try {
            activity.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    SettingsScreen(context = activity, onNavigate = {}, onBack = {})
                }
            }
            shadowOf(android.os.Looper.getMainLooper()).idle()
            layout(activity)

            val texts = semantics(activity.window.decorView)
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }
            val expectedOrder = listOf(
                R.string.ui2_settings_system_diagnostics,
                R.string.settings_conversation_memory,
                R.string.ui2_settings_model_and_extensions,
                R.string.ui2_settings_tasks_and_automation,
                R.string.ui2_settings_capabilities_and_tools,
                R.string.ui2_settings_appearance_and_voice,
                R.string.ui2_settings_system_assistant,
                R.string.ui2_settings_permissions,
                R.string.ui2_settings_data_and_about,
            ).map(activity::getString)
            val positions = expectedOrder.map { label -> texts.indexOf(label) }

            assertTrue("Missing settings headings: $positions", positions.all { it >= 0 })
            assertTrue("Settings headings are out of order: $positions", positions.zipWithNext().all { (a, b) -> a < b })
        } finally {
            controller.pause().stop().destroy()
            ReflectionHelpers.setField(appInfo, "localeConfigRes", previousLocaleConfig)
        }
    }

    private fun layout(activity: ComponentActivity) {
        val decor = activity.window.decorView
        val width = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(8000, View.MeasureSpec.EXACTLY)
        decor.measure(width, height)
        decor.layout(0, 0, 1080, 2400)
    }

    private fun semantics(root: View): List<androidx.compose.ui.semantics.SemanticsNode> {
        val result = mutableListOf<androidx.compose.ui.semantics.SemanticsNode>()
        fun visit(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    runCatching {
                        val owner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                        val rootNode = owner.javaClass.getMethod("getRootSemanticsNode").invoke(owner)
                            as androidx.compose.ui.semantics.SemanticsNode
                        fun add(node: androidx.compose.ui.semantics.SemanticsNode) {
                            result += node
                            node.children.forEach(::add)
                        }
                        add(rootNode)
                    }
                }
            }
            if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
        }
        visit(root)
        return result
    }
}
