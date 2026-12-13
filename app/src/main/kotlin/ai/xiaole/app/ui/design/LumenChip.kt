package ai.xiaole.app.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * 琉光 v2 §9.4 Chip 选择标签。
 *
 * 高 34dp，r.full；
 * 未选中：fill.1 底，label.2 文字；
 * 选中：id.soft 底 + 高对比正文文字 + 左侧身份色勾从 0 宽展开（spring.snappy）。
 * 可删除 Chip：删除时缩小 + 模糊消失，后续平移补位。
 * 横向 Chip 组边缘渐进模糊（LumenChipRow）。
 */
internal fun lumenChipTextStyle(
    colors: LumenColors,
    identity: IdentityPalette,
    selected: Boolean,
    enabled: Boolean,
): TextStyle = LumenType.Callout.copy(
    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
    color = when {
        !enabled -> colors.disabledContent
        selected -> colors.label1
        else -> colors.label2
    },
)

@Composable
internal fun LumenChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDismiss: (() -> Unit)? = null,
) {
    val colors = Lumen.colors
    val identity = Lumen.identity

    val bgColor = if (selected) identity.soft else colors.fill1
    val textColor = if (selected) identity.solid else colors.label2
    val textStyle = lumenChipTextStyle(colors, identity, selected, enabled)
    val shape = RoundedCornerShape(999.dp)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 34.dp)
            .drawWithContent {
                drawRoundRect(
                    color = bgColor.scaledAlpha(if (enabled) 1f else 0.38f),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
                drawContent()
            }
            .pressable(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
            )
            .padding(
                start = if (selected) 10.dp else 14.dp,
                end = if (onDismiss != null) 8.dp else 14.dp,
                top = 7.dp,
                bottom = 7.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // 勾选图标（选中时从 0 宽展开）
            AnimatedVisibility(
                visible = selected,
                enter = expandHorizontally(
                    animationSpec = spring(stiffness = Spring.StiffnessHigh),
                    expandFrom = Alignment.Start,
                ) + fadeIn(spring(stiffness = Spring.StiffnessHigh)),
                exit = shrinkHorizontally(
                    animationSpec = spring(stiffness = Spring.StiffnessHigh),
                    shrinkTowards = Alignment.Start,
                ) + fadeOut(spring(stiffness = Spring.StiffnessHigh)),
            ) {
                // 简单勾选指示（用颜色圆点代替 Icon，避免依赖图标库）
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .drawWithContent {
                            drawCircle(
                                color = identity.solid.scaledAlpha(if (enabled) 1f else 0.38f),
                                radius = size.minDimension / 4f,
                            )
                        },
                )
            }

            BasicText(
                text = text,
                style = textStyle,
            )

            // 删除按钮
            if (onDismiss != null) {
                Spacer(Modifier.width(2.dp))
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .drawWithContent {
                            // X 号
                            val c = center
                            val r = size.minDimension / 4f
                            drawLine(
                                color = textColor.copy(alpha = if (enabled) 0.6f else 0.24f),
                                start = c + androidx.compose.ui.geometry.Offset(-r, -r),
                                end = c + androidx.compose.ui.geometry.Offset(r, r),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            )
                            drawLine(
                                color = textColor.copy(alpha = if (enabled) 0.6f else 0.24f),
                                start = c + androidx.compose.ui.geometry.Offset(r, -r),
                                end = c + androidx.compose.ui.geometry.Offset(-r, r),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            )
                        }
                        .pressable(
                            onClick = { onDismiss() },
                            enabled = enabled,
                            shape = RoundedCornerShape(50),
                        ),
                )
            }
        }
    }
}

/**
 * 横向 Chip 组（§9.4）。
 *
 * 自动处理边缘渐进模糊（TODO：实装 fadingEdge）。
 */
@Composable
internal fun LumenChipRow(
    items: List<String>,
    selectedItems: Set<String>,
    onItemClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onItemDismiss: ((String) -> Unit)? = null,
) {
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = LumenSpace.PageHorizontal),
    ) {
        items(items) { item ->
            LumenChip(
                text = item,
                selected = item in selectedItems,
                onClick = { onItemClick(item) },
                enabled = enabled,
                onDismiss = onItemDismiss?.let { dismiss -> { dismiss(item) } },
            )
        }
    }
}
