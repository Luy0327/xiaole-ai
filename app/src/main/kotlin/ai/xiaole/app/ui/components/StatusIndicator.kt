package ai.xiaole.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.ui.app.LocalUi2ColorTokens

/**
 * 状态指示器：三重编码（形状 + 语义色 + screen-reader 文字）。
 * 色值来自 [LocalUi2ColorTokens] 令牌，不硬编码。
 * RUNNING 状态带旋转动画；节能：只在可见时运行（标准 Compose lazy 行为）。
 */
@Composable
internal fun StatusIndicator(
    status: ScheduledTaskRunStatus?,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
) {
    val tokens = LocalUi2ColorTokens.current
    val spec = StatusMatrix.of(status.toRunStatusKey())
    val color by animateColorAsState(
        targetValue = spec.tokens.first().resolve(tokens),
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "status_indicator_color",
    )

    val isRunning = status == ScheduledTaskRunStatus.RUNNING
    val rotation = rememberRotationIfRunning(isRunning)

    val contentDesc = stringResource(
        if (status == null) R.string.ui2_inbox_status_never_run else spec.labelRes,
    )

    Canvas(
        modifier = modifier
            .size(size)
            .rotate(rotation)
            .semantics { contentDescription = contentDesc },
    ) {
        drawStatusShape(spec.shape, color, size.toPx())
    }
}

/**
 * 按任意 [StatusSpec]（证据、风险、健康）绘制形状 + 令牌色，并把常驻文字写进语义。
 * 运行态请用 [StatusIndicator]（带旋转动画与“从未运行”文案）。
 */
@Composable
internal fun StatusSpecIndicator(
    spec: StatusSpec,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
) {
    val color = spec.tokens.first().resolve(LocalUi2ColorTokens.current)
    val contentDesc = stringResource(spec.labelRes)
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDesc },
    ) {
        drawStatusShape(spec.shape, color, size.toPx())
    }
}

/** 与 [StatusIndicator] 同源的状态色，用于文字/色条，保证形状、文字、颜色三重编码一致。 */
@Composable
internal fun statusColor(status: ScheduledTaskRunStatus?): Color =
    StatusMatrix.of(status.toRunStatusKey()).tokens.first().resolve(LocalUi2ColorTokens.current)

internal fun ScheduledTaskRunStatus?.toRunStatusKey(): RunStatusKey = when (this) {
    null -> RunStatusKey.QUEUED
    ScheduledTaskRunStatus.RUNNING -> RunStatusKey.RUNNING
    ScheduledTaskRunStatus.WAITING_FOR_DECISION -> RunStatusKey.AWAITING_DECISION
    ScheduledTaskRunStatus.UNKNOWN_RESULT -> RunStatusKey.UNKNOWN_RESULT
    ScheduledTaskRunStatus.DELIVERED,
    ScheduledTaskRunStatus.NO_CHANGE,
    -> RunStatusKey.SUCCEEDED
    ScheduledTaskRunStatus.SKIPPED -> RunStatusKey.SKIPPED
    ScheduledTaskRunStatus.FAILED,
    ScheduledTaskRunStatus.TIMEOUT,
    -> RunStatusKey.FAILED
    ScheduledTaskRunStatus.CANCELLED -> RunStatusKey.CANCELLED
    ScheduledTaskRunStatus.INTERRUPTED -> RunStatusKey.INTERRUPTED
}

/** 只在 RUNNING 时分配 InfiniteTransition，其它状态返回 0f。 */
@Composable
private fun rememberRotationIfRunning(running: Boolean): Float {
    return if (running) {
        val transition = rememberInfiniteTransition(label = "status_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "status_spin_angle",
        )
        angle
    } else {
        0f
    }
}

