package io.github.luy.xiaoleai.ui.components.chat

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.runtime.FloatState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.LayoutDirection
import io.github.luy.xiaoleai.agent.plugin.ArmorProfile
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import kotlin.math.abs
import kotlin.math.sin

internal fun Modifier.armorDevilBackdrop(profile: ArmorProfile, effects: ComposerEffects): Modifier = drawWithCache {
    val gpt = profile == ArmorProfile.GPT
    val face = ArmorDevil(effects, gpt)
    val diameter = minOf(MapleDimens.Composer.ArmorMascot.toPx(), size.height)
    val inset = diameter / 2f + MapleDimens.GroupSpacing.toPx()
    val center = if (layoutDirection == LayoutDirection.Ltr) size.width - inset else inset
    onDrawBehind {
        val active = if (gpt) effects.gpt.value else effects.fish.value
        val time = effects.clock.floatValue + if (gpt) 0f else 1.35f
        val sway = sin(time * 3.1f)
        val lift = sin(time * 4.2f) * diameter * (0.025f + 0.045f * active)
        drawIntoCanvas { canvas ->
            face.draw(
                canvas.nativeCanvas, center, size.height / 2f + lift, diameter,
                tilt = (if (gpt) -8f else 8f) + sway * (3f + 7f * active),
                opacity = 0.17f + 0.69f * active, time = time,
            )
        }
    }
}

private const val SHEET_DEVILS = 8
private const val SHEET_DEVIL_CYCLE_SECONDS = 3.6f
private val SheetDevilPhases = floatArrayOf(0.02f, 0.17f, 0.31f, 0.46f, 0.59f, 0.72f, 0.84f, 0.93f)

internal fun Modifier.ultraArmorDevilBackdrop(
    profile: ArmorProfile?,
    palette: UltraPalette,
    blue: Int,
    surface: Int,
    clock: FloatState,
    presence: Float,
): Modifier = drawWithCache {
    if (profile == null) return@drawWithCache onDrawBehind { }
    val face = ArmorDevil(palette, blue, surface, profile == ArmorProfile.GPT)
    val diameter = MapleDimens.Composer.ArmorMascot.toPx() * 0.62f
    onDrawBehind {
        if (presence <= 0.01f) return@onDrawBehind
        val time = clock.floatValue
        val cycle = (time / SHEET_DEVIL_CYCLE_SECONDS).toInt()
        val cycleProgress = time / SHEET_DEVIL_CYCLE_SECONDS
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            repeat(SHEET_DEVILS) { index ->
                val phase = fraction(cycleProgress + SheetDevilPhases[index])
                val opacity = bubbleOpacity(phase) * presence * 0.56f
                if (opacity <= 0.01f) return@repeat
                val xRandom = stableRandom(cycle * 97 + index * 17 + if (profile == ArmorProfile.GPT) 11 else 37)
                val yRandom = stableRandom(cycle * 131 + index * 29 + if (profile == ArmorProfile.GPT) 23 else 53)
                val side = index % 6
                val x = when (side) {
                    0, 2, 4 -> size.width * (0.055f + xRandom * 0.075f)
                    1, 3, 5 -> size.width * (0.945f - xRandom * 0.075f)
                    else -> size.width * (0.5f + (xRandom - 0.5f) * 0.8f)
                }
                val y = when (side) {
                    0, 1 -> size.height * (0.17f + yRandom * 0.16f)
                    2, 3 -> size.height * (0.43f + yRandom * 0.16f)
                    4, 5 -> size.height * (0.68f + yRandom * 0.14f)
                    else -> size.height * (0.86f + yRandom * 0.06f)
                }
                val dance = sin(time * (3.4f + index * 0.11f) + index) 
                val bob = sin(time * (4.1f + index * 0.08f) + index * 1.7f)
                val sizeScale = 0.72f + stableRandom(index * 41 + if (profile == ArmorProfile.GPT) 7 else 19) * 0.34f
                face.draw(
                    native,
                    x + dance * diameter * 0.28f,
                    y + bob * diameter * 0.2f - diameter * (0.2f + 0.55f * bubbleRise(phase)),
                    diameter * sizeScale * (0.84f + 0.2f * bubbleRise(phase)),
                    tilt = dance * 7f + if (profile == ArmorProfile.GPT) -6f else 6f,
                    opacity = opacity,
                    time = time + index * 0.31f,
                )
            }
        }
    }
}

