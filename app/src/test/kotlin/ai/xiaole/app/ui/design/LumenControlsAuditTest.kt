package ai.xiaole.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceMotionLevel
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceThemeMode
import android.view.MotionEvent
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.testing.ComposeAuditHost
import ai.xiaole.app.ui.components.SecureTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.mutableStateOf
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
class LumenControlsAuditTest {
    @Test
    fun destructiveHoldRequiresElapsedTimeWithAnimationsDisabledAndCancelsWhenDisabled() {
        ComposeAuditHost(motionScale = 0f).use { host ->
            var confirmed = 0
            val enabled = mutableStateOf(true)
            host.setContent {
                AgentAppTheme(AppearanceSettings(motionLevel = AppearanceMotionLevel.OFF)) {
                    LumenButton("Delete", { confirmed++ }, variant = ButtonVariant.Destructive, enabled = enabled.value)
                }
            }
            val rect = host.nodes().first { it.config.getOrNull(SemanticsActions.OnClick) != null }.boundsInWindow
            var downTime = android.os.SystemClock.uptimeMillis()
            fun dispatch(action: Int) {
                if (action == MotionEvent.ACTION_DOWN) downTime = android.os.SystemClock.uptimeMillis()
                MotionEvent.obtain(downTime, android.os.SystemClock.uptimeMillis(), action, rect.center.x, rect.center.y, 0).also {
                    host.activity.window.decorView.dispatchTouchEvent(it)
                    it.recycle()
                }
            }
            dispatch(MotionEvent.ACTION_DOWN)
            host.pump(20)
            assertEquals("animation scale zero must not shorten the hold", 0, confirmed)
            dispatch(MotionEvent.ACTION_UP)
            host.pump(60)
            assertEquals("released hold must not confirm later", 0, confirmed)
            dispatch(MotionEvent.ACTION_DOWN)
            host.pump(20)
            enabled.value = false
            host.pump(60)
            dispatch(MotionEvent.ACTION_UP)
            assertEquals("disabling during a hold must cancel confirmation", 0, confirmed)
            enabled.value = true
            host.pump()
            dispatch(MotionEvent.ACTION_DOWN)
            host.pump(50)
            assertEquals("a complete elapsed-time hold must confirm once", 1, confirmed)
            host.pump(50)
            dispatch(MotionEvent.ACTION_UP)
            assertEquals("a continued hold must not repeat", 1, confirmed)
        }
    }

    @Test
    fun emptySecureInputHasAnIdentifiableBoundaryWithoutFocus() {
        ComposeAuditHost().use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    Box(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                        SecureTextField(state = rememberTextFieldState(), label = "API Key")
                    }
                }
            }
            val rect = host.nodes().first { it.config.getOrNull(SemanticsProperties.EditableText) != null }.boundsInWindow
            val bitmap = host.screenshot("secure-unfocused")
            val border = Color(bitmap.getPixel(rect.center.x.toInt(), rect.top.toInt()))
            assertTrue("secure input needs an identifiable boundary", contentContrast(border, Color.White) >= 3f)
        }
    }

    @Test
    fun closedSwitchKeepsTheTranslucentTrackInBothThemes() {
        for (mode in listOf(AppearanceThemeMode.LIGHT, AppearanceThemeMode.DARK)) {
            ComposeAuditHost().use { host ->
                host.setContent {
                    AgentAppTheme(AppearanceSettings(themeMode = mode, motionLevel = AppearanceMotionLevel.OFF)) {
                        Box(Modifier.fillMaxSize().background(Lumen.colors.surfaceSolid).padding(16.dp)) {
                            LumenSwitch(false, {})
                        }
                    }
                }
                val node = host.nodes().first { it.config.getOrNull(SemanticsProperties.Role) == Role.Switch }
                val rect = node.boundsInWindow
                val bitmap = host.screenshot("switch-off-${mode.name.lowercase()}")
                val pixel = bitmap.getPixel(rect.left.toInt() + 45, rect.top.toInt() + 16)
                assertTrue("off track cannot become opaque black or white", pixel != android.graphics.Color.BLACK && pixel != android.graphics.Color.WHITE)
            }
        }
    }

    @Test
    fun releasingDestructiveHoldBeforeConfirmationNeverTriggersLater() {
        ComposeAuditHost().use { host ->
            var confirmed = 0
            host.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    LumenButton("Delete", { confirmed++ }, variant = ButtonVariant.Destructive)
                }
            }
            val rect = host.nodes().first { it.config.getOrNull(SemanticsActions.OnClick) != null }.boundsInWindow
            val downTime = android.os.SystemClock.uptimeMillis()
            fun dispatch(action: Int) {
                val event = MotionEvent.obtain(downTime, android.os.SystemClock.uptimeMillis(), action, rect.center.x, rect.center.y, 0)
                host.activity.window.decorView.dispatchTouchEvent(event)
                event.recycle()
            }
            dispatch(MotionEvent.ACTION_DOWN)
            host.pump(36)
            dispatch(MotionEvent.ACTION_UP)
            host.pump(60)
            assertEquals("released hold must cancel the pending confirmation", 0, confirmed)
        }
    }

    @Test
    fun unfocusedInvalidFieldDisplaysItsErrorAndExposesErrorSemantics() {
        ComposeAuditHost(width = 320, fontScale = 1.3f).use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings(motionLevel = AppearanceMotionLevel.OFF)) {
                    Column(Modifier.padding(16.dp)) {
                        LumenTextField(value = "", onValueChange = {}, placeholder = "日期",
                            isError = true, errorMessage = "请输入有效的 MM-DD 日期")
                    }
                }
            }
            val nodes = host.nodes()
            assertTrue("error must remain visible without focus", nodes.any {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text.contains("MM-DD") }
            })
            assertTrue("field must announce its validation error", nodes.any {
                it.config.getOrNull(SemanticsProperties.Error) != null
            })
            host.screenshot("input-error-320-font130")
        }
    }

    @Test
    fun destructiveConfirmationOffersAnAccessibleAction() {
        ComposeAuditHost().use { host ->
            var confirmed = 0
            host.setContent {
                AgentAppTheme(AppearanceSettings(motionLevel = AppearanceMotionLevel.OFF)) {
                    LumenButton(text = "删除", onClick = { confirmed++ }, variant = ButtonVariant.Destructive)
                }
            }
            val action = host.nodes().firstOrNull {
                it.config.getOrNull(SemanticsActions.OnClick) != null
            }?.config?.getOrNull(SemanticsActions.OnClick)?.action
            assertTrue("destructive confirmation needs a screen-reader action", action != null)
            action?.invoke()
            assertEquals(1, confirmed)
            host.screenshot("destructive-accessible")
        }
    }

    @Test
    fun primaryButtonLeavesItsRoundedCornersTransparent() {
        ComposeAuditHost().use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings(motionLevel = AppearanceMotionLevel.OFF)) {
                    Box(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                        LumenButton(text = "确认", onClick = {})
                    }
                }
            }
            val node = host.nodes().first { it.config.getOrNull(SemanticsActions.OnClick) != null }
            val bounds = node.boundsInWindow
            val bitmap = host.screenshot("button-capsule")
            val pixel = bitmap.getPixel(bounds.left.toInt() + 1, bounds.top.toInt() + 1)
            assertEquals("button background must be clipped to capsule", android.graphics.Color.WHITE, pixel)
        }
    }
}
