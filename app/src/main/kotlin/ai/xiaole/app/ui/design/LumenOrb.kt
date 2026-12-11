package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 琉光 v2 §8 光球 Orb（全局主角）。
 *
 * 结构：辉光 + 玻璃透镜外壳（G0）+ 光核 + 焦散 + 高光。
 *
 * 尺寸档：XS(14dp) / S(24dp) / M(40dp) / L(128dp) / XL(220dp)。
 */

/** §8.3 光球状态。 */
internal enum class OrbStatus {
    /** 空闲：缓慢流动，呼吸 1.0↔1.035，4.2s 正弦。 */
    Idle,
    /** 听：随音量翻涌，表面驻波起伏 0.92–1.3。 */
    Listening,
    /** 思考：流速 ×3，外壳一道光弧绕行 1.8s/圈。 */
    Thinking,
    /** 执行：Acting 色，拖出光尾，3 颗轨道粒子 1.2s/圈。 */
    Acting,
    /** 说：随 TTS 振幅脉动，底部焦散随音节闪烁。 */
    Speaking,
    /** 等你：Waiting 色，双脉冲环扩散，2 次 + 停 1.4s。 */
    Waiting,
    /** 完成：白热闪亮，收缩 0.86 → 回弹 + 火花，一次 900ms。 */
    Done,
    /** 出错：Error 色，流动停滞，裂纹光 + 抖动。 */
    Error,
}

/** §8.2 光球尺寸档。 */
internal enum class OrbSize(val dp: Dp) {
    /** 列表项、会话项状态。 */
    XS(14.dp),
    /** 顶栏、执行胶囊、工作条。 */
    S(24.dp),
    /** 消息头、输入栏。 */
    M(40.dp),
    /** 首页空态、任务详情头部。 */
    L(128.dp),
    /** 启动、全屏语音、唤醒浮层。 */
    XL(220.dp),
}

/**
 * 光球状态持有者（§8.2）：按会话/Agent 区分，跨页面共享，支持共享元素过渡。
 */
@Stable
internal class OrbState(initialStatus: OrbStatus = OrbStatus.Idle) {
    var status: OrbStatus by mutableStateOf(initialStatus)

    /** 听/说时的实时音量/振幅（0–1）。 */
    var audioLevel: Float by mutableStateOf(0f)

    /** 可拖拽时的拖动偏移（首页空态/空态页彩蛋）。 */
    var dragOffsetX by mutableFloatStateOf(0f)
    var dragOffsetY by mutableFloatStateOf(0f)
}

/**
 * 光球组件。
 *
 * [state] 控制状态与音量；[identity] 提供身份色；[size] 确定尺寸档。
 * [draggable] 为 true 时可拖动（首页空态彩蛋，§8.4）。
 */
@Composable
internal fun Orb(
    state: OrbState,
    identity: IdentityPalette,
    size: OrbSize,
    modifier: Modifier = Modifier,
    draggable: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = Lumen.colors
    val motion = LocalMotionLevel.current
    val light = LocalLightSource.current

    // 状态颜色
    val statusColor = when (state.status) {
        OrbStatus.Acting -> colors.status.acting
        OrbStatus.Waiting -> colors.status.waiting
        OrbStatus.Done -> colors.status.done
        OrbStatus.Error -> colors.status.error
        else -> identity.solid
    }

    // 呼吸动画（Idle：4.2s 正弦，1.0↔1.035）
    val breathe = if (state.status == OrbStatus.Idle && LumenMotion.decorative(motion)) {
        val transition = rememberInfiniteTransition(label = "orbBreathe")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "breathePhase",
        )
        1f + 0.035f * sin(phase * 2f * PI.toFloat())
    } else {
        1f
    }

    // 旋转光弧（Thinking: 1.8s/圈，Acting: 1.2s/圈）
    val arcRotation = if (
        (state.status == OrbStatus.Thinking || state.status == OrbStatus.Acting) &&
        LumenMotion.decorative(motion)
    ) {
        val period = if (state.status == OrbStatus.Thinking) 1800 else 1200
        val transition = rememberInfiniteTransition(label = "orbArc")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(period, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "arcAngle",
        )
    } else {
        null
    }

    // 拖动手势（首页空态彩蛋，§8.4）
    var dragModifier = modifier
    if (draggable) {
        dragModifier = dragModifier.pointerInput(Unit) {
            detectDragGestures(
                onDrag = { _, dragAmount ->
                    state.dragOffsetX += dragAmount.x
                    state.dragOffsetY += dragAmount.y
                },
                onDragEnd = {
                    // spring.jelly 回弹到中心
                    // TODO: 使用 Animatable 平滑回弹
                    state.dragOffsetX = 0f
                    state.dragOffsetY = 0f
                },
            )
        }
    }

    // 点击处理（§8.4）
    if (onClick != null || onLongClick != null) {
        dragModifier = dragModifier.pressable(
            onClick = onClick ?: {},
            onLongClick = onLongClick,
            shape = androidx.compose.foundation.shape.CircleShape,
            enabled = onClick != null || onLongClick != null,
        )
    }

    Box(
        modifier = dragModifier.size(size.dp),
    ) {
        // Acting 轨道粒子（在光球外侧）
        if (state.status == OrbStatus.Acting && LumenMotion.decorative(motion)) {
            ActingParticlesEffect(
                size = size,
                color = colors.status.acting,
                modifier = Modifier,
            )
        }

        // Waiting 双脉冲环（在光球外侧）
        if (state.status == OrbStatus.Waiting && LumenMotion.decorative(motion)) {
            WaitingPulseEffect(
                size = size,
                color = colors.status.waiting,
                modifier = Modifier,
            )
        }

        Canvas(Modifier.size(size.dp)) {
            val radius = size.dp.toPx() / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // 1. 辉光（1.6× 光球，模糊）
            val glowAlpha = when (state.status) {
                OrbStatus.Idle -> 0.6f
                OrbStatus.Thinking, OrbStatus.Speaking -> 0.8f
                OrbStatus.Acting -> 1.0f
                OrbStatus.Done -> 1.2f
                OrbStatus.Error -> 0.7f
                else -> 0.6f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    0f to identity.glow.copy(alpha = glowAlpha * 0.3f),
                    0.5f to identity.glow.copy(alpha = glowAlpha * 0.1f),
                    1f to Color.Transparent,
                    center = center,
                    radius = radius * 1.6f,
                ),
                radius = radius * 1.6f,
                center = center,
            )

            // 2. 光核（身份色径向渐变，中心白热）
            val coreScale = breathe * when (state.status) {
                OrbStatus.Listening -> 0.92f + state.audioLevel * 0.38f // 0.92–1.3
                OrbStatus.Speaking -> 1f + state.audioLevel * 0.15f
                OrbStatus.Done -> 0.86f // 收缩后回弹由外部动画控制
                else -> 1f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.9f),
                    0.3f to statusColor,
                    0.7f to identity.glow,
                    1f to statusColor.copy(alpha = 0.6f),
                    center = center,
                    radius = radius * 0.85f * coreScale,
                ),
                radius = radius * 0.85f * coreScale,
                center = center,
            )

            // 3. 外壳 Rim（G0 玻璃描边，随光源，§8.1）
            drawOrbRim(center, radius, light.current, statusColor)

            // 4. 旋转光弧（Thinking/Acting）
            arcRotation?.value?.let { angle ->
                drawOrbArc(center, radius, angle, statusColor)
            }

            // 5. 高光（左上小椭圆，白 70%）
            val lightDir = light.current.direction
            val highlightOffset = Offset(
                center.x + lightDir.x * radius * 0.3f,
                center.y + lightDir.y * radius * 0.3f,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.7f * light.current.intensity),
                radius = radius * 0.15f,
                center = highlightOffset,
            )
        }
    }
}

