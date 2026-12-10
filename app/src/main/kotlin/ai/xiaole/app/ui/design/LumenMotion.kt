package ai.xiaole.app.ui.design

import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * 琉光 v2 §6 动效令牌。组件只引用这里的 spring / 时长，不写字面参数。
 *
 * stiffness = (2π / response)²，dampingRatio = damping（§6.1）。
 */
internal enum class LumenSpring(val dampingRatio: Float, val stiffness: Float) {
    /** 手势跟随、拖动。 */
    Interactive(0.86f, 1750f),
    /** 按钮、开关、小元素。 */
    Snappy(0.88f, 500f),
    /** 页面转场、面板（默认）。 */
    Smooth(1.0f, 275f),
    /** 光球、徽标、成功反馈、按压回弹。 */
    Bouncy(0.68f, 225f),
    /** 大面积背景、极光、景深后退。 */
    Gentle(1.0f, 110f),
    /** 液态融合、拉伸回弹。 */
    Jelly(0.52f, 158f),
}

/** §6.2 时长令牌：仅用于颜色、透明度、模糊。 */
internal enum class LumenDuration(val millis: Int, val easing: androidx.compose.animation.core.Easing) {
    Instant(80, LinearEasing),
    Fast(160, CubicBezierEasing(0.2f, 0f, 0f, 1f)),
    Base(260, CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
    Slow(420, CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
    Color(600, CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
}

/**
 * 动效等级（改造方案 §5.4）。
 * - [Full]：全部动效。
 * - [Reduced]：保留转场与状态反馈；关闭视差、粒子、极光流动、扫光等装饰动效。
 * - [Off]：位移动效退化为 120ms 淡入淡出，循环静止（§6.4-7）。
 */
internal enum class MotionLevel { Full, Reduced, Off }

internal val LocalMotionLevel = compositionLocalOf { MotionLevel.Full }

/** 读取系统「移除动画」：animator 时长缩放为 0 时强制 [MotionLevel.Off]。 */
@Composable
internal fun rememberSystemMotionLevel(userLevel: MotionLevel): MotionLevel {
    val context = LocalContext.current
    val scale = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
    return if (scale == 0f) MotionLevel.Off else userLevel
}

internal object LumenMotion {
    private val offFade: FiniteAnimationSpec<Any?> = tween(120, easing = LinearEasing)

    /** 进入用 spring（§6.4-4）。等级为 Off 时退化为 120ms 线性过渡。 */
    @Suppress("UNCHECKED_CAST")
    fun <T> enter(token: LumenSpring, level: MotionLevel): FiniteAnimationSpec<T> =
        if (level == MotionLevel.Off) offFade as FiniteAnimationSpec<T>
        else spring(dampingRatio = token.dampingRatio, stiffness = token.stiffness)

    /** 退出：response × 0.75（stiffness ÷ 0.5625）且不弹。 */
    @Suppress("UNCHECKED_CAST")
    fun <T> exit(token: LumenSpring, level: MotionLevel): FiniteAnimationSpec<T> =
        if (level == MotionLevel.Off) offFade as FiniteAnimationSpec<T>
        else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = token.stiffness / 0.5625f)

    @Suppress("UNCHECKED_CAST")
    fun <T> duration(token: LumenDuration, level: MotionLevel): FiniteAnimationSpec<T> =
        if (level == MotionLevel.Off) offFade as FiniteAnimationSpec<T>
        else tween(token.millis, easing = token.easing)

    /** 列表入场交错：24ms 间隔、最多 10 项（§6.4-2）。超出部分返回 null 表示直接出现。 */
    fun staggerDelayMillis(index: Int, level: MotionLevel): Int? =
        if (level == MotionLevel.Off || index >= 10) null else index * 24

    /** 装饰动效（视差、粒子、极光流动、扫光）是否启用。 */
    fun decorative(level: MotionLevel): Boolean = level == MotionLevel.Full
}

@Composable
@ReadOnlyComposable
internal fun <T> enterSpec(token: LumenSpring = LumenSpring.Smooth): FiniteAnimationSpec<T> =
    LumenMotion.enter(token, LocalMotionLevel.current)

@Composable
@ReadOnlyComposable
internal fun <T> exitSpec(token: LumenSpring = LumenSpring.Smooth): FiniteAnimationSpec<T> =
    LumenMotion.exit(token, LocalMotionLevel.current)

@Composable
@ReadOnlyComposable
internal fun <T> fadeSpec(token: LumenDuration = LumenDuration.Base): FiniteAnimationSpec<T> =
    LumenMotion.duration(token, LocalMotionLevel.current)
