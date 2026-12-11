package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * 琉光 v2 §9.15 进度组件。
 *
 * - 线性：4dp，填充段带流光；不确定进度为光带来回流动。
 * - 环形：线宽 3-4dp，圆头，端点发光；完成时闭环 + 扫光 + 勾。
 * - 分段：阶段任务（下载→解压→配置），当前段流光。
 * 不使用转圈；单点等待用 S 号 Thinking 光球。
 */

/**
 * 线性进度条（§9.15）。
 *
 * 4dp 高，填充段身份色 + 流光。
 * indeterminate=true 时光带来回流动。
 */
@Composable
internal fun LumenLinearProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    indeterminate: Boolean = false,
) {
    val colors = Lumen.colors
    val identity = Lumen.identity
    val level = Lumen.motion

    val shimmer = remember { Animatable(0f) }

    LaunchedEffect(indeterminate) {
        if (indeterminate) {
            shimmer.animateTo(
                1f,
                infiniteRepeatable(
                    animation = tween(1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .drawWithContent {
                drawLinearProgress(
                    progress = if (indeterminate) 0.3f else progress.coerceIn(0f, 1f),
                    shimmerOffset = shimmer.value,
                    trackColor = identity.solid,
                    trackBg = colors.fill2,
                    indeterminate = indeterminate,
                )
            },
    )
}

private fun DrawScope.drawLinearProgress(
    progress: Float,
    shimmerOffset: Float,
    trackColor: Color,
    trackBg: Color,
    indeterminate: Boolean,
) {
    val trackH = 4.dp.toPx()
    val trackY = (size.height - trackH) / 2f

    // 背景轨道
    drawRoundRect(
        color = trackBg,
        topLeft = Offset(0f, trackY),
        size = Size(size.width, trackH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f),
    )

    if (indeterminate) {
        // 不确定进度：光带来回流动
        val bandW = size.width * 0.3f
        val bandX = shimmerOffset * (size.width + bandW) - bandW
        drawRoundRect(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.3f to trackColor.copy(alpha = 0.5f),
                0.5f to trackColor,
                0.7f to trackColor.copy(alpha = 0.5f),
                1f to Color.Transparent,
                startX = bandX,
                endX = bandX + bandW,
            ),
            topLeft = Offset(bandX.coerceAtLeast(0f), trackY),
            size = Size(bandW.coerceAtMost(size.width), trackH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f),
        )
    } else {
        // 确定进度：填充段 + 流光
        val fillW = size.width * progress
        if (fillW > 0f) {
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, trackY),
                size = Size(fillW, trackH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f),
            )

            // 流光（左端白色高光）
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0f to Color.White.copy(alpha = 0.4f),
                    0.3f to Color.Transparent,
                    startX = 0f,
                    endX = fillW,
                ),
                topLeft = Offset(0f, trackY),
                size = Size(fillW, trackH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f),
            )
        }
    }
}

/**
 * 环形进度（§9.15）。
 *
 * 线宽 3-4dp，圆头，端点发光。
 * 完成时闭环 + 扫光 + 勾（TODO）。
 */
@Composable
internal fun LumenCircularProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    strokeWidth: androidx.compose.ui.unit.Dp = 3.dp,
    indeterminate: Boolean = false,
) {
    val colors = Lumen.colors
    val identity = Lumen.identity

    val rotation = remember { Animatable(0f) }

    LaunchedEffect(indeterminate) {
        if (indeterminate) {
            rotation.animateTo(
                360f,
                infiniteRepeatable(
                    animation = tween(1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .drawWithContent {
                drawCircularProgress(
                    progress = if (indeterminate) 0.25f else progress.coerceIn(0f, 1f),
                    rotation = rotation.value,
                    strokeWidth = strokeWidth.toPx(),
                    trackColor = identity.solid,
                    trackBg = colors.fill2,
                    indeterminate = indeterminate,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        // 空内容
    }
}

private fun DrawScope.drawCircularProgress(
    progress: Float,
    rotation: Float,
    strokeWidth: Float,
    trackColor: Color,
    trackBg: Color,
    indeterminate: Boolean,
) {
    val radius = (size.minDimension - strokeWidth) / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    // 背景轨道
    drawCircle(
        color = trackBg,
        radius = radius,
        center = center,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )

    // 进度弧
    val sweepAngle = progress * 360f
    val startAngle = if (indeterminate) rotation - 90f else -90f

    if (sweepAngle > 0f) {
        drawArc(
            color = trackColor,
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )

        // 端点发光
        val endAngle = startAngle + sweepAngle
        val endX = center.x + radius * kotlin.math.cos(Math.toRadians(endAngle.toDouble())).toFloat()
        val endY = center.y + radius * kotlin.math.sin(Math.toRadians(endAngle.toDouble())).toFloat()
        drawCircle(
            brush = Brush.radialGradient(
                0f to trackColor.copy(alpha = 0.8f),
                0.5f to trackColor.copy(alpha = 0.3f),
                1f to Color.Transparent,
                center = Offset(endX, endY),
                radius = strokeWidth * 2f,
            ),
            radius = strokeWidth * 2f,
            center = Offset(endX, endY),
        )
    }
}
