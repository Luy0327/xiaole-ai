package io.github.luy.xiaoleai.ui.components.chat

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.luy.xiaoleai.agent.plugin.ArmorProfile
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleMotion
import io.github.luy.xiaoleai.ui.components.maple.color
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/** 每道流光绕边缘一圈的秒数；两道相隔半圈，同一处约 2.6 秒扫过一次。 */
private const val LOOP_SECONDS = 5.2f
private const val STREAKS = 2

/** 进入 Ultra 时线条从零长到全长的秒数。 */
private const val REVEAL_SECONDS = 0.7f

/** 线条主体占周长的比例。 */
private const val STREAK_FRACTION = 0.24f

/** 线条主体的分段数：每段一个透明度与粗细，拼成从头到尾的渐隐。 */
private const val SEGMENTS = 12

/** 线条头部辉光覆盖的比例与分段数。 */
private const val GLOW_FRACTION = 0.3f
private const val GLOW_SEGMENTS = 3

/** 破甲小恶魔的冒泡周期；同一周期内位置固定，跨周期才换一组确定性随机位置。 */
private const val ARMOR_BUBBLE_CYCLE_SECONDS = 3.8f
private const val ARMOR_BUBBLES = 6
private val ArmorBubblePhases = floatArrayOf(0.03f, 0.19f, 0.36f, 0.52f, 0.69f, 0.86f)

private val LineWidth = 1.8.dp
private val LineTailWidth = 0.6.dp
private val GlowWidth = 5.dp
private val HairlineWidth = 0.75.dp
private val EdgeInset = 1.25.dp

@Stable
internal class ComposerEffects(
    val clock: FloatState,
    val palette: UltraPalette,
    val ultra: State<Float>,
    val gpt: State<Float>,
    val fish: State<Float>,
    val indigo: Int,
    val blue: Int,
    val surface: Int,
)

@Composable
internal fun rememberComposerEffects(ultraMode: Boolean, armor: ArmorProfile?, holdingSpeech: Boolean): ComposerEffects {
    val clock = rememberUltraClock(!holdingSpeech && (ultraMode || armor != null))
    val palette = ultraPalette()
    val indigo = ArmorProfile.GPT.tone.color().toArgb()
    val blue = ArmorProfile.BIG_FISH.tone.color().toArgb()
    val surface = MiuixTheme.colorScheme.surface.toArgb()
    @Composable
    fun presence(active: Boolean, label: String) = animateFloatAsState(
        if (!holdingSpeech && active) 1f else 0f, MapleMotion.standard(), label = label,
    )
    val ultra = presence(ultraMode, "ultra_marquee")
    val gpt = presence(armor == ArmorProfile.GPT, "gpt_marquee")
    val fish = presence(armor == ArmorProfile.BIG_FISH, "fish_marquee")
    return remember(palette, indigo, blue, surface) {
        ComposerEffects(clock, palette, ultra, gpt, fish, indigo, blue, surface)
    }
}

internal fun Modifier.composerMarquee(effects: ComposerEffects, cornerRadius: Dp): Modifier = drawWithCache {
    val streaks = EdgeStreaks(
        width = size.width,
        height = size.height,
        inset = EdgeInset.toPx(),
        cornerRadius = cornerRadius.toPx(),
        effects = effects,
        runnerSize = MapleDimens.Composer.ArmorRunner.toPx(),
        lineWidth = LineWidth.toPx(),
        tailWidth = LineTailWidth.toPx(),
        glowWidth = GlowWidth.toPx(),
        hairlineWidth = HairlineWidth.toPx(),
    )
    onDrawWithContent {
        drawContent()
        if (streaks.length <= 0f) return@onDrawWithContent
        drawIntoCanvas { canvas -> streaks.draw(canvas.nativeCanvas) }
    }
}

