package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 琉光 v2 §9.7 文本输入。
 *
 * fill.1 底，r.m，高 52dp。
 * 聚焦：底变 G1 + 1.5dp 身份色 Rim 从光标位置向两侧点亮，占位标签上浮缩小。
 * 错误：Rim 变 Error + 抖动 ±4dp ×2 + 错误文字 Blur Reveal。
 * 接近字数上限：计数出现并数字滚动，超限变红。
 */
@Composable
internal fun LumenTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    isError: Boolean = false,
    errorMessage: String? = null,
    maxLength: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = Lumen.colors
    val identity = Lumen.identity
    val haptics = rememberLumenHaptics()
    val scope = rememberCoroutineScope()
    val level = Lumen.motion

    var isFocused by remember { mutableStateOf(false) }

    // 聚焦时 Rim 展开（0f = 无，1f = 全展开）
    val rimExpand = remember { Animatable(0f) }

    // 错误时抖动偏移
    val shakeOffset = remember { Animatable(0f) }

    // 占位标签上浮进度（0f = 在内部，1f = 上浮）
    val labelFloat = remember { Animatable(if (value.isNotEmpty()) 1f else 0f) }

    LaunchedEffect(isFocused) {
        rimExpand.animateTo(
            if (isFocused) 1f else 0f,
            spring(stiffness = Spring.StiffnessMedium),
        )
        if (isFocused && value.isEmpty()) {
            labelFloat.animateTo(1f, LumenMotion.enter(LumenSpring.Snappy, level))
        } else if (!isFocused && value.isEmpty()) {
            labelFloat.animateTo(0f, LumenMotion.exit(LumenSpring.Snappy, level))
        }
    }

    LaunchedEffect(value) {
        if (value.isNotEmpty()) {
            labelFloat.animateTo(1f, LumenMotion.enter(LumenSpring.Snappy, level))
        } else if (!isFocused) {
            labelFloat.animateTo(0f, LumenMotion.exit(LumenSpring.Snappy, level))
        }
    }

    // 错误时触发抖动
    LaunchedEffect(isError) {
        if (isError) {
            haptics.reject()
            repeat(2) {
                shakeOffset.animateTo(4f, tween(60))
                shakeOffset.animateTo(-4f, tween(60))
            }
            shakeOffset.animateTo(0f, tween(60))
        }
    }

    val rimColor = if (isError) colors.status.error else identity.solid
    val showCounter = maxLength < Int.MAX_VALUE && value.length >= maxLength * 0.8f
    val overLimit = value.length > maxLength

    Box(
        modifier = modifier
            .graphicsLayer { translationX = shakeOffset.value.dp.toPx() }
            .defaultMinSize(minHeight = 52.dp)
            .fillMaxWidth()
            .drawWithContent {
                // 背景（fill.1，聚焦变深）
                val bg = if (isFocused) colors.fill2 else colors.fill1
                drawRoundRect(
                    color = bg.copy(alpha = if (enabled) 1f else 0.38f),
                    cornerRadius = CornerRadius(LumenRadius.M.toPx()),
                )

                // Rim（聚焦从中央向两侧展开）
                if (rimExpand.value > 0f) {
                    drawTextFieldRim(
                        expand = rimExpand.value,
                        color = rimColor,
                        strokeWidth = 1.5.dp.toPx(),
                    )
                }

                drawContent()
            }
            .clip(RoundedCornerShape(LumenRadius.M))
            .onFocusChanged { isFocused = it.isFocused }
            .padding(horizontal = 16.dp, vertical = if (placeholder.isNotEmpty()) 6.dp else 14.dp),
    ) {
        // 占位标签（上浮动画）
        if (placeholder.isNotEmpty()) {
            val floatProgress = labelFloat.value
            val labelScale = 1f - floatProgress * 0.2f
            val labelOffsetY = -floatProgress * 10.dp.value
            androidx.compose.ui.layout.Layout(
                content = {
                    top.yukonga.miuix.kmp.basic.Text(
                        text = placeholder,
                        style = LumenType.Body1,
                        color = (if (isFocused) identity.solid else colors.label3)
                            .copy(alpha = if (enabled) 1f else 0.38f),
                        modifier = Modifier.graphicsLayer {
                            scaleX = labelScale
                            scaleY = labelScale
                            translationY = labelOffsetY * density
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        },
                    )
                },
            ) { measurables, constraints ->
                val placeable = measurables.first().measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.place(0, 0)
                }
            }
        }

        // 实际输入框
        BasicTextField(
            value = value,
            onValueChange = { new ->
                if (new.length <= maxLength || maxLength == Int.MAX_VALUE) {
                    onValueChange(new)
                }
            },
            enabled = enabled,
            textStyle = LumenType.Body1.copy(
                color = if (enabled) colors.label1 else colors.label3,
                fontWeight = FontWeight.Normal,
            ),
            cursorBrush = SolidColor(identity.solid),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            singleLine = singleLine,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (placeholder.isNotEmpty() && labelFloat.value > 0.5f) 14.dp else 0.dp),
        )

        // 字符计数（接近上限时显示）
        if (showCounter) {
            top.yukonga.miuix.kmp.basic.Text(
                text = "${value.length}/$maxLength",
                style = LumenType.Caption,
                color = if (overLimit) colors.status.error else colors.label3,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }

        // 前置图标
        leadingIcon?.let {
            Box(Modifier.align(Alignment.CenterStart)) { it() }
        }

        // 后置图标
        trailingIcon?.let {
            Box(Modifier.align(Alignment.CenterEnd)) { it() }
        }
    }
}

/**
 * Rim 从中央向两侧展开（聚焦动画）。
 */
private fun DrawScope.drawTextFieldRim(
    expand: Float,
    color: Color,
    strokeWidth: Float,
) {
    val halfW = size.width / 2f
    val expandW = halfW * expand
    val y = size.height - strokeWidth / 2f
    val r = CornerRadius(LumenRadius.M.toPx())

    // 底部 Rim 从中央向两侧展开
    if (expand >= 1f) {
        // 完全展开时绘制整个 Rim
        drawRoundRect(
            color = color.copy(alpha = 0.9f),
            cornerRadius = r,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeWidth),
        )
    } else {
        // 部分展开：只绘制底部中央到两侧
        drawLine(
            color = color.copy(alpha = expand * 0.9f),
            start = Offset(halfW - expandW, y),
            end = Offset(halfW + expandW, y),
            strokeWidth = strokeWidth,
        )
    }
}
