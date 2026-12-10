package ai.xiaole.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import kotlin.math.hypot
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.colorControls
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.noiseDither

/** §2.2 玻璃等级。 */
internal enum class GlassLevel(
    val blur: Dp,
    val lightTint: Float,
    val darkTint: Float,
    val saturation: Float,
    /** 边缘折射宽度（AGSL 折射层接入前仅作为参数保留）。 */
    val refraction: Dp,
    val z: LumenZ,
) {
    /** 内容上的小控件：回到底部、时间胶囊、图片上的按钮。 */
    G0(10.dp, 0.16f, 0.24f, 1.9f, 4.dp, LumenZ.Z1),
    /** 顶栏、输入栏、底部工具栏、浏览器地址栏。 */
    G1(24.dp, 0.42f, 0.48f, 1.8f, 8.dp, LumenZ.Z2),
    /** 底部面板、侧边会话面板、菜单、卡片悬浮态。 */
    G2(36.dp, 0.62f, 0.60f, 1.7f, 10.dp, LumenZ.Z3),
    /** 对话框、长按上下文菜单、确认浮层。 */
    G3(48.dp, 0.80f, 0.74f, 1.6f, 14.dp, LumenZ.Z4),
    /** 覆盖在其他 App 上的系统浮层，恒暗。 */
    G4(32.dp, 0.58f, 0.58f, 1.9f, 12.dp, LumenZ.Z5),
    ;

    val isChrome: Boolean get() = this == G4

    fun tintAlpha(isDark: Boolean): Float = if (isDark) darkTint else lightTint
}

/** §2.1 玻璃配方中与绘制无关、可单测的数值。 */
internal object GlassRecipe {
    const val BRIGHTNESS_LIGHT = 0.04f
    const val BRIGHTNESS_DARK = -0.06f
    const val GRAIN_LIGHT = 0.025f
    const val GRAIN_DARK = 0.035f
    const val RIM_LIT = 0.60f
    const val RIM_SIDE = 0.06f
    const val RIM_BACK = 0.25f
    const val RIM_CHROME = 0.75f
    const val INNER_GLOW = 0.45f
    const val INNER_SHADE = 0.06f
    const val SPECULAR = 0.11f
    const val IDENTITY_DIFFUSE = 0.06f
    val RimWidth = 0.75.dp
    val InnerGlowDepth = 6.dp
    val InnerShadeDepth = 1.dp

    /** 降低透明度或无法实时采样时是否换成不透明底。G4 恒暗，不受影响。 */
    fun useSolid(level: GlassLevel, reduceTransparency: Boolean, hasBackdrop: Boolean): Boolean =
        !level.isChrome && (reduceTransparency || !hasBackdrop)

    fun tint(level: GlassLevel, colors: LumenColors): Color =
        if (level.isChrome) LumenColors.ChromeTint.copy(alpha = level.darkTint)
        else colors.glassTint.copy(alpha = level.tintAlpha(colors.isDark))

    /** 恒暗 G4 在无采样时用的不透明底。 */
    val ChromeSolid = LumenColors.ChromeTint.copy(alpha = 0.94f)
}

/**
 * §2 液态玻璃：背景采样 → 模糊 + 增饱和 → 着色 → 颗粒 → 内阴影/内发光 → Rim → 外投影，
 * 叠加随统一光源移动的镜面反光。降低透明度（§14.1）时 G0–G3 换为 `surface.raised`，保留 Rim 与投影。
 */
