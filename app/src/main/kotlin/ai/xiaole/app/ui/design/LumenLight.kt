package ai.xiaole.app.ui.design

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * §3 统一虚拟光源：全 App 只有一个光源，所有 Rim 高光、镜面反光、阴影方向都由它决定。
 *
 * [angle] 是「从元素中心指向光源」的方向（度，屏幕坐标 y 向下）：225° = 左上。
 */
@Immutable
internal data class LightState(
    val angle: Float = DEFAULT_ANGLE,
    val elevation: Float = DEFAULT_ELEVATION,
    val intensity: Float = 1f,
) {
    val direction: Offset
        get() {
            val r = Math.toRadians(angle.toDouble())
            return Offset(cos(r).toFloat(), sin(r).toFloat())
        }

    companion object {
        const val DEFAULT_ANGLE = 225f
        const val DEFAULT_ELEVATION = 60f
        const val MAX_TILT = 15f
        const val DARK_INTENSITY = 0.7f
        val Default = LightState()
    }
}

/**
 * 光源持有者。以静态 CompositionLocal 提供，读取方在绘制阶段读 [current]，
 * 陀螺仪更新只触发重绘、不触发重组。
 */
@Stable
internal class LumenLightSource(initial: LightState = LightState.Default) {
    var current: LightState by mutableStateOf(initial)
        internal set
}

internal val LocalLightSource = staticCompositionLocalOf { LumenLightSource() }

internal object LumenLight {
    const val SAMPLE_PERIOD_US = 33_333 // 30Hz
    const val TIME_CONSTANT_S = 0.2f

    /** 一阶低通，时间常数 [tau] 秒。 */
    fun lowPass(previous: Float, target: Float, dtSeconds: Float, tau: Float = TIME_CONSTANT_S): Float {
        if (dtSeconds <= 0f) return previous
        val alpha = dtSeconds / (tau + dtSeconds)
        return previous + (target - previous) * alpha
    }

    /** 重力 x 分量映射为光源偏角，钳制在 ±15°。 */
    fun tiltOffset(gravityX: Float): Float =
        (gravityX / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f) * LightState.MAX_TILT

    fun intensity(isDark: Boolean): Float = if (isDark) LightState.DARK_INTENSITY else 1f
}

/**
 * 陀螺仪驱动光源（§3）：只在前台（RESUMED）以 30Hz 采样；关闭时固定默认方向。
 */
@Composable
internal fun LumenLightSensorEffect(source: LumenLightSource, isDark: Boolean, enabled: Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val intensity = LumenLight.intensity(isDark)
    DisposableEffect(source, context, lifecycleOwner, enabled, intensity) {
        source.current = LightState(intensity = intensity)
        val sensorManager = if (enabled) context.getSystemService(SensorManager::class.java) else null
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || sensor == null) return@DisposableEffect onDispose { }

        var offset = 0f
        var lastNanos = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val dt = if (lastNanos == 0L) 0f else ((event.timestamp - lastNanos) / 1e9f).coerceIn(0f, 0.5f)
                lastNanos = event.timestamp
                val next = LumenLight.lowPass(offset, LumenLight.tiltOffset(event.values[0]), dt)
                if (abs(next - offset) >= 0.05f) {
                    offset = next
                    source.current = LightState(angle = LightState.DEFAULT_ANGLE + offset, intensity = intensity)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        var registered = false
        fun start() {
            if (!registered) registered = sensorManager.registerListener(listener, sensor, LumenLight.SAMPLE_PERIOD_US)
        }
        fun stop() {
            if (registered) sensorManager.unregisterListener(listener)
            registered = false
            lastNanos = 0L
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> start()
                Lifecycle.Event.ON_PAUSE -> stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stop()
            source.current = LightState(intensity = intensity)
        }
    }
}
