package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** §2.4 按压凹陷 + §7.4 触摸光的数值。 */
internal object PressRecipe {
    const val PRESSED_SCALE = 0.96f
    const val GLOW_ALPHA = 0.18f
    const val GLOW_FADE_MS = 300
    val GlowRadius = 80.dp
}

/**
 * 统一按压反馈（§15.1 `Modifier.pressable()`）：按下缩放 0.96 + VIRTUAL_KEY 触感，
 * 手指处 80dp 白 18% 径向柔光跟随手指，松手 spring.bouncy 回弹（自然过冲约 1.01），柔光 300ms 淡出。
 * 自带点击语义，调用方不要再叠加 clickable。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.pressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(LumenRadius.M),
    haptics: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
): Modifier {
    val level = Lumen.motion
    val feedback = rememberLumenHaptics()
    val scale = remember { Animatable(1f) }
    val glow = remember { Animatable(0f) }
    var glowCenter by remember { mutableStateOf(Offset.Unspecified) }
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    return this
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .pointerInput(enabled, level, haptics) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                glowCenter = down.position
                if (haptics) feedback.press()
                scope.launch { glow.snapTo(1f) }
                scope.launch { scale.animateTo(PressRecipe.PRESSED_SCALE, LumenMotion.enter(LumenSpring.Snappy, level)) }
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    glowCenter = change.position
                }
                scope.launch { scale.animateTo(1f, LumenMotion.enter(LumenSpring.Bouncy, level)) }
                scope.launch { glow.animateTo(0f, tween(PressRecipe.GLOW_FADE_MS)) }
            }
        }
        .drawWithContent {
            drawContent()
            val alpha = glow.value
            val center = glowCenter
            if (alpha > 0f && center.isSpecified) {
                val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithContent)) }
                val radius = PressRecipe.GlowRadius.toPx()
                clipPath(path) {
                    drawCircle(
                        Brush.radialGradient(
                            0f to Color.White.copy(alpha = PressRecipe.GLOW_ALPHA * alpha),
                            1f to Color.Transparent,
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                        center = center,
                    )
                }
            }
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onLongClick = onLongClick?.let { action ->
                {
                    if (haptics) feedback.longPress()
                    action()
                }
            },
            onClick = onClick,
        )
}
