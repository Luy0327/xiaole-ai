package ai.xiaole.app.ui.components.pane

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenType
import top.yukonga.miuix.kmp.basic.Text

/**
 * 右侧辅助栏（§13 宽屏规范，Expanded 模式 ≥840dp）。
 *
 * 展示内容：
 * - 工作过程（agent execution timeline）
 * - 来源（sources/references）
 * - 子代理（sub-agents）
 * - 任务详情（task details）
 */
@Composable
internal fun AuxiliaryPane(
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val containerColor = conversationPaneContainerColor()

    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "辅助栏",
                style = LumenType.Title1,
                color = Lumen.colors.label1,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "工作过程 · 来源 · 子代理 · 任务详情",
                style = LumenType.Footnote,
                color = Lumen.colors.label2,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
