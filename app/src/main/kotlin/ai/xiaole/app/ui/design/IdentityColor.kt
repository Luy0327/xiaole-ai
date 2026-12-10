package ai.xiaole.app.ui.design

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** OKLCH 颜色：l ∈ [0,1]，c ≥ 0，h 为角度 [0,360)。 */
@Immutable
internal data class Oklch(val l: Float, val c: Float, val h: Float)

/** sRGB ↔ OKLab/OKLCH 转换（Björn Ottosson）。 */
internal object Oklab {
    fun fromColor(color: Color): Oklch {
        val r = toLinear(color.red.toDouble())
        val g = toLinear(color.green.toDouble())
        val b = toLinear(color.blue.toDouble())
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        val lightness = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
        val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        val chroma = hypot(a, bb)
        val hue = Math.toDegrees(atan2(bb, a)).let { if (it < 0) it + 360.0 else it }
        return Oklch(lightness.toFloat(), chroma.toFloat(), hue.toFloat())
    }

    /** 超出 sRGB 色域时保持 L、H，二分降低色度（不改色相）。 */
    fun toColor(lch: Oklch, alpha: Float = 1f): Color {
        rgbOrNull(lch)?.let { return it.toColor(alpha) }
        var lo = 0f
        var hi = lch.c
        repeat(20) {
            val mid = (lo + hi) / 2f
            if (rgbOrNull(lch.copy(c = mid)) != null) lo = mid else hi = mid
        }
        return (rgbOrNull(lch.copy(c = lo)) ?: unclamped(lch.copy(c = 0f)).clamp()).toColor(alpha)
    }

    private fun rgbOrNull(lch: Oklch): DoubleArray? {
        val rgb = unclamped(lch)
        val eps = 1e-4
        return if (rgb.all { it >= -eps && it <= 1.0 + eps }) rgb.clamp() else null
    }

