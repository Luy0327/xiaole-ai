package ai.xiaole.app.ui.design

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults

/**
 * 琉光 v2 §9 通用卡片：统一 Card 背景色与圆角。
 *
 * 解决 Miuix Card 默认色与 Lumen 画布色不匹配的问题：
 * - 浅色：纯白（比画布 #F3F3F7 更亮）
 * - 深色：surfaceSolid（#121218，比画布 #07070B 更亮）
 *
 * 圆角默认 LumenRadius.S（12dp），传入 onClick 时为可点击状态。
 */
@Composable
internal fun LumenCard(
    modifier: Modifier = Modifier,
    radius: Dp = LumenRadius.S,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Lumen.colors
    val cardColor = if (colors.isDark) colors.surfaceSolid else Color.White
    Card(
        modifier = modifier,
        cornerRadius = radius,
        colors = CardDefaults.defaultColors(color = cardColor),
        onClick = onClick,
        content = content,
    )
}
