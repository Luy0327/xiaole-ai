package ai.xiaole.app.ui.components.pane

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.testing.ComposeAuditHost
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class AuxiliaryPaneAuditTest {
    @Test
    fun manualTabSelectionSurvivesRecompositionWithUnchangedExternalContent() {
        ComposeAuditHost().use { host ->
            host.setContent { AgentAppTheme(AppearanceSettings()) { AuxiliaryPane(360.dp, AuxiliaryContent.Process()) } }
            val label = host.activity.getString(R.string.auxiliary_tab_sources)
            fun sources() = host.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } &&
                    node.config.getOrNull(SemanticsActions.OnClick) != null
            }
            sources().config[SemanticsActions.OnClick].action!!.invoke()
            host.pump()
            assertTrue("manual sources selection must not be reset to process", sources().config[SemanticsProperties.Selected])
        }
    }
}
