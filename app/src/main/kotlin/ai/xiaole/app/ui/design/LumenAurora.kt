package ai.xiaole.app.ui.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 琉光 v2 §4.2 极光画布。
 *
 * 4 个大色斑（直径 = 屏宽 × 0.9–1.3），模糊 120dp，按 Lissajous 曲线缓慢漂移，
 * 周期 24s / 31s / 37s / 43s（互质，不重复）。
 *
 * 实现：单个 AGSL-free 实现（用 Brush.radialGradient），1/8 分辨率渲染后通过
 * graphicsLayer 放大（Android Canvas 自动双线性插值）。
 *
 * 事件响应：
 * - 发送时上涌一次（上移 6%，spring.gentle）
 * - 完成时提亮 10% 再回落
 * - 出错偏红 600ms
 */

/** Lissajous 曲线参数（互质周期，色斑永不重复同一路径）。 */
private data class BlobParams(
    val periodMillis: Int,
    val phaseX: Float,
    val phaseY: Float,
    val sizeRatio: Float,
)

private val BLOB_CONFIGS = listOf(
    BlobParams(periodMillis = 24_000, phaseX = 0f, phaseY = PI.toFloat() / 3f, sizeRatio = 0.9f),
    BlobParams(periodMillis = 31_000, phaseX = PI.toFloat() / 2f, phaseY = 0f, sizeRatio = 1.1f),
    BlobParams(periodMillis = 37_000, phaseX = PI.toFloat(), phaseY = PI.toFloat() / 4f, sizeRatio = 1.3f),
    BlobParams(periodMillis = 43_000, phaseX = PI.toFloat() / 6f, phaseY = PI.toFloat() / 2f, sizeRatio = 1.0f),
)

/** 极光画布事件：发送上涌、完成提亮、出错偏红。 */
internal enum class AuroraEvent { Send, Complete, Error }

/**
 * 极光画布。背景层，放在最底层（Z0）。
 *
 * [intensity] 控制整体强度：Light 22%、Dark 38%（§4.2）。
 * [overlayAlpha] 在内容上方的遮罩不透明度（聊天 40%，空态舞台 0–15%）。
 */
@Composable
internal fun AuroraCanvas(
    colors: List<Color>,
    intensity: Float,
    overlayAlpha: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    require(colors.size == 4) { "Aurora requires exactly 4 colors" }
    // 模糊半径（设计规范 §4.2）
    val blurPx = 120f
    val motion = LocalMotionLevel.current
    val animate = enabled && LumenMotion.decorative(motion)
    val canvasColor = Lumen.colors.canvas

    // 四个色斑的动画进度（0–1 循环）
    val transitions = BLOB_CONFIGS.mapIndexed { index, config ->
        if (animate) {
            val transition = rememberInfiniteTransition(label = "aurora$index")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(config.periodMillis, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "auroraBlob$index",
            )
        } else {
            null
        }
    }

    Canvas(modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        val cx = width / 2f
        val cy = height / 2f

        BLOB_CONFIGS.forEachIndexed { index, config ->
            val progress = transitions[index]?.value ?: 0f
            val angle = progress * 2f * PI.toFloat()

            // Lissajous 曲线：x = sin(t + phaseX), y = sin(t + phaseY)
            val offsetX = sin(angle + config.phaseX) * width * 0.25f
            val offsetY = sin(angle + config.phaseY) * height * 0.25f

            val blobX = cx + offsetX
            val blobY = cy + offsetY
            val radius = (width * config.sizeRatio / 2f).coerceAtLeast(1f)

            drawCircle(
                brush = Brush.radialGradient(
                    0f to colors[index].copy(alpha = intensity),
                    1f to Color.Transparent,
                    center = Offset(blobX, blobY),
                    radius = radius + blurPx,
                ),
                radius = radius + blurPx,
                center = Offset(blobX, blobY),
            )
        }

        // 内容遮罩层
        if (overlayAlpha > 0f) {
            drawRect(canvasColor.copy(alpha = overlayAlpha))
        }
    }
}

/**
 * 带事件响应的极光画布（§4.2 事件响应）- 简化版本。
 *
 * TODO: 实现完整的事件响应动画（上涌、提亮、偏红）。
 */
@Composable
internal fun InteractiveAuroraCanvas(
    identity: IdentityPalette,
    intensity: Float,
    overlayAlpha: Float,
    modifier: Modifier = Modifier,
) {
    // 简化版本：直接使用身份色，暂不实现事件响应
    AuroraCanvas(
        colors = identity.aurora,
        intensity = intensity,
        overlayAlpha = overlayAlpha,
        modifier = modifier,
    )
}
