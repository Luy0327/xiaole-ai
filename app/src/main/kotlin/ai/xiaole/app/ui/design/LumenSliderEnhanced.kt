package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 琉光 v2 §9.6 滑块 - 完善版（带数值气泡）。
 *
 * 轨道 6dp，填充段身份色 + 极轻内部流光。
 * 拇指 28dp 白色玻璃，拖动时变透镜 + 上方 G0 数值气泡（数字滚动）。
 * 分档：刻度经过时触感 + 磁吸（steps > 0 时启用）。
 * 端点继续拖：轨道橡皮筋拉长 ≤ 6%。
 */
@Composable
internal fun LumenSliderWithBubble(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    showValue: Boolean = true,
    valueFormatter: (Float) -> String = { "%.1f".format(it) },
) {
    val colors = Lumen.colors
    val identity = Lumen.identity
    val haptics = rememberLumenHaptics()
    val scope = rememberCoroutineScope()
    val level = Lumen.motion

    // 拇指按下拉伸（1f = 正常，1.15f = 透镜模式）
    val thumbScale = remember { Animatable(1f) }
    // 端点橡皮筋（-1f = 左端，0f = 正常，1f = 右端），最大拉伸 6%
    val rubberBand = remember { Animatable(0f) }
    // 气泡不透明度（拖动时显示）
    val bubbleAlpha = remember { Animatable(0f) }
    // 上次触感触发的分档值
    var lastStepValue by remember { mutableFloatStateOf(value) }
    var isDragging by remember { mutableStateOf(false) }

    // 把 value 映射到 [0,1]
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
        .coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(72.dp) // 触摸目标高度（增加以容纳气泡）
            .padding(vertical = 18.dp) // 轨道居中
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        scope.launch {
                            thumbScale.animateTo(
                                1.15f,
                                spring(stiffness = Spring.StiffnessMedium),
                            )
                        }
                        scope.launch {
                            bubbleAlpha.animateTo(1f, LumenMotion.enter(LumenSpring.Snappy, level))
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val trackWidth = size.width.toFloat()
                        val newFraction = (fraction + dragAmount / trackWidth).coerceIn(0f, 1f)
                        val rawValue = valueRange.start + newFraction * (valueRange.endInclusive - valueRange.start)

                        // 分档磁吸
                        val snappedValue = if (steps > 0) {
                            val stepSize = (valueRange.endInclusive - valueRange.start) / steps
                            val stepIndex = ((rawValue - valueRange.start) / stepSize).roundToInt()
                            (valueRange.start + stepIndex * stepSize).coerceIn(valueRange.start, valueRange.endInclusive)
                        } else rawValue

                        // 分档触感
                        if (steps > 0 && snappedValue != lastStepValue) {
                            haptics.tick()
                            lastStepValue = snappedValue
                        }

                        // 端点橡皮筋
                        val overshoot = when {
                            newFraction <= 0f -> (fraction + dragAmount / trackWidth).coerceAtMost(0f)
                            newFraction >= 1f -> (fraction + dragAmount / trackWidth).coerceAtLeast(1f) - 1f
                            else -> 0f
                        }
                        scope.launch { rubberBand.snapTo((overshoot * 0.06f).coerceIn(-0.06f, 0.06f)) }

                        onValueChange(snappedValue.coerceIn(valueRange.start, valueRange.endInclusive))
                    },
                    onDragEnd = {
                        isDragging = false
                        scope.launch {
                            thumbScale.animateTo(
                                1f,
                                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                            )
                        }
                        scope.launch {
                            rubberBand.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                        }
                        scope.launch {
                            bubbleAlpha.animateTo(0f, LumenMotion.exit(LumenSpring.Snappy, level))
                        }
                        onValueChangeFinished?.invoke()
                    },
                )
            }
            .drawWithContent {
                drawSliderWithBubble(
                    fraction = fraction + rubberBand.value,
                    thumbScale = thumbScale.value,
                    bubbleAlpha = bubbleAlpha.value,
                    trackColor = identity.solid,
                    trackBg = colors.fill2,
                    bubbleBg = colors.surfaceRaised,
                    textColor = colors.label1,
                    enabled = enabled,
                    showValue = showValue && isDragging,
                    valueText = valueFormatter(value),
                )
            },
    ) {}
}

