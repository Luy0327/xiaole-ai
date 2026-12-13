package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 琉光 v2 §9.5 开关。
 *
 * 轨道 52×32dp，关闭 fill.2，开启身份色（从拇指位置向外扩散）。
 * 拇指为白色玻璃透镜（Rim + 小投影）。
 * 按住拉长为 1.35× 胶囊；拖动跟手；松手投掷预测决定状态，spring.bouncy 归位。
 */
@Composable
internal fun LumenSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = Lumen.colors
    val identity = Lumen.identity
    val haptics = rememberLumenHaptics()
    val scope = rememberCoroutineScope()
    val level = Lumen.motion

    // 拇指位置（0f = 关，1f = 开）
    val thumbPos = remember { Animatable(if (checked) 1f else 0f) }
    // 拇指拉伸（1f = 正常，1.35f = 按住拉长）
    val thumbStretch = remember { Animatable(1f) }
    // 轨道颜色扩散进度（0f = fill.2，1f = 身份色）
    val colorExpand = remember { Animatable(if (checked) 1f else 0f) }

    // 跟随 checked 变化
    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        launch {
            thumbPos.animateTo(
                target,
                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
            )
        }
        launch {
            colorExpand.animateTo(target, LumenMotion.duration(LumenDuration.Color, level))
        }
    }

    var dragStartX by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .width(52.dp)
            .height(32.dp)
            .pointerInput(enabled, checked) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragStartX = offset.x
                        scope.launch {
                            thumbStretch.animateTo(
                                1.35f,
                                spring(stiffness = Spring.StiffnessMedium),
                            )
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val trackWidth = size.width.toFloat()
                        val thumbRange = trackWidth - 32.dp.toPx()
                        val newPos = (thumbPos.value + dragAmount / thumbRange).coerceIn(0f, 1f)
                        scope.launch { thumbPos.snapTo(newPos) }
                        scope.launch { colorExpand.snapTo(newPos) }
                    },
                    onDragEnd = {
                        isDragging = false
                        scope.launch {
                            thumbStretch.animateTo(
                                1f,
                                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                            )
                        }
                        // 投掷预测：超过 50% 判定为对侧状态
                        val newChecked = thumbPos.value > 0.5f
                        if (newChecked != checked) {
                            haptics.tick()
                            onCheckedChange(newChecked)
                        } else {
                            // 回弹到原状态
                            val target = if (checked) 1f else 0f
                            scope.launch {
                                thumbPos.animateTo(
                                    target,
                                    spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
                                )
                            }
                            scope.launch {
                                colorExpand.animateTo(target, LumenMotion.duration(LumenDuration.Color, level))
                            }
                        }
                    },
                )
            }
            .pressable(
                onClick = {
                    haptics.tick()
                    onCheckedChange(!checked)
                },
                enabled = enabled,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
                haptics = false, // 已手动触发
                role = Role.Switch,
            )
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            }
            .drawWithContent {
                drawSwitch(
                    thumbPos = thumbPos.value,
                    thumbStretch = thumbStretch.value,
                    colorExpand = colorExpand.value,
                    trackOff = colors.fill2,
                    trackOn = identity.solid,
                    enabled = enabled,
                )
            },
        contentAlignment = Alignment.Center,
    ) {}
}

private fun DrawScope.drawSwitch(
    thumbPos: Float,
    thumbStretch: Float,
    colorExpand: Float,
    trackOff: Color,
    trackOn: Color,
    enabled: Boolean,
) {
    val alpha = if (enabled) 1f else 0.38f
    val trackW = size.width
    val trackH = size.height
    val cornerRadius = CornerRadius(trackH / 2f)

    // 轨道（从拇指位置向外扩散颜色）
    // 底层：关闭色
    drawRoundRect(
        color = trackOff.scaledAlpha(alpha),
        size = size,
        cornerRadius = cornerRadius,
    )
    // 叠层：开启色（按扩散进度裁剪）
    if (colorExpand > 0f) {
        val expandW = trackW * colorExpand
        val expandStart = (thumbPos * (trackW - 28.dp.toPx()) + 2.dp.toPx()).coerceIn(0f, trackW)
        clipRect(left = (expandStart - expandW).coerceAtLeast(0f),
            right = (expandStart + expandW).coerceAtMost(trackW)) {
            drawRoundRect(color = trackOn.scaledAlpha(alpha), size = size, cornerRadius = cornerRadius)
        }
    }

    // 拇指（白色玻璃，Rim + 投影）
    val thumbBase = 28.dp.toPx()
    val thumbW = thumbBase * thumbStretch
    val thumbH = thumbBase
    val maxOffset = trackW - thumbW - 4.dp.toPx()
    val thumbX = 2.dp.toPx() + thumbPos * maxOffset
    val thumbY = (trackH - thumbH) / 2f

    // 投影
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.12f * alpha),
        topLeft = Offset(thumbX + 1.dp.toPx(), thumbY + 2.dp.toPx()),
        size = Size(thumbW, thumbH),
        cornerRadius = CornerRadius(thumbH / 2f),
    )

    // 拇指白色玻璃
    drawRoundRect(
        color = Color.White.copy(alpha = alpha),
        topLeft = Offset(thumbX, thumbY),
        size = Size(thumbW, thumbH),
        cornerRadius = CornerRadius(thumbH / 2f),
    )

    // 拇指 Rim（顶部高光）
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.6f),
            0.3f to Color.Transparent,
            startY = thumbY,
            endY = thumbY + thumbH,
        ),
        topLeft = Offset(thumbX, thumbY),
        size = Size(thumbW, thumbH / 2f),
        cornerRadius = CornerRadius(thumbH / 2f),
    )
}
