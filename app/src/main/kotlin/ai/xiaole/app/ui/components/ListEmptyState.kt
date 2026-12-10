package ai.xiaole.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ai.xiaole.app.ui.app.Ui2Spacing
import ai.xiaole.app.ui.app.Ui2Radius

/**
 * 列表空态：有说明时标题用正文色作为主信息、说明退为次级；只有一句话时整体弱化，
 * 避免一条“暂无内容”在页面里显得比真实内容还醒目。
 */
@Composable
internal fun ListEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = Ui2Spacing.Md, vertical = Ui2Spacing.Xl),
        verticalArrangement = Arrangement.spacedBy(Ui2Spacing.Xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon?.let {
            Box(
                modifier = Modifier
                    .size(Ui2Spacing.Xl)
                    .squircleBackground(colors.surfaceContainerHigh, Ui2Radius.Medium),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = colors.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        Text(
            text = title,
            style = if (summary != null) Ui2TypeScale.T3 else Ui2TypeScale.T4,
            fontWeight = if (summary != null) FontWeight.Medium else null,
            color = if (summary != null) colors.onSurface else colors.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
        summary?.let {
            Text(
                text = it,
                style = Ui2TypeScale.T4,
                color = colors.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
        action?.let {
            Spacer(Modifier.height(10.dp))
            it()
        }
    }
}
