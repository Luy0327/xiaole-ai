package ai.xiaole.app.ui.design

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import ai.xiaole.app.data.model.AppearanceMotionLevel
import ai.xiaole.app.data.model.AppearanceSettings

/** 设置中的动效档 → 设计系统动效等级。 */
internal fun AppearanceMotionLevel.toMotionLevel(): MotionLevel = when (this) {
    AppearanceMotionLevel.FULL -> MotionLevel.Full
    AppearanceMotionLevel.REDUCED -> MotionLevel.Reduced
    AppearanceMotionLevel.OFF -> MotionLevel.Off
}

/**
 * 实际生效的动效等级（§14.1/§14.2）：
 * 系统「移除动画」→ Off；省电模式下「完整」降为「简化」（关闭装饰循环）。
 */
internal fun resolveMotionLevel(user: MotionLevel, systemAnimationsOff: Boolean, powerSave: Boolean): MotionLevel = when {
    systemAnimationsOff -> MotionLevel.Off
    powerSave && user == MotionLevel.Full -> MotionLevel.Reduced
    else -> user
}

/** 降低透明度：App 设置或系统高对比度文字（§14.1）。 */
internal fun resolveReduceTransparency(setting: Boolean, systemHighContrast: Boolean): Boolean =
    setting || systemHighContrast

@Composable
private fun rememberPowerSaveMode(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var powerSave by remember(power) { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                powerSave = power?.isPowerSaveMode == true
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            Context.RECEIVER_NOT_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return powerSave
}

@Composable
private fun rememberSystemHighContrast(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching { Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1 }
            .getOrDefault(false)
    }
}

@Composable
private fun rememberSystemAnimationsOff(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * 琉光设计系统根提供者：中性色/状态色、身份色（默认品牌色）、统一光源、
 * 降低透明度与动效档。由 `AgentAppTheme` 在最外层调用一次。
 */
@Composable
internal fun LumenDesignProvider(
    isDark: Boolean,
    appearance: AppearanceSettings,
    colors: LumenColors = LumenColors.of(isDark),
    accent: Color = LumenColors.Brand,
    content: @Composable () -> Unit,
) {
    val powerSave = rememberPowerSaveMode()
    val motion = resolveMotionLevel(
        user = appearance.motionLevel.toMotionLevel(),
        systemAnimationsOff = rememberSystemAnimationsOff(),
        powerSave = powerSave,
    )
    val reduceTransparency = resolveReduceTransparency(appearance.reduceTransparency, rememberSystemHighContrast())
    val light = remember { LumenLightSource() }
    val identity = remember(accent) { IdentityColors.derive(accent, normalize = false) }
    LumenLightSensorEffect(
        source = light,
        isDark = isDark,
        enabled = appearance.tiltLightEnabled && !powerSave && LumenMotion.decorative(motion),
    )
    CompositionLocalProvider(
        LocalLumenColors provides colors,
        LocalIdentityPalette provides animateIdentityPalette(identity),
        LocalReduceTransparency provides reduceTransparency,
        LocalMotionLevel provides motion,
        LocalLightSource provides light,
    ) {
        content()
    }
}