/** 绘制旋转光弧（Thinking/Acting，§8.3）。 */
private fun DrawScope.drawOrbArc(center: Offset, radius: Float, angleDeg: Float, color: Color) {
    val arcRadius = radius * 0.9f
    val startAngle = angleDeg - 90f
    val sweepAngle = 120f

    // 光弧：从起点到终点渐变淡出
    for (i in 0 until 30) {
        val angle = startAngle + (sweepAngle * i / 30f)
        val alpha = 1f - (i / 30f)
        val x = center.x + cos(Math.toRadians(angle.toDouble())).toFloat() * arcRadius
        val y = center.y + sin(Math.toRadians(angle.toDouble())).toFloat() * arcRadius
        drawCircle(
            color = color.copy(alpha = alpha * 0.6f),
            radius = radius * 0.08f * (1f - i / 30f * 0.5f),
            center = Offset(x, y),
        )
    }
}

/** 绘制光球 Rim（G0 玻璃描边，随光源方向扫掠，§8.1）。 */
private fun DrawScope.drawOrbRim(center: Offset, radius: Float, light: LightState, color: Color) {
    val rimWidth = 0.75f
    val dir = light.direction
    val rimRadius = radius * 0.95f

    // Rim 扫掠渐变：迎光亮、侧面暗、背光中等（§2.1 玻璃配方）
    drawCircle(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.6f * light.intensity),
            0.5f to Color.White.copy(alpha = 0.06f * light.intensity),
            1f to Color.White.copy(alpha = 0.25f * light.intensity),
            start = Offset(center.x + dir.x * rimRadius, center.y + dir.y * rimRadius),
            end = Offset(center.x - dir.x * rimRadius, center.y - dir.y * rimRadius),
        ),
        radius = rimRadius,
        center = center,
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = rimWidth),
    )
}

/** 绘制 Waiting 双脉冲环（§8.3）。 */
@Composable
private fun WaitingPulseEffect(size: OrbSize, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "waitingPulse")

    // 第一个脉冲：0-700ms
    val pulse1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
            initialStartOffset = androidx.compose.animation.core.StartOffset(0),
        ),
        label = "pulse1",
    )

    // 第二个脉冲：350-1050ms（延迟 350ms）
    val pulse2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
            initialStartOffset = androidx.compose.animation.core.StartOffset(350),
        ),
        label = "pulse2",
    )

    Canvas(modifier.size(size.dp * 2f)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val baseRadius = size.dp.toPx() / 2f

        // 绘制两个扩散环
        listOf(pulse1, pulse2).forEach { progress ->
            if (progress < 0.8f) { // 只显示前 80% 的扩散过程
                val ringRadius = baseRadius * (1f + progress * 0.5f)
                val alpha = (1f - progress) * 0.4f
                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = ringRadius,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                )
            }
        }
    }
}

/** 绘制 Acting 轨道粒子（§8.3）。 */
@Composable
private fun ActingParticlesEffect(size: OrbSize, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "actingParticles")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "particleRotation",
    )

    Canvas(modifier.size(size.dp)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val orbitRadius = size.dp.toPx() / 2f * 1.2f

        // 3 颗粒子，均匀分布
        for (i in 0 until 3) {
            val angle = rotation + (i * 120f)
            val x = center.x + cos(Math.toRadians(angle.toDouble())).toFloat() * orbitRadius
            val y = center.y + sin(Math.toRadians(angle.toDouble())).toFloat() * orbitRadius

            drawCircle(
                color = color,
                radius = size.dp.toPx() * 0.06f,
                center = Offset(x, y),
            )
        }
    }
}