/** 一种尺寸下的边缘路径与画笔；尺寸或配色变化时由 drawWithCache 重建。 */
private class EdgeStreaks(
    width: Float,
    height: Float,
    inset: Float,
    cornerRadius: Float,
    private val effects: ComposerEffects,
    private val runnerSize: Float,
    private val lineWidth: Float,
    private val tailWidth: Float,
    private val glowWidth: Float,
    hairlineWidth: Float,
) {
    private val ring = Path()
    private val measure = PathMeasure()
    private val scratch = Path()
    private val pos = FloatArray(2)
    private val tan = FloatArray(2)
    val length: Float
    private val centerX: Float
    private val centerY: Float
    private val lineColors: IntArray
    private val glowColor: Int
    private val headColor: Int
    private val glowAlpha: Float
    private val hairAlpha: Float
    private val ultraHairColor: Int
    private val gptDevil by lazy(LazyThreadSafetyMode.NONE) { ArmorDevil(effects, gpt = true) }
    private val fishDevil by lazy(LazyThreadSafetyMode.NONE) { ArmorDevil(effects, gpt = false) }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        strokeJoin = Paint.Join.ROUND
    }
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = lineWidth * 1.35f
    }
    private val hairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = hairlineWidth
    }

    init {
        centerX = width / 2f
        centerY = height / 2f
        val w = width - inset * 2f
        val h = height - inset * 2f
        if (w > 0f && h > 0f) {
            // 顺时针，起点在左上圆角之后的上边。
            val r = (cornerRadius - inset).coerceIn(0f, min(w, h) / 2f)
            val left = inset
            val top = inset
            val right = inset + w
            val bottom = inset + h
            val oval = RectF()
            ring.moveTo(left + r, top)
            ring.lineTo(right - r, top)
            oval.set(right - 2f * r, top, right, top + 2f * r)
            ring.arcTo(oval, -90f, 90f, false)
            ring.lineTo(right, bottom - r)
            oval.set(right - 2f * r, bottom - 2f * r, right, bottom)
            ring.arcTo(oval, 0f, 90f, false)
            ring.lineTo(left + r, bottom)
            oval.set(left, bottom - 2f * r, left + 2f * r, bottom)
            ring.arcTo(oval, 90f, 90f, false)
            ring.lineTo(left, top + r)
            oval.set(left, top, left + 2f * r, top + 2f * r)
            ring.arcTo(oval, 180f, 90f, false)
            ring.close()
        }
        measure.setPath(ring, true)
        length = measure.length

        val palette = effects.palette
        val cells = palette.cells
        val last = cells.lastIndex
        lineColors = IntArray(SEGMENTS) { index ->
            // index 0 是头部：取最亮的色阶，越往尾部越暗。
            val k = 1f - index.toFloat() / (SEGMENTS - 1).coerceAtLeast(1)
            cells[(1 + (last - 1) * k).roundToInt().coerceIn(0, last)].toArgb()
        }
        headColor = cells[last].toArgb()
        glowColor = cells[(last - 1).coerceAtLeast(0)].toArgb()
        val dark = palette.base.luminance() < 0.5f
        glowAlpha = if (dark) 0.22f else 0.12f
        hairAlpha = if (dark) 0.16f else 0.2f
        ultraHairColor = cells[2.coerceAtMost(last)].toArgb()
    }

    fun draw(canvas: Canvas) {
        val ultra = effects.ultra.value
        val gpt = effects.gpt.value
        val fish = effects.fish.value
        if (maxOf(ultra, gpt, fish) <= 0.01f) return
        val time = effects.clock.floatValue
        val revealLinear = (time / REVEAL_SECONDS).coerceIn(0f, 1f)
        val reveal = 1f - (1f - revealLinear) * (1f - revealLinear) * (1f - revealLinear)
        drawRim(canvas, ultraHairColor, ultra * reveal)
        drawRim(canvas, effects.indigo, gpt * reveal)
        drawRim(canvas, effects.blue, fish * reveal)

        val streakLength = length * STREAK_FRACTION * reveal
        val laps = time / LOOP_SECONDS
        if (ultra > 0.01f) {
            for (streak in 0 until STREAKS) {
                val head = fraction(laps + streak.toFloat() / STREAKS) * length
                drawStreak(canvas, head, streakLength, ultra)
                if (gpt > 0.01f) drawUltraDevil(canvas, head, gpt, ultra, reveal, streak, time, gptDevil)
                if (fish > 0.01f) drawUltraDevil(canvas, head, fish, ultra, reveal, streak, time, fishDevil)
            }
        }
        if (maxOf(gpt, fish) <= 0.01f) return
        if (gpt > 0.01f) drawArmorBubbles(canvas, gpt, reveal, time, gpt = true)
        if (fish > 0.01f) drawArmorBubbles(canvas, fish, reveal, time, gpt = false)
    }

    private fun drawUltraDevil(
        canvas: Canvas,
        head: Float,
        armorPresence: Float,
        ultraPresence: Float,
        reveal: Float,
        streak: Int,
        time: Float,
        devil: ArmorDevil,
    ) {
        measure.getPosTan(wrap(head), pos, tan)
        devil.draw(
            canvas,
            pos[0],
            pos[1],
            runnerSize * 0.82f,
            tan[0] * 13f,
            armorPresence * ultraPresence * reveal * 0.9f,
            time + streak * 0.57f,
        )
    }

    private fun drawArmorBubbles(canvas: Canvas, presence: Float, reveal: Float, time: Float, gpt: Boolean) {
        val cycleProgress = time / ARMOR_BUBBLE_CYCLE_SECONDS
        val cycle = cycleProgress.toInt()
        val salt = if (gpt) 0x51_7A else 0x2D_91
        val devil = if (gpt) gptDevil else fishDevil
        for (index in 0 until ARMOR_BUBBLES) {
            val phase = fraction(cycleProgress + ArmorBubblePhases[index])
            val opacity = marqueeBubbleOpacity(phase) * presence * reveal
            if (opacity <= 0.01f) continue
            val distance = marqueeStableRandom(salt + cycle * 73 + index * 31) * length
            measure.getPosTan(distance, pos, tan)
            val dx = pos[0] - centerX
            val dy = pos[1] - centerY
            val radius = (dx * dx + dy * dy).let { kotlin.math.sqrt(it) }.coerceAtLeast(1f)
            val normalX = dx / radius
            val normalY = dy / radius
            val bubbleSize = runnerSize * (0.62f + marqueeStableRandom(salt + index * 47) * 0.42f)
            val rise = bubbleSize * (0.18f + 1.35f * marqueeBubbleRise(phase))
            val sway = kotlin.math.sin(time * (2.8f + index * 0.17f) + index) * bubbleSize * 0.2f
            val x = pos[0] + normalX * (bubbleSize * 0.48f + rise) - normalY * sway
            val y = pos[1] + normalY * (bubbleSize * 0.48f + rise) + normalX * sway
            devil.draw(
                canvas,
                x,
                y,
                bubbleSize * (0.82f + 0.18f * marqueeBubbleRise(phase)),
                tan[0] * 13f + if (gpt) -7f else 7f,
                opacity,
                time + index * 0.37f,
            )
        }
    }

    private fun drawRim(canvas: Canvas, color: Int, presence: Float) {
        if (presence <= 0.01f) return
        hairPaint.color = color
        hairPaint.alpha = (255f * presence * hairAlpha).toInt()
        canvas.drawPath(ring, hairPaint)
    }

    /** 线条主体：从尾到头逐段绘制，头部在最上层；再叠一层头部辉光和一个亮点。 */
    private fun drawStreak(canvas: Canvas, head: Float, streakLength: Float, presence: Float) {
        if (streakLength < 1f) return
        val piece = streakLength / SEGMENTS
        for (index in SEGMENTS - 1 downTo 0) {
            val k = 1f - index.toFloat() / SEGMENTS
            val end = head - piece * index
            if (!segment(end - piece, end)) continue
            linePaint.color = lineColors[index]
            // 头部不透明，向尾部平滑减淡；中段仍清楚，整条读起来是一根长线。
            linePaint.alpha = (255f * presence * k * (0.35f + 0.65f * k)).toInt()
            linePaint.strokeWidth = tailWidth + (lineWidth - tailWidth) * k
            canvas.drawPath(scratch, linePaint)
        }
        val glowPiece = streakLength * GLOW_FRACTION / GLOW_SEGMENTS
        linePaint.color = glowColor
        linePaint.strokeWidth = glowWidth
        for (index in GLOW_SEGMENTS - 1 downTo 0) {
            val end = head - glowPiece * index
            if (!segment(end - glowPiece, end)) continue
            val k = 1f - index.toFloat() / GLOW_SEGMENTS
            linePaint.alpha = (255f * presence * glowAlpha * k * k).toInt()
            canvas.drawPath(scratch, linePaint)
        }
        measure.getPosTan(wrap(head), pos, tan)
        headPaint.color = headColor
        headPaint.alpha = (255f * presence).toInt()
        canvas.drawPoint(pos[0], pos[1], headPaint)
    }

    /** 把周长上 [from]..[to] 这一段写进 [scratch]，跨过起点时拆成两段。 */
    private fun segment(from: Float, to: Float): Boolean {
        scratch.reset()
        val span = to - from
        if (span <= 0.01f || length <= 0f) return false
        if (span >= length) {
            scratch.set(ring)
            return true
        }
        val a = wrap(from)
        val b = a + span
        if (b <= length) {
            measure.getSegment(a, b, scratch, true)
        } else {
            measure.getSegment(a, length, scratch, true)
            measure.getSegment(0f, b - length, scratch, true)
        }
        return true
    }

    private fun wrap(distance: Float): Float {
        val value = distance % length
        return if (value < 0f) value + length else value
    }

    private fun fraction(value: Float): Float = value - floor(value)
}

private fun marqueeBubbleOpacity(phase: Float): Float {
    val appear = (phase / 0.16f).coerceIn(0f, 1f)
    val disappear = ((1f - phase) / 0.28f).coerceIn(0f, 1f)
    val appearEase = appear * appear * (3f - 2f * appear)
    return appearEase * disappear * disappear
}

private fun marqueeBubbleRise(phase: Float): Float = (phase / 0.72f).coerceIn(0f, 1f)

private fun marqueeStableRandom(seed: Int): Float {
    var value = seed xor (seed ushr 16)
    value *= -1640531527
    value = value xor (value ushr 16)
    return (value and 0x7fffffff) / 2147483647f
}