    private fun unclamped(lch: Oklch): DoubleArray {
        val hr = Math.toRadians(lch.h.toDouble())
        val a = lch.c * cos(hr)
        val b = lch.c * sin(hr)
        val l0 = lch.l.toDouble()
        val l = (l0 + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m = (l0 - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s = (l0 - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        return doubleArrayOf(
            toGamma(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
            toGamma(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
            toGamma(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s),
        )
    }

    private fun DoubleArray.clamp() = DoubleArray(size) { this[it].coerceIn(0.0, 1.0) }

    private fun DoubleArray.toColor(alpha: Float) =
        Color(this[0].toFloat(), this[1].toFloat(), this[2].toFloat(), alpha)

    private fun toLinear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun toGamma(c: Double): Double =
        if (c <= 0.0031308) 12.92 * c else 1.055 * abs(c).pow(1 / 2.4) * (if (c < 0) -1 else 1) - 0.055
}

/** §4.3 身份色派生令牌。 */
@Immutable
internal data class IdentityPalette(
    /** 归一化色：主按钮、发送按钮、用户气泡、光核。 */
    val solid: Color,
    /** 主按钮文字：按对比度选白/黑。 */
    val onSolid: Color,
    /** solid 12%：选中 Chip、高亮底。 */
    val soft: Color,
    /** solid L+0.1：光球辉光、Rim 漫射。 */
    val glow: Color,
    /** H、H+40、H-40、H+180（C×0.5）：极光画布。 */
    val aurora: List<Color>,
)

internal object IdentityColors {
    const val L_MIN = 0.62f
    const val L_MAX = 0.72f
    const val C_MIN = 0.10f
    const val C_MAX = 0.18f
    private const val PRESET_L = 0.67f
    private const val PRESET_C = 0.15f
    private const val PRESET_COUNT = 12

    /**
     * 12 色预设轮盘：色相每 30° 一个，按 150° 步进排列，相邻两色永远不撞色（§4.3-2）。
     */
    val Presets: List<Color> = List(PRESET_COUNT) { i ->
        val slot = (i * 5) % PRESET_COUNT
        Oklab.toColor(Oklch(PRESET_L, PRESET_C, ((265f + slot * 30f) % 360f)))
    }

    fun preset(creationIndex: Int): Color = Presets[creationIndex.mod(PRESET_COUNT)]

    /** 归一化：钳制 L ∈ [0.62, 0.72]、C ∈ [0.10, 0.18]，保留色相。 */
    fun normalize(color: Color): Color {
        val lch = Oklab.fromColor(color)
        return Oklab.toColor(Oklch(lch.l.coerceIn(L_MIN, L_MAX), lch.c.coerceIn(C_MIN, C_MAX), lch.h))
    }

    fun derive(seed: Color, normalize: Boolean = true): IdentityPalette {
        val solid = if (normalize) normalize(seed) else seed.copy(alpha = 1f)
        val lch = Oklab.fromColor(solid)
        val auroraC = lch.c * 0.5f
        return IdentityPalette(
            solid = solid,
            onSolid = onColor(solid),
            soft = solid.copy(alpha = 0.12f),
            glow = Oklab.toColor(lch.copy(l = (lch.l + 0.1f).coerceAtMost(1f))),
            aurora = listOf(0f, 40f, -40f, 180f).map { dh ->
                Oklab.toColor(Oklch(lch.l, auroraC, (lch.h + dh + 360f) % 360f))
            },
        )
    }

    /** 无 Agent 上下文页面的品牌身份色（不归一化，保留 #6A55FF）。 */
    val Brand: IdentityPalette = derive(LumenColors.Brand, normalize = false)

    fun onColor(background: Color): Color =
        if (contrast(Color.White, background) >= contrast(Color.Black, background)) Color.White else Color.Black

    /** WCAG 对比度。 */
    fun contrast(a: Color, b: Color): Float {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    private fun luminance(c: Color): Float {
        fun ch(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * ch(c.red) + 0.7152f * ch(c.green) + 0.0722f * ch(c.blue)
    }

    /** OKLCH 空间插值（色相走最短路径，避免 RGB 插值发灰）。 */
    fun lerp(a: Color, b: Color, t: Float): Color {
        if (t <= 0f) return a
        if (t >= 1f) return b
        val x = Oklab.fromColor(a)
        val y = Oklab.fromColor(b)
        val hx = if (x.c < 0.02f) y.h else x.h
        val hy = if (y.c < 0.02f) x.h else y.h
        var dh = hy - hx
        if (dh > 180f) dh -= 360f
        if (dh < -180f) dh += 360f
        return Oklab.toColor(
            Oklch(x.l + (y.l - x.l) * t, x.c + (y.c - x.c) * t, (hx + dh * t + 360f) % 360f),
            alpha = a.alpha + (b.alpha - a.alpha) * t,
        )
    }

    fun lerp(a: IdentityPalette, b: IdentityPalette, t: Float): IdentityPalette {
        if (t <= 0f) return a
        if (t >= 1f) return b
        return IdentityPalette(
            solid = lerp(a.solid, b.solid, t),
            onSolid = if (t < 0.5f) a.onSolid else b.onSolid,
            soft = lerp(a.soft, b.soft, t),
            glow = lerp(a.glow, b.glow, t),
            aurora = a.aurora.zip(b.aurora) { x, y -> lerp(x, y, t) },
        )
    }

    /**
     * 头像取色（§4.3-1）：优先 vibrant（按色相分 12 桶、以色度加权取最重的桶），
     * 没有足够鲜艳像素时退回 dominant（全体平均）。透明像素忽略。
     */
    fun seedFromPixels(argb: IntArray): Color? {
        val bins = Array(PRESET_COUNT) { DoubleArray(4) } // weight, r, g, b
        var count = 0
        var sr = 0.0
        var sg = 0.0
        var sb = 0.0
        for (p in argb) {
            if ((p ushr 24) < 128) continue
            val r = (p shr 16 and 0xFF) / 255f
            val g = (p shr 8 and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            count++
            sr += r; sg += g; sb += b
            val lch = Oklab.fromColor(Color(r, g, b))
            if (lch.c < VIBRANT_MIN_CHROMA || lch.l < 0.2f || lch.l > 0.95f) continue
            val bin = bins[((lch.h / 30f).toInt()).coerceIn(0, PRESET_COUNT - 1)]
            val w = lch.c.toDouble()
            bin[0] += w; bin[1] += r * w; bin[2] += g * w; bin[3] += b * w
        }
        if (count == 0) return null
        val best = bins.maxBy { it[0] }
        if (best[0] >= count * VIBRANT_MIN_SHARE) {
            return Color((best[1] / best[0]).toFloat(), (best[2] / best[0]).toFloat(), (best[3] / best[0]).toFloat())
        }
        return Color((sr / count).toFloat(), (sg / count).toFloat(), (sb / count).toFloat())
    }

    fun seedFromBitmap(bitmap: Bitmap): Color? {
        val scaled = Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        scaled.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        if (scaled !== bitmap) scaled.recycle()
        return seedFromPixels(pixels)
    }

    private const val VIBRANT_MIN_CHROMA = 0.06f
    private const val VIBRANT_MIN_SHARE = 0.01
    private const val SAMPLE_SIZE = 32
}

/** 按 Agent/角色 ID 缓存身份色；Agent 删除时调用 [remove]（§15.1）。 */
internal object IdentityColorCache {
    private val cache = ConcurrentHashMap<String, IdentityPalette>()

    fun get(id: String, seed: () -> Color): IdentityPalette =
        cache.getOrPut(id) { IdentityColors.derive(seed()) }

    fun remove(id: String) {
        cache.remove(id)
    }

    fun clear() = cache.clear()
}

internal val LocalIdentityPalette = compositionLocalOf { IdentityColors.Brand }

/** 切换会话/Agent 时所有身份色令牌在 OKLCH 空间插值 600ms（§4.3），可中途打断。 */
@Composable
internal fun animateIdentityPalette(target: IdentityPalette): IdentityPalette {
    val level = LocalMotionLevel.current
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = IdentityColors.lerp(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, LumenMotion.duration(LumenDuration.Color, level))
    }
    return IdentityColors.lerp(from, to, progress.value)
}

/** 为子树提供身份色；[seed] 为 null 时使用品牌色。 */
@Composable
internal fun ProvideIdentity(seed: Color?, content: @Composable () -> Unit) {
    val target = remember(seed) { seed?.let { IdentityColors.derive(it) } ?: IdentityColors.Brand }
    CompositionLocalProvider(LocalIdentityPalette provides animateIdentityPalette(target), content = content)
}
