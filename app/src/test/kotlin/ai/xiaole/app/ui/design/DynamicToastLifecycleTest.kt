package ai.xiaole.app.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.testing.ComposeAuditHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class DynamicToastLifecycleTest {
    @Test
    fun pausedHostQueuesRequestsAndSettlesEachVisibleUndoOnce() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val commits = mutableListOf<String>()
        fun enqueue(message: String) {
            LumenToast.undoable(message, "Undo", onUndo = {}) { commits += message }
        }
        ComposeAuditHost().use { host ->
            fun visible(message: String) = host.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == message }
            }
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            host.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                        Box { DynamicToastHost() }
                    }
                }
            }
            enqueue("First")
            host.pump()
            assertFalse(visible("First"))
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            host.pump()
            assertTrue(visible("First"))
            assertTrue(commits.isEmpty())

            owner.lifecycle.currentState = Lifecycle.State.STARTED
            enqueue("Second")
            host.pump()
            assertEquals(listOf("First"), commits)
            assertFalse(visible("Second"))
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            host.pump()
            assertTrue(visible("Second"))
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
            host.pump()
        }
        assertEquals(listOf("First", "Second"), commits)
    }
}
