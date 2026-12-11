package ai.xiaole.app.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text

/**
 * 琉光 v2 §12.1-A 首页空态：极光 + L 号 Orb + 问候语。
 *
 * 整合到现有的 EmptyChatState 中，作为背景层和主视觉焦点。
 */
@Composable
internal fun LumenEmptyState(
    showSuggestions: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    val identity = Lumen.identity
    val colors = Lumen.colors

    // 创建 Orb 状态（Idle）
    val orbState = remember { OrbState(OrbStatus.Idle) }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. 极光背景（Z0，最底层）
        InteractiveAuroraCanvas(
            identity = identity,
            intensity = if (colors.isDark) 0.38f else 0.22f,
            overlayAlpha = 0.1f, // §12.1-A：空态遮罩 10%
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 中上部 L 号 Orb（Idle，可拖拽）
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 120.dp),
        ) {
            Orb(
                state = orbState,
                identity = identity,
                size = OrbSize.L,
                draggable = true, // §8.4：首页空态可拖着玩
            )
        }

        // 3. 问候语和建议卡（原有内容，透传）
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 180.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 问候语（按时间）
            Text(
                text = getGreeting(),
                style = LumenType.Hero,
                color = colors.label1,
            )

            Spacer(Modifier.height(LumenSpace.X32))

            // 建议卡（由外部传入）
            if (showSuggestions) {
                content()
            }
        }
    }
}

/**
 * 获取问候语（§12.1-A：按时间段）。
 */
private fun getGreeting(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "早上好"
        in 12..13 -> "中午好"
        in 14..18 -> "下午好"
        else -> "晚上好"
    }
}