@Composable
internal fun Modifier.lumenGlass(
    level: GlassLevel,
    shape: Shape = RoundedCornerShape(LumenRadius.L),
    backdrop: Backdrop? = currentGlassOverlayBackdrop(),
    shadow: Boolean = true,
): Modifier {
    val colors = Lumen.colors
    val reduce = Lumen.reduceTransparency
    val light = LocalLightSource.current
    val identity = Lumen.identity
    val isDark = colors.isDark || level.isChrome
    val solid = GlassRecipe.useSolid(level, reduce, backdrop != null)
    val tint = GlassRecipe.tint(level, colors)
    val shadowAlpha = level.z.shadowAlpha(isDark)
    val shadowElevation = level.z.shadowBlur / 2

    var m = this
    if (shadow && shadowAlpha > 0f) {
        m = m.shadow(
            elevation = shadowElevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = shadowAlpha),
            spotColor = Color.Black.copy(alpha = shadowAlpha),
        )
    }
    m = when {
        solid -> m.background(if (level.isChrome) GlassRecipe.ChromeSolid else colors.surfaceRaised, shape)
        backdrop != null -> m.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                blur(level.blur.toPx())
                colorControls(
                    brightness = if (isDark) GlassRecipe.BRIGHTNESS_DARK else GlassRecipe.BRIGHTNESS_LIGHT,
                    contrast = 1f,
                    saturation = level.saturation,
                )
                noiseDither(if (isDark) GlassRecipe.GRAIN_DARK else GlassRecipe.GRAIN_LIGHT)
            },
        )
        else -> m
    }
    val diffuse = if (colors.isDark && !level.isChrome) identity.glow.copy(alpha = GlassRecipe.IDENTITY_DIFFUSE) else null
    return m.drawWithContent {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithContent)) }
        val state = light.current
        clipPath(path) {
            if (!solid) drawRect(tint)
            drawInnerLight(diffuse, state, specular = !solid)
        }
        drawContent()
        drawRim(path, state, if (level.isChrome) GlassRecipe.RIM_CHROME else GlassRecipe.RIM_LIT)
    }
}

private fun DrawScope.drawInnerLight(diffuse: Color?, state: LightState, specular: Boolean) {
    val intensity = state.intensity
    val glow = GlassRecipe.InnerGlowDepth.toPx()
    drawRect(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = GlassRecipe.INNER_GLOW * intensity),
            1f to Color.Transparent,
            startY = 0f,
            endY = glow,
        ),
        size = size.copy(height = glow),
    )
    val shade = GlassRecipe.InnerShadeDepth.toPx()
    drawRect(
        Color.Black.copy(alpha = GlassRecipe.INNER_SHADE),
        topLeft = Offset(0f, size.height - shade),
        size = size.copy(height = shade),
    )
    if (diffuse != null) {
        drawRect(
            Brush.verticalGradient(0.55f to Color.Transparent, 1f to diffuse),
        )
    }
    if (specular) {
        drawSpecular(state)
    }
}

/** 左上柔和椭圆亮斑（§2.1 交互层），位置随光源方向移动。 */
private fun DrawScope.drawSpecular(state: LightState) {
    val intensity = state.intensity
    val radius = minOf(size.width, size.height).coerceAtLeast(1f) * 0.9f
    val dir = state.direction
    val center = Offset(
        size.width / 2f + dir.x * size.width * 0.35f,
        size.height / 2f + dir.y * size.height * 0.45f,
    )
    drawCircle(
        Brush.radialGradient(
            0f to Color.White.copy(alpha = GlassRecipe.SPECULAR * intensity),
            1f to Color.Transparent,
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

/** Rim：0.75dp 描边，沿光源方向扫掠——迎光白 60%，侧面 6%，背光 25%。 */
private fun DrawScope.drawRim(path: Path, state: LightState, lit: Float) {
    val dir = state.direction
    val half = hypot(size.width, size.height) / 2f
    val c = Offset(size.width / 2f, size.height / 2f)
    val k = state.intensity
    drawPath(
        path,
        Brush.linearGradient(
            0f to Color.White.copy(alpha = lit * k),
            0.5f to Color.White.copy(alpha = GlassRecipe.RIM_SIDE * k),
            1f to Color.White.copy(alpha = GlassRecipe.RIM_BACK * k),
            start = c + dir * half,
            end = c - dir * half,
        ),
        style = Stroke(width = GlassRecipe.RimWidth.toPx()),
    )
}

/** 便于页面按 Z 层快速取玻璃等级。 */
@Composable
internal fun rememberGlassShape(radius: Dp): Shape = remember(radius) { RoundedCornerShape(radius) }
