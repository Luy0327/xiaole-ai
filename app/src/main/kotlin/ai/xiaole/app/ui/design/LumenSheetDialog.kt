package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 琉光 v2 §9.9 底部面板（Sheet）。
 *
 * G2 玻璃，顶部 r.xl，36×5 把手。
 * 停靠点：中 55%、大 92%；大停靠时下层景深后退，中停靠时仅变暗。
 * 关闭：位移 > 30% 或速度 > 1500dp/s。
 * 拖动手柄或内容顶部继续下拉即拖动面板（嵌套滚动）。
 */

/** Sheet 停靠档位。 */
internal enum class SheetAnchor {
    /** 中等（55%）。 */
    Mid,
    /** 大（92%）。 */
    Large,
    /** 关闭。 */
    Hidden,
}

@Composable
internal fun LumenSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialAnchor: SheetAnchor = SheetAnchor.Mid,
    content: @Composable () -> Unit,
) {
    val colors = Lumen.colors
    val scope = rememberCoroutineScope()
    val level = Lumen.motion
    val haptics = rememberLumenHaptics()

    // 面板偏移（0f = 完全展开大档，1f = 完全隐藏）
    val offset = remember { Animatable(1f) }
    // scrim 不透明度
    val scrimAlpha = remember { Animatable(0f) }
    // 大档时下层景深后退
    val backgroundScale = remember { Animatable(1f) }

    var anchor by remember { mutableStateOf(initialAnchor) }
    var dragStartOffset by remember { mutableFloatStateOf(0f) }

    // 停靠点对应的偏移比例
    val anchorOffset = when (anchor) {
        SheetAnchor.Large -> 0.08f   // 92% 高度 = 8% 偏移
        SheetAnchor.Mid -> 0.45f     // 55% 高度 = 45% 偏移
        SheetAnchor.Hidden -> 1f
    }

    suspend fun animateTo(newAnchor: SheetAnchor, velocity: Float = 0f) {
        anchor = newAnchor
        val target = when (newAnchor) {
            SheetAnchor.Large -> 0.08f
            SheetAnchor.Mid -> 0.45f
            SheetAnchor.Hidden -> 1f
        }
        coroutineScope {
            launch {
                offset.animateTo(target, LumenMotion.enter(LumenSpring.Smooth, level))
            }
            launch {
                scrimAlpha.animateTo(
                    if (newAnchor == SheetAnchor.Hidden) 0f else 0.25f,
                    LumenMotion.duration(LumenDuration.Base, level),
                )
            }
            launch {
                backgroundScale.animateTo(
                    if (newAnchor == SheetAnchor.Large) 0.95f else 1f,
                    LumenMotion.duration(LumenDuration.Base, level),
                )
            }
        }
        if (newAnchor == SheetAnchor.Hidden) onDismiss()
    }

    LaunchedEffect(visible) {
        if (visible) animateTo(initialAnchor)
        else animateTo(SheetAnchor.Hidden)
    }

    if (visible || offset.value < 1f) {
        Box(Modifier.fillMaxSize()) {
            // scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawRect(Color.Black.copy(alpha = scrimAlpha.value))
                    }
                    .pressable(
                        onClick = { scope.launch { animateTo(SheetAnchor.Hidden) } },
                        shape = RoundedCornerShape(0.dp),
                        haptics = false,
                    ),
            )

            // 面板主体
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        translationY = offset.value * size.height
                    }
                    .drawWithContent {
                        // G2 玻璃背景
                        drawRoundRect(
                            color = colors.surfaceRaised,
                            cornerRadius = CornerRadius(LumenRadius.Xl.toPx(), LumenRadius.Xl.toPx()),
                        )
                        drawContent()
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragStartOffset = offset.value },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val newOffset = (offset.value + dragAmount / size.height)
                                    .coerceIn(0.08f, 1f)
                                scope.launch {
                                    offset.snapTo(newOffset)
                                    scrimAlpha.snapTo((1f - newOffset).coerceIn(0f, 0.25f))
                                    backgroundScale.snapTo(
                                        if (newOffset < 0.3f) 0.95f else 1f
                                    )
                                }
                            },
                            onDragEnd = {
                                val current = offset.value
                                val velocity = 0f // TODO: 获取实际投掷速度
                                scope.launch {
                                    when {
                                        current > 0.7f -> animateTo(SheetAnchor.Hidden)
                                        current < 0.25f -> animateTo(SheetAnchor.Large)
                                        else -> animateTo(SheetAnchor.Mid)
                                    }
                                }
                            },
                        )
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 12.dp),
                ) {
                    // 把手
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(5.dp)
                            .drawWithContent {
                                drawRoundRect(
                                    color = colors.fill2,
                                    cornerRadius = CornerRadius(size.height / 2f),
                                )
                            },
                    )
                    Spacer(Modifier.height(8.dp))

                    // 内容
                    content()
                }
            }
        }
    }
}

/**
 * 琉光 v2 §9.10 对话框。
 *
 * G3 玻璃，r.l，宽 300dp；scrim 黑 25% + 景深后退。
 * 进入：缩放 1.12 → 1.0 + 淡入（spring.snappy）；退出：缩放 0.94 + 淡出。
 */
@Composable
internal fun LumenDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    confirmText: String = "确认",
    dismissText: String = "取消",
    onConfirm: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = Lumen.colors
    val level = Lumen.motion

    val scale = remember { Animatable(1.12f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            coroutineScope {
                launch { scale.animateTo(1f, LumenMotion.enter(LumenSpring.Snappy, level)) }
                launch { alpha.animateTo(1f, LumenMotion.enter(LumenSpring.Snappy, level)) }
            }
        } else {
            coroutineScope {
                launch { scale.animateTo(0.94f, LumenMotion.exit(LumenSpring.Snappy, level)) }
                launch { alpha.animateTo(0f, LumenMotion.exit(LumenSpring.Snappy, level)) }
            }
        }
    }

    if (visible) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = modifier
                    .width(300.dp)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        this.alpha = alpha.value
                    }
                    .drawWithContent {
                        // G3 玻璃背景
                        drawRoundRect(
                            color = colors.surfaceRaised,
                            cornerRadius = CornerRadius(LumenRadius.L.toPx()),
                        )
                        drawContent()
                    }
                    .padding(24.dp),
            ) {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) {
                    // 标题
                    top.yukonga.miuix.kmp.basic.Text(
                        text = title,
                        style = LumenType.Title2,
                        color = colors.label1,
                    )

                    // 内容
                    content()

                    // 按钮行
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        LumenButton(
                            text = dismissText,
                            onClick = onDismiss,
                            variant = ButtonVariant.Glass,
                        )
                        if (onConfirm != null) {
                            LumenButton(
                                text = confirmText,
                                onClick = {
                                    onConfirm()
                                    onDismiss()
                                },
                                variant = ButtonVariant.Primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
