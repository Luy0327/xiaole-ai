package ai.xiaole.app.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * 琉光 v2 设计令牌（视觉动效规格 §4–§5）。
 *
 * 页面不直接写颜色、圆角、间距数值，一律引用这里（§15.1）。
 */

/** §4.4 状态色：全局固定，永远配合图标或文字使用。 */
@Immutable
internal data class LumenStatusColors(
    val acting: Color,
    val waiting: Color,
    val done: Color,
    val error: Color,
    val info: Color,
)

/** §4.1 中性色 + §4.4 状态色。 */
@Immutable
internal data class LumenColors(
    val isDark: Boolean,
    /** 最底层背景。 */
    val canvas: Color,
    /** 不透明卡片（列表多时减少玻璃数量）。 */
    val surfaceSolid: Color,
    /** 不透明浮层（降低透明度时替代 G0–G3）。 */
    val surfaceRaised: Color,
    /** 输入底、按压态。 */
    val fill1: Color,
    /** 分段控件底、骨架。 */
    val fill2: Color,
    /** 0.5dp 分隔线（尽量不用）。 */
    val separator: Color,
    val label1: Color,
    val label2: Color,
    val label3: Color,
    val status: LumenStatusColors,
    /** 玻璃着色底色（§2.1-4），不透明度由玻璃等级决定。 */
    val glassTint: Color,
) {
    /** Readable status text, separate from the decorative orb/fill palette. */
    val statusContent: LumenStatusColors = run {
        fun content(color: Color): Color {
            val surfaces = listOf(canvas, surfaceSolid, surfaceRaised)
            return readableContent(color, surfaces + surfaces.map { color.copy(alpha = 0.14f).compositeOver(it) }, 5f)
        }
        LumenStatusColors(content(status.acting), content(status.waiting), content(status.done),
            content(status.error), content(status.info))
    }

    /** Input boundaries must remain identifiable when the field is empty and unfocused. */
    val controlOutline: Color = readableContent(label2, listOf(canvas, surfaceSolid, surfaceRaised), 3f)
    val disabledContent: Color = readableContent(label3, contentSurfaces(), 4.8f)

    companion object {
        /** 无 Agent 上下文页面的品牌色（§4.3）。 */
        val Brand = Color(0xFF6A55FF)

        /** G4 Chrome 恒暗着色（§2.2）。 */
        val ChromeTint = Color(0xFF101016)

        private val InkLight = Color(0xFF0B0B12)
        private val InkDark = Color(0xFFF4F4FA)

        val Light = LumenColors(
            isDark = false,
            canvas = Color(0xFFF3F3F7),
            surfaceSolid = Color(0xFFFFFFFF),
            surfaceRaised = Color(0xFFFFFFFF),
            fill1 = Color.Black.copy(alpha = 0.04f),
            fill2 = Color.Black.copy(alpha = 0.08f),
            separator = Color.Black.copy(alpha = 0.08f),
            label1 = InkLight,
            label2 = InkLight.copy(alpha = 0.62f),
            label3 = InkLight.copy(alpha = 0.62f),
            status = LumenStatusColors(
                acting = Color(0xFF0FB57E),
                waiting = Color(0xFFD98E00),
                done = Color(0xFF0FB57E),
                error = Color(0xFFE0393E),
                info = Color(0xFF2F7BFF),
            ),
            glassTint = Color.White,
        )

        val Dark = LumenColors(
            isDark = true,
            canvas = Color(0xFF07070B),
            surfaceSolid = Color(0xFF121218),
            surfaceRaised = Color(0xFF1A1A22),
            fill1 = Color.White.copy(alpha = 0.06f),
            fill2 = Color.White.copy(alpha = 0.10f),
            separator = Color.White.copy(alpha = 0.08f),
            label1 = InkDark,
            label2 = InkDark.copy(alpha = 0.62f),
            label3 = InkDark.copy(alpha = 0.56f),
            status = LumenStatusColors(
                acting = Color(0xFF3DF5B0),
                waiting = Color(0xFFFFC44D),
                done = Color(0xFF3DF5B0),
                error = Color(0xFFFF6468),
                info = Color(0xFF6AA8FF),
            ),
            glassTint = Color(0xFF16161E),
        )

        fun of(isDark: Boolean): LumenColors = if (isDark) Dark else Light
    }
}