private fun bubbleOpacity(phase: Float): Float {
    val appear = (phase / 0.16f).coerceIn(0f, 1f)
    val disappear = ((1f - phase) / 0.28f).coerceIn(0f, 1f)
    val appearEase = appear * appear * (3f - 2f * appear)
    return appearEase * disappear * disappear
}

private fun bubbleRise(phase: Float): Float = (phase / 0.72f).coerceIn(0f, 1f)

private fun stableRandom(seed: Int): Float {
    var value = seed xor (seed ushr 16)
    value *= -1640531527
    value = value xor (value ushr 16)
    return (value and 0x7fffffff) / 2147483647f
}

private fun fraction(value: Float): Float = value - value.toInt()

internal class ArmorDevil(
    blue: Int,
    thumbRing: Int,
    surface: Int,
    gpt: Boolean,
) {
    constructor(effects: ComposerEffects, gpt: Boolean) : this(
        blue = effects.blue,
        thumbRing = effects.palette.thumbRing.toArgb(),
        surface = effects.surface,
        gpt = gpt,
    )

    constructor(palette: UltraPalette, blue: Int, surface: Int, gpt: Boolean) : this(
        blue = blue,
        thumbRing = palette.thumbRing.toArgb(),
        surface = surface,
        gpt = gpt,
    )

    private val head = Path().apply {
        moveTo(-10f, -11f)
        quadTo(-7f, -7f, -3.5f, -7f)
        quadTo(0f, -8.1f, 3.5f, -7f)
        quadTo(7f, -7f, 10f, -11f)
        quadTo(11.5f, -6f, 9f, -2.5f)
        cubicTo(11.5f, 4f, 7f, 10f, 0f, 10f)
        cubicTo(-7f, 10f, -11.5f, 4f, -9f, -2.5f)
        quadTo(-11.5f, -6f, -10f, -11f)
        close()
    }
    private val eyes = Path().apply {
        moveTo(-6.7f, -3.2f)
        lineTo(-1.4f, -0.6f)
        cubicTo(-1.8f, 2.8f, -6.8f, 2f, -6.7f, -3.2f)
        moveTo(6.7f, -3.2f)
        lineTo(1.4f, -0.6f)
        cubicTo(1.8f, 2.8f, 6.8f, 2f, 6.7f, -3.2f)
    }
    private val grin = Path().apply {
        moveTo(-5.3f, 2.6f)
        quadTo(0f, 5.3f, 5.5f, 2f)
        cubicTo(4.1f, 6.1f, -1.4f, 9.2f, -5.3f, 2.6f)
    }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            -7f, -7f, 7f, 8f, blue,
            if (gpt) thumbRing else blue, Shader.TileMode.CLAMP,
        )
    }
    private val features = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = surface }

    fun draw(canvas: Canvas, centerX: Float, centerY: Float, diameter: Float, tilt: Float, opacity: Float, time: Float) {
        val scale = diameter / 24f
        val smirk = (sin(time * 3.1f) + 1f) * 0.5f
        val blink = (abs(time % 2.65f - 1.9f) * 8f).coerceIn(0.08f, 1f)
        val count = canvas.save()
        canvas.translate(centerX, centerY)
        canvas.scale(scale, scale)
        canvas.rotate(tilt)
        body.alpha = (opacity * 30f).toInt()
        canvas.drawCircle(0f, 0f, 12f, body)
        body.alpha = (opacity * 255f).toInt()
        features.alpha = body.alpha
        canvas.drawPath(head, body)
        canvas.save()
        canvas.scale(1f, blink * (1f - 0.24f * smirk), 0f, -0.6f)
        canvas.drawPath(eyes, features)
        canvas.restore()
        canvas.scale(0.78f + 0.32f * smirk, 0.65f + 0.45f * smirk, 0f, 3f)
        canvas.drawPath(grin, features)
        canvas.restoreToCount(count)
    }
}
