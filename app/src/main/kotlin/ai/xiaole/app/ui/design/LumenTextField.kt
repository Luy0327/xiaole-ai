package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.contentDescription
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
    val level = Lumen.motion

    var isFocused by remember { mutableStateOf(false) }

    // 聚焦时 Rim 展开（0f = 无，1f = 全展开）
    val rimExpand = remember { Animatable(0f) }

    // 错误时抖动偏移
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(isFocused, isError) {
        rimExpand.animateTo(
            if (isFocused || isError) 1f else 0f,
            LumenMotion.enter(LumenSpring.Snappy, level),
        )
    }

    // 错误时触发抖动
    LaunchedEffect(isError) {
        if (isError) {
            haptics.reject()
            if (level != MotionLevel.Off) repeat(2) {
                shakeOffset.animateTo(4f, tween(60))
                shakeOffset.animateTo(-4f, tween(60))
            }
            shakeOffset.animateTo(0f, tween(60))
        }
    }

    val rimColor = if (isError) colors.statusContent.error else colors.readableAccent(identity.solid)
    val showCounter = maxLength < Int.MAX_VALUE && value.length >= maxLength * 0.8f
    val overLimit = value.length > maxLength

    val floated = isFocused || value.isNotEmpty()
    val shape = RoundedCornerShape(LumenRadius.M)
    Column(
        modifier = modifier
            .graphicsLayer { translationX = shakeOffset.value.dp.toPx() }
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumenSpace.X4),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .clip(shape)
                .background((if (isFocused) colors.fill2 else colors.fill1).scaledAlpha(if (enabled) 1f else 0.38f))
                .border(1.dp, if (isError) colors.statusContent.error else colors.controlOutline, shape)
                .drawWithContent {
                    if (rimExpand.value > 0f) drawTextFieldRim(rimExpand.value, rimColor, 1.5.dp.toPx())
                    drawContent()
                }
                .padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LumenSpace.X8),
        ) {
            leadingIcon?.invoke()
            Column(Modifier.weight(1f)) {
                if (floated && placeholder.isNotEmpty()) {
                    BasicText(placeholder, style = LumenType.Caption.copy(color = colors.label2))
                }
                BasicTextField(
                    value = value,
                    onValueChange = { new -> if (new.length <= maxLength) onValueChange(new) },
                    enabled = enabled,
                    textStyle = LumenType.Body1.copy(color = if (enabled) colors.label1 else colors.label3),
                    cursorBrush = SolidColor(rimColor),
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    visualTransformation = visualTransformation,
                    singleLine = singleLine,
                    modifier = Modifier.fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .semantics {
                            if (placeholder.isNotEmpty()) contentDescription = placeholder
                            if (isError) error(errorMessage ?: placeholder)
                        },
                    decorationBox = { inner ->
                        Box {
                            if (!floated && value.isEmpty()) BasicText(placeholder,
                                style = LumenType.Body1.copy(color = colors.label2))
                            inner()
                        }
                    },
                )
            }
            trailingIcon?.invoke()
        }
        if ((isError && !errorMessage.isNullOrBlank()) || showCounter) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LumenSpace.X8)) {
                Box(Modifier.weight(1f)) {
                    if (isError && !errorMessage.isNullOrBlank()) BasicText(errorMessage,
                        style = LumenType.Footnote.copy(color = colors.statusContent.error))
                }
                if (showCounter) BasicText("${value.length}/$maxLength", style = LumenType.Caption.copy(
                    color = if (overLimit) colors.statusContent.error else colors.label3))
            }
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