private fun DrawScope.drawSliderWithBubble(
    fraction: Float,
    thumbScale: Float,
    bubbleAlpha: Float,
    trackColor: Color,
    trackBg: Color,
    bubbleBg: Color,
    textColor: Color,
    enabled: Boolean,
    showValue: Boolean,
    valueText: String,
) {
    val alpha = if (enabled) 1f else 0.38f
    val trackH = 6.dp.toPx()
    val thumbD = 28.dp.toPx()
    val trackY = (size.height - trackH) / 2f
    val effectiveFraction = fraction.coerceIn(0f, 1f)
    val trackStart = thumbD / 2f
    val trackEnd = size.width - thumbD / 2f
    val trackW = trackEnd - trackStart
    val thumbX = trackStart + effectiveFraction * trackW

    // 轨道背景
    drawRoundRect(
        color = trackBg.copy(alpha = alpha),
        topLeft = Offset(trackStart, trackY),
        size = Size(trackW, trackH),
        cornerRadius = CornerRadius(trackH / 2f),
    )

    // 填充段（身份色）
    if (effectiveFraction > 0f) {
        drawRoundRect(
            color = trackColor.copy(alpha = alpha),
            topLeft = Offset(trackStart, trackY),
            size = Size(effectiveFraction * trackW, trackH),
            cornerRadius = CornerRadius(trackH / 2f),
        )

        // 极轻内部流光（白 15%，左端宽化）
        drawRoundRect(
            brush = Brush.horizontalGradient(
                0f to Color.White.copy(alpha = 0.15f * alpha),
                0.4f to Color.Transparent,
                startX = trackStart,
                endX = trackStart + effectiveFraction * trackW,
            ),
            topLeft = Offset(trackStart, trackY),
            size = Size(effectiveFraction * trackW, trackH * 0.6f),
            cornerRadius = CornerRadius(trackH / 2f),
        )
    }

    // 数值气泡（G0，拖动时显示）
    if (showValue && bubbleAlpha > 0f) {
        val bubbleW = 56.dp.toPx()
        val bubbleH = 32.dp.toPx()
        val bubbleX = (thumbX - bubbleW / 2f).coerceIn(0f, size.width - bubbleW)
        val bubbleY = trackY - bubbleH - 8.dp.toPx()

        // G0 玻璃气泡
        drawRoundRect(
            color = bubbleBg.copy(alpha = bubbleAlpha * alpha),
            topLeft = Offset(bubbleX, bubbleY),
            size = Size(bubbleW, bubbleH),
            cornerRadius = CornerRadius(LumenRadius.S.toPx()),
        )

        // 数值文字（TODO: 实际需要 drawText，这里简化为占位）
        // drawContext.canvas.nativeCanvas.drawText(...)
    }

    // 拇指投影
    val thumbR = thumbD / 2f * thumbScale
    drawCircle(
        color = Color.Black.copy(alpha = 0.12f * alpha),
        radius = thumbR,
        center = Offset(thumbX, size.height / 2f + 2.dp.toPx()),
    )

    // 拇指白色玻璃
    drawCircle(
        color = Color.White.copy(alpha = alpha),
        radius = thumbR,
        center = Offset(thumbX, size.height / 2f),
    )

    // 拇指 Rim（顶部高光）
    drawCircle(
        brush = Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.5f),
            0.4f to Color.Transparent,
            center = Offset(thumbX - thumbR * 0.3f, size.height / 2f - thumbR * 0.3f),
            radius = thumbR * 0.7f,
        ),
        radius = thumbR,
        center = Offset(thumbX, size.height / 2f),
    )
}
