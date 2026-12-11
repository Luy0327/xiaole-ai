package ai.xiaole.app.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 琉光 v2 建议卡片。
 *
 * 用于首页空态的建议卡网格。
 * G1 玻璃卡片，图标 + 标题，支持按压交互。
 */
@Composable
fun LumenSuggestionCard(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Lumen.colors
    val identity = Lumen.identity

    // G1 玻璃填充色（使用 fill1 作为底色）
    val cardFill = colors.fill1

    Box(
        modifier = modifier
            .drawWithContent {
                // G1 玻璃卡片背景
                drawRoundRect(
                    color = cardFill,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(LumenRadius.M.toPx()),
                )
                drawContent()
            }
            .pressable(
                onClick = onClick,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(LumenRadius.M),
            )
            .padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X12),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            // 图标圆形底
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .drawWithContent {
                        // 身份色半透明底
                        drawCircle(
                            color = identity.soft,
                        )
                        drawContent()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = identity.solid,
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // 标题文字
            Text(
                text = title,
                style = LumenType.Callout.copy(
                    fontWeight = FontWeight.Medium,
                ),
                color = colors.label1.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