private fun DrawScope.drawStatusShape(
    shape: StatusShape,
    color: Color,
    sizePx: Float,
) {
    val r = sizePx / 2f
    val cx = size.width / 2f
    val cy = size.height / 2f
    val stroke = Stroke(width = sizePx * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val strokeThin = Stroke(width = sizePx * 0.11f, cap = StrokeCap.Round)

    when (shape) {
        StatusShape.HOLLOW_CLOCK -> {
            drawCircle(color = color, radius = r * 0.82f, style = strokeThin)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx, cy), androidx.compose.ui.geometry.Offset(cx, cy - r * 0.42f), sizePx * 0.11f, StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx, cy), androidx.compose.ui.geometry.Offset(cx + r * 0.32f, cy + r * 0.22f), sizePx * 0.11f, StrokeCap.Round)
        }
        StatusShape.RING_PROGRESS -> {
            // 旋转弧（270° 开口），配合外层 rotate 动画
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = 270f,
                useCenter = false,
                style = stroke,
                topLeft = androidx.compose.ui.geometry.Offset(cx - r * 0.72f, cy - r * 0.72f),
                size = androidx.compose.ui.geometry.Size(r * 1.44f, r * 1.44f),
            )
        }
        StatusShape.HAND_CIRCLE -> {
            drawCircle(color = color, radius = r * 0.82f, style = strokeThin)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx, cy + r * 0.45f), androidx.compose.ui.geometry.Offset(cx, cy - r * 0.22f), sizePx * 0.13f, StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx, cy - r * 0.22f), androidx.compose.ui.geometry.Offset(cx + r * 0.32f, cy - r * 0.05f), sizePx * 0.13f, StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx + r * 0.32f, cy - r * 0.05f), androidx.compose.ui.geometry.Offset(cx + r * 0.12f, cy + r * 0.26f), sizePx * 0.13f, StrokeCap.Round)
        }
        StatusShape.TRIANGLE_EXCLAIM -> {
            val path = Path().apply {
                moveTo(cx, cy - r * 0.78f)
                lineTo(cx + r * 0.9f, cy + r * 0.65f)
                lineTo(cx - r * 0.9f, cy + r * 0.65f)
                close()
            }
            drawPath(path, color = color, style = strokeThin)
            // 感叹号
            drawLine(color = color, start = androidx.compose.ui.geometry.Offset(cx, cy - r * 0.15f),
                end = androidx.compose.ui.geometry.Offset(cx, cy + r * 0.35f), strokeWidth = sizePx * 0.13f, cap = StrokeCap.Round)
            drawCircle(color = color, radius = sizePx * 0.07f, center = androidx.compose.ui.geometry.Offset(cx, cy - r * 0.3f))
        }
        StatusShape.BROKEN_RING -> {
            drawArc(color, 35f, 285f, false, androidx.compose.ui.geometry.Offset(cx - r * 0.82f, cy - r * 0.82f), androidx.compose.ui.geometry.Size(r * 1.64f, r * 1.64f), style = strokeThin)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx + r * 0.55f, cy - r * 0.55f), androidx.compose.ui.geometry.Offset(cx + r * 0.82f, cy - r * 0.82f), sizePx * 0.12f, StrokeCap.Round)
        }
        StatusShape.STOP_BLOCK_ON_RING -> {
            drawCircle(color = color, radius = r * 0.82f, style = strokeThin)
            drawRect(color = color, topLeft = androidx.compose.ui.geometry.Offset(cx - r * 0.32f, cy - r * 0.32f), size = androidx.compose.ui.geometry.Size(r * 0.64f, r * 0.64f))
        }
        StatusShape.LOCK -> {
            drawArc(color, 180f, 180f, false, androidx.compose.ui.geometry.Offset(cx - r * 0.42f, cy - r * 0.75f), androidx.compose.ui.geometry.Size(r * 0.84f, r * 0.9f), style = strokeThin)
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(cx - r * 0.58f, cy - r * 0.08f), androidx.compose.ui.geometry.Size(r * 1.16f, r * 0.86f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.12f), style = strokeThin)
        }
        StatusShape.PAUSE_BARS_CIRCLE -> {
            drawCircle(color = color, radius = r * 0.86f, style = strokeThin)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx - r * 0.25f, cy - r * 0.36f), androidx.compose.ui.geometry.Offset(cx - r * 0.25f, cy + r * 0.36f), sizePx * 0.14f, StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx + r * 0.25f, cy - r * 0.36f), androidx.compose.ui.geometry.Offset(cx + r * 0.25f, cy + r * 0.36f), sizePx * 0.14f, StrokeCap.Round)
        }
        StatusShape.LOOP_ARROW -> {
            drawArc(color, 45f, 275f, false, androidx.compose.ui.geometry.Offset(cx - r * 0.7f, cy - r * 0.7f), androidx.compose.ui.geometry.Size(r * 1.4f, r * 1.4f), style = stroke)
            val arrow = Path().apply {
                moveTo(cx + r * 0.22f, cy - r * 0.7f)
                lineTo(cx + r * 0.68f, cy - r * 0.74f)
                lineTo(cx + r * 0.53f, cy - r * 0.3f)
            }
            drawPath(arrow, color, style = stroke)
        }
        StatusShape.HALF_FILL_CHECK_CIRCLE -> {
            drawCircle(color = color, radius = r * 0.86f, style = strokeThin)
            drawArc(color, 90f, 180f, true, androidx.compose.ui.geometry.Offset(cx - r * 0.78f, cy - r * 0.78f), androidx.compose.ui.geometry.Size(r * 1.56f, r * 1.56f))
            val check = Path().apply {
                moveTo(cx - r * 0.35f, cy)
                lineTo(cx - r * 0.08f, cy + r * 0.3f)
                lineTo(cx + r * 0.4f, cy - r * 0.3f)
            }
            drawPath(check, color, style = stroke)
        }
        StatusShape.QUOTE_SOURCE_SQUARE -> {
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(cx - r * 0.72f, cy - r * 0.72f), androidx.compose.ui.geometry.Size(r * 1.44f, r * 1.44f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.12f), style = strokeThin)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx - r * 0.38f, cy - r * 0.18f), androidx.compose.ui.geometry.Offset(cx - r * 0.38f, cy + r * 0.2f), sizePx * 0.12f, StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx - r * 0.38f, cy - r * 0.18f), androidx.compose.ui.geometry.Offset(cx - r * 0.08f, cy - r * 0.18f), sizePx * 0.12f, StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx + r * 0.08f, cy - r * 0.18f), androidx.compose.ui.geometry.Offset(cx + r * 0.08f, cy + r * 0.2f), sizePx * 0.12f, StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx + r * 0.08f, cy - r * 0.18f), androidx.compose.ui.geometry.Offset(cx + r * 0.38f, cy - r * 0.18f), sizePx * 0.12f, StrokeCap.Round)
        }
        StatusShape.DASHED_CIRCLE -> {
            for (index in 0 until 8) {
                drawArc(color, index * 45f, 24f, false, androidx.compose.ui.geometry.Offset(cx - r * 0.8f, cy - r * 0.8f), androidx.compose.ui.geometry.Size(r * 1.6f, r * 1.6f), style = strokeThin)
            }
        }
        StatusShape.QUESTION_CIRCLE -> {
            // ? 圆圈
            drawCircle(color = color, radius = r * 0.86f, style = strokeThin)
            // 问号简化为一条短弧 + 点
            drawLine(color = color, start = androidx.compose.ui.geometry.Offset(cx, cy - r * 0.1f),
                end = androidx.compose.ui.geometry.Offset(cx, cy + r * 0.3f), strokeWidth = sizePx * 0.14f, cap = StrokeCap.Round)
            drawCircle(color = color, radius = sizePx * 0.08f, center = androidx.compose.ui.geometry.Offset(cx, cy - r * 0.3f))
        }
        StatusShape.OCTAGON_EXCLAIM -> {
            val corners = Path().apply {
                for (index in 0 until 8) {
                    val angle = Math.PI / 4.0 * index - Math.PI / 8.0
                    val x = cx + kotlin.math.cos(angle).toFloat() * r * 0.82f
                    val y = cy + kotlin.math.sin(angle).toFloat() * r * 0.82f
                    if (index == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(corners, color = color, style = strokeThin)
            val off = r * 0.38f
            drawLine(color = color, start = androidx.compose.ui.geometry.Offset(cx - off, cy - off),
                end = androidx.compose.ui.geometry.Offset(cx + off, cy + off), strokeWidth = sizePx * 0.14f, cap = StrokeCap.Round)
            drawLine(color = color, start = androidx.compose.ui.geometry.Offset(cx + off, cy - off),
                end = androidx.compose.ui.geometry.Offset(cx - off, cy + off), strokeWidth = sizePx * 0.14f, cap = StrokeCap.Round)
        }
        StatusShape.CHECK_CIRCLE -> {
            // ✓ 圆圈
            drawCircle(color = color, radius = r * 0.86f, style = strokeThin)
            val path = Path().apply {
                moveTo(cx - r * 0.42f, cy)
                lineTo(cx - r * 0.1f, cy + r * 0.38f)
                lineTo(cx + r * 0.44f, cy - r * 0.3f)
            }
            drawPath(path, color = color, style = stroke)
        }
        StatusShape.SLASH_CIRCLE -> {
            drawCircle(color = color, radius = r * 0.86f, style = strokeThin)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx - r * 0.48f, cy + r * 0.48f), androidx.compose.ui.geometry.Offset(cx + r * 0.48f, cy - r * 0.48f), sizePx * 0.13f, StrokeCap.Round)
        }
        StatusShape.SKIP_ARROW_CIRCLE -> {
            drawCircle(color = color, radius = r * 0.86f, style = strokeThin)
            val path = Path().apply {
                moveTo(cx - r * 0.4f, cy - r * 0.42f)
                lineTo(cx + r * 0.2f, cy)
                lineTo(cx - r * 0.4f, cy + r * 0.42f)
                moveTo(cx + r * 0.42f, cy - r * 0.4f)
                lineTo(cx + r * 0.42f, cy + r * 0.4f)
            }
            drawPath(path, color = color, style = stroke)
        }
        StatusShape.CROSS_ARROWS_CIRCLE -> {
            drawCircle(color = color, radius = r * 0.86f, style = strokeThin)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx - r * 0.38f, cy - r * 0.38f), androidx.compose.ui.geometry.Offset(cx + r * 0.38f, cy + r * 0.38f), sizePx * 0.12f, StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx + r * 0.38f, cy - r * 0.38f), androidx.compose.ui.geometry.Offset(cx - r * 0.38f, cy + r * 0.38f), sizePx * 0.12f, StrokeCap.Round)
            drawCircle(color = color, radius = sizePx * 0.09f, center = androidx.compose.ui.geometry.Offset(cx, cy))
        }
        StatusShape.HOLLOW_SHIELD,
        StatusShape.HALF_SHIELD,
        StatusShape.SOLID_SHIELD_EXCLAIM,
        -> {
            val shield = Path().apply {
                moveTo(cx, cy - r * 0.82f)
                lineTo(cx + r * 0.68f, cy - r * 0.54f)
                lineTo(cx + r * 0.58f, cy + r * 0.2f)
                lineTo(cx, cy + r * 0.82f)
                lineTo(cx - r * 0.58f, cy + r * 0.2f)
                lineTo(cx - r * 0.68f, cy - r * 0.54f)
                close()
            }
            if (shape == StatusShape.HALF_SHIELD || shape == StatusShape.SOLID_SHIELD_EXCLAIM) {
                drawPath(shield, color)
            }
            drawPath(shield, color, style = strokeThin)
            if (shape == StatusShape.SOLID_SHIELD_EXCLAIM) {
                drawLine(color, androidx.compose.ui.geometry.Offset(cx, cy - r * 0.35f), androidx.compose.ui.geometry.Offset(cx, cy + r * 0.1f), sizePx * 0.12f, StrokeCap.Round)
                drawCircle(color, sizePx * 0.07f, androidx.compose.ui.geometry.Offset(cx, cy + r * 0.38f))
            }
        }
        StatusShape.TRIANGLE -> {
            val triangle = Path().apply {
                moveTo(cx, cy - r * 0.8f)
                lineTo(cx + r * 0.8f, cy + r * 0.65f)
                lineTo(cx - r * 0.8f, cy + r * 0.65f)
                close()
            }
            drawPath(triangle, color, style = strokeThin)
        }
        StatusShape.OCTAGON -> {
            val octagon = Path().apply {
                for (index in 0 until 8) {
                    val angle = Math.PI / 4.0 * index - Math.PI / 8.0
                    val x = cx + kotlin.math.cos(angle).toFloat() * r * 0.82f
                    val y = cy + kotlin.math.sin(angle).toFloat() * r * 0.82f
                    if (index == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(octagon, color, style = strokeThin)
        }
    }
}