/** §5.1 字体。中文跟随系统；全局字距 -0.5%，标题 -1.5%。 */
internal object LumenType {
    private val Body = (-0.005).em
    private val Title = (-0.015).em

    val Hero = TextStyle(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.W700, letterSpacing = Title)
    val LargeTitle = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.W700, letterSpacing = Title)
    val Title1 = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.W600, letterSpacing = Title)
    val Title2 = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600, letterSpacing = Body)
    val Body1 = TextStyle(fontSize = 16.sp, lineHeight = 26.sp, fontWeight = FontWeight.W400, letterSpacing = Body)
    val Callout = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.W400, letterSpacing = Body)
    val Subhead = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.W400, letterSpacing = Body)
    val Footnote = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.W400, letterSpacing = Body)
    val Caption = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.W500, letterSpacing = Body)
    val Mono = TextStyle(fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.W400, fontFamily = FontFamily.Monospace)
}

/** 计时、token 数、进度用等宽数字（§5.1）。 */
internal fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/** 保留语义色自身的透明度，只叠加状态层透明度。 */
internal fun Color.scaledAlpha(multiplier: Float): Color =
    copy(alpha = (alpha * multiplier).coerceIn(0f, 1f))

/** §5.2 间距：4dp 网格。 */
internal object LumenSpace {
    val X2 = 2.dp
    val X4 = 4.dp
    val X8 = 8.dp
    val X12 = 12.dp
    val X16 = 16.dp
    val X20 = 20.dp
    val X24 = 24.dp
    val X32 = 32.dp
    val X40 = 40.dp
    val X56 = 56.dp

    /** 页面水平边距。 */
    val PageHorizontal = 20.dp

    /** 玻璃浮层距屏幕边缘。 */
    val FloatingInset = 12.dp

    /** 宽屏内容最大宽。 */
    val MaxContentWidth = 720.dp
}

/** §5.3 圆角。 */
internal object LumenRadius {
    val Xs = 8.dp
    val S = 12.dp
    val M = 18.dp
    val L = 26.dp
    val Xl = 34.dp

    /** 同心圆角：内层 = 外层 − 内边距（不小于 0）。 */
    fun concentric(outer: Dp, padding: Dp): Dp = (outer - padding).coerceAtLeast(0.dp)
}

/** §5.4 层级（Z 轴）与投影。 */
internal enum class LumenZ(
    val shadowOffsetY: Dp,
    val shadowBlur: Dp,
    val lightShadowAlpha: Float,
    /** 深色下外发光（黑）不透明度；0 表示只靠 Rim 区分。 */
    val darkShadowAlpha: Float,
) {
    Z0(0.dp, 0.dp, 0f, 0f),
    Z1(1.dp, 3.dp, 0.04f, 0f),
    Z2(4.dp, 16.dp, 0.08f, 0f),
    Z3(12.dp, 32.dp, 0.12f, 0.40f),
    Z4(24.dp, 60.dp, 0.18f, 0.40f),
    Z5(16.dp, 48.dp, 0.30f, 0.30f),
    ;

    fun shadowAlpha(isDark: Boolean): Float = if (isDark) darkShadowAlpha else lightShadowAlpha
}

internal val LocalLumenColors = staticCompositionLocalOf { LumenColors.Light }

/** 降低透明度（App 设置或系统高对比度，§14.1）：G0–G3 换为不透明 surface.raised。 */
internal val LocalReduceTransparency = staticCompositionLocalOf { false }

/** 设计系统入口：`Lumen.colors`、`Lumen.identity` 等。 */
internal object Lumen {
    val colors: LumenColors
        @Composable @ReadOnlyComposable get() = LocalLumenColors.current

    val identity: IdentityPalette
        @Composable @ReadOnlyComposable get() = LocalIdentityPalette.current

    val identityContent: Color
        @Composable @ReadOnlyComposable get() = colors.readableAccent(identity.solid)

    val reduceTransparency: Boolean
        @Composable @ReadOnlyComposable get() = LocalReduceTransparency.current

    val motion: MotionLevel
        @Composable @ReadOnlyComposable get() = LocalMotionLevel.current
}
