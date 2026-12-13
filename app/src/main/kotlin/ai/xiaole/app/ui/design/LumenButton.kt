package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import ai.xiaole.app.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

/**
 * 琉光 v2 §9.1 按钮组件。
 *
 * 7 种变体：Primary / Glass / Tinted / Plain / Icon / Destructive / Loading
 */

/** 按钮变体类型。 */
internal enum class ButtonVariant {
    /** 身份色实底 + 糖果玻璃，主要操作。 */
    Primary,
    /** G1 玻璃，最常用次要按钮。 */
    Glass,
    /** id.soft 底 + 身份色文字。 */
    Tinted,
    /** 纯文字身份色。 */
    Plain,
    /** 44dp G1 圆形，图标按钮。 */
    Icon,
    /** Error 色，高风险操作（长按填充确认）。 */
    Destructive,
    /** 加载中，收缩为圆 + S 号 Orb。 */
    Loading,
}

/**
 * Lumen 按钮（Primary 变体）。
 *
 * §9.1：身份色实底胶囊，高 52dp，顶部内侧 1dp 白 30% + 底部 1dp 黑 10%（糖果玻璃），
 * 按压缩放 0.96 + 亮度 -8% + 触摸光，spring.bouncy 回弹。
 *
 * Destructive 变体：长按 700ms 液体从左填满后触发 + REJECT 触感。
 * Loading 变体：中央 S 号 Thinking 光球，禁止重复触发。
 */
@Composable
internal fun LumenButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    enabled: Boolean = true,
    isLoading: Boolean = false,
) {
    val colors = Lumen.colors
    val identity = Lumen.identity
    val haptics = rememberLumenHaptics()
    val currentClick by rememberUpdatedState(onClick)
    val interactive = enabled && !isLoading && variant != ButtonVariant.Loading
    val shape = if (variant == ButtonVariant.Icon) CircleShape else RoundedCornerShape(999.dp)
    val holdHint = stringResource(R.string.ui_hold_to_confirm)

    // Destructive 长按填充进度（0f = 无，1f = 填满）
    val destructiveFill = remember { Animatable(0f) }

    // 根据变体确定颜色
    val (backgroundColor, textColor) = when (variant) {
        ButtonVariant.Primary -> identity.solid to identity.onSolid
        ButtonVariant.Glass -> colors.fill1 to colors.label1
        ButtonVariant.Tinted -> identity.soft to colors.readableAccent(identity.solid)
        ButtonVariant.Plain -> Color.Transparent to colors.readableAccent(identity.solid)
        ButtonVariant.Destructive -> colors.status.error to IdentityColors.onColor(colors.status.error)
        ButtonVariant.Loading -> identity.solid to identity.onSolid
        else -> identity.solid to identity.onSolid
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .clip(shape)
            .drawWithContent {
                // 绘制背景
                if (variant != ButtonVariant.Plain) {
                    drawRect(backgroundColor.scaledAlpha(if (enabled) 1f else 0.38f))
                }

                // 糖果玻璃效果（仅 Primary）
                if (variant == ButtonVariant.Primary && enabled) {
                    drawCandyGlass()
                }

                // Destructive 液体填充效果
                if (variant == ButtonVariant.Destructive && destructiveFill.value > 0f) {
                    drawDestructiveFill(destructiveFill.value, backgroundColor)
                }

                drawContent()
            }
            .then(
                if (variant == ButtonVariant.Destructive) {
                    Modifier.semantics(mergeDescendants = true) {
                        role = Role.Button
                        if (!interactive) disabled()
                        onClick(label = text) {
                            if (interactive) currentClick()
                            interactive
                        }
                    }.pointerInput(interactive) {
                        if (!interactive) return@pointerInput
                        detectTapGestures(
                            onPress = {
                                coroutineScope {
                                    val progress = launch {
                                        destructiveFill.snapTo(0f)
                                        destructiveFill.animateTo(1f, tween(700, easing = LinearEasing))
                                    }
                                    val confirmation = launch {
                                        // Confirmation is elapsed time; system animation scale
                                        // changes only the progress drawing, never the hold gate.
                                        delay(700L)
                                        haptics.reject()
                                        currentClick()
                                    }
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        withContext(NonCancellable) {
                                            confirmation.cancelAndJoin()
                                            progress.cancelAndJoin()
                                            destructiveFill.snapTo(0f)
                                        }
                                    }
                                }
                            },
                        )
                    }
                } else {
                    Modifier.pressable(
                        onClick = onClick,
                        enabled = interactive,
                        shape = shape,
                    )
                }
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading || variant == ButtonVariant.Loading) {
            // Loading 状态：S 号 Orb Thinking 状态
            val orbState = remember { OrbState(OrbStatus.Thinking) }
            Orb(
                state = orbState,
                identity = identity,
                size = OrbSize.S,
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = text, style = LumenType.Body1.copy(fontWeight = FontWeight.Medium),
                    color = if (enabled) textColor else colors.label2)
                if (variant == ButtonVariant.Destructive) {
                    Text(text = holdHint, style = LumenType.Caption,
                        color = if (enabled) textColor else colors.label2)
                }
            }
        }
    }
}

