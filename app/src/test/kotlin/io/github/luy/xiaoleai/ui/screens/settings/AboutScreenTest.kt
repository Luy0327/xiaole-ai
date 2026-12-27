package io.github.luy.xiaoleai.ui.screens.settings

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.allViews
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.AppearanceSettings
import io.github.luy.xiaoleai.ui.app.AgentAppTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], qualifiers = "w400dp-h1500dp-mdpi")
class AboutScreenTest {
    @Test
    fun updatesIdentifyTheForkAndMapleCodeCreditOpensUpstream() {
        ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        try {
            activity.setContent {
                AgentAppTheme(appearance = AppearanceSettings()) {
                    AboutScreen(context = activity, onNavigate = {}, onBack = {})
                }
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
            val root = activity.window.decorView.allViews.filterIsInstance<ViewRootForTest>().first()
            val rows = root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
            fun row(title: String) = rows.single { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title }
            }

            val update = row(activity.getString(R.string.ui_about_update_title))
            assertTrue(update.config[SemanticsProperties.Text].any { it.text.contains("Luy0327/xiaole-ai") })
            row("Maple_Code").config[SemanticsActions.OnClick].action!!.invoke()
            assertEquals("https://github.com/FengQiuFQ/Maple_Code", shadowOf(activity).nextStartedActivity.dataString)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
