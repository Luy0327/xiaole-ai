package ai.xiaole.app.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 琉光 v2 通用空态卡片：替代 ListEmptyState。
 *
 * 用于所有列表/页面的空态展示（加载失败、无数据、搜索无结果等）。
 * API 兼容旧 ListEmptyState，使用 Lumen 设计 token。
 *
 * 不包含 Aurora/Orb（那是首页专属的 LumenEmptyState）。
 */
@Composable
fun LumenEmptyCard(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = Lumen.colors

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LumenSpace.X12),
            modifier = Modifier.padding(horizontal = LumenSpace.X32),
        ) {
            icon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = colors.label3,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(modifier = Modifier.height(LumenSpace.X4))
            }

            Text(
                text = title,
                style = LumenType.Body1,
                color = colors.label1,
                textAlign = TextAlign.Center,
            )

            summary?.let {
                Text(
                    text = it,
                    style = LumenType.Callout,
                    color = colors.label2,
                    textAlign = TextAlign.Center,
                )
            }

            action?.let {
                Spacer(modifier = Modifier.height(LumenSpace.X8))
                it()
            }
        }
    }
}