/**
 * 糖果玻璃效果（§9.1 Primary）：顶部内侧 1dp 白 30% + 底部 1dp 黑 10%。
 */
private fun DrawScope.drawCandyGlass() {
    // 顶部高光（白 30%）
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.3f),
            0.02f to Color.White.copy(alpha = 0.3f),
            0.04f to Color.Transparent,
        ),
        topLeft = Offset.Zero,
        size = Size(size.width, size.height * 0.5f),
    )

    // 底部阴影（黑 10%）
    drawRect(
        brush = Brush.verticalGradient(
            0.96f to Color.Transparent,
            0.98f to Color.Black.copy(alpha = 0.1f),
            1f to Color.Black.copy(alpha = 0.1f),
        ),
        topLeft = Offset(0f, size.height * 0.5f),
        size = Size(size.width, size.height * 0.5f),
    )
}

/**
 * Destructive 液体填充效果（§9.1）。
 *
 * 长按 700ms，液体从左向右填满，填满后触发 onClick + REJECT 触感。
 */
private fun DrawScope.drawDestructiveFill(
    fillProgress: Float,
    bgColor: Color,
) {
    val fillW = size.width * fillProgress
    if (fillW > 0f) {
        // 液体填充（稍深的 Error 色）
        drawRect(
            brush = Brush.horizontalGradient(
                0f to bgColor.copy(alpha = 0.8f),
                0.7f to bgColor,
                1f to bgColor,
                startX = 0f,
                endX = fillW,
            ),
            topLeft = Offset.Zero,
            size = Size(fillW, size.height),
        )

        // 右侧边缘高光（液体推进效果）
        drawRect(
            brush = Brush.horizontalGradient(
                0.8f to Color.Transparent,
                0.95f to Color.White.copy(alpha = 0.3f),
                1f to Color.Transparent,
                startX = fillW - 20.dp.toPx(),
                endX = fillW,
            ),
            topLeft = Offset((fillW - 20.dp.toPx()).coerceAtLeast(0f), 0f),
            size = Size(20.dp.toPx().coerceAtMost(fillW), size.height),
        )
    }
}

/**
 * Lumen Glass 按钮（次要操作）。
 *
 * §9.1：G1 玻璃胶囊，label.1 文字，缩放 0.96 + 折射加强。
 */
@Composable
internal fun LumenGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    LumenButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        variant = ButtonVariant.Glass,
        enabled = enabled,
    )
}

/**
 * Lumen Icon 按钮（玻璃圆钮）。
 *
 * §9.1：44dp G1 圆形，图标 22dp，缩放 0.88。
 */
@Composable
internal fun LumenIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val fill1 = Lumen.colors.fill1
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .clip(CircleShape)
            .drawWithContent {
                drawRect(fill1)
                drawContent()
            }
            .pressable(
                onClick = onClick,
                enabled = enabled,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
