package ai.xiaole.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text

/**
 * Orb 状态展示（调试/预览用）。
 *
 * 展示 8 种状态的 Orb：Idle/Listening/Thinking/Acting/Speaking/Waiting/Done/Error。
 */
@Composable
internal fun OrbShowcase(modifier: Modifier = Modifier) {
    val identity = Lumen.identity
    val colors = Lumen.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Text(
            text = "光球 Orb 状态展示",
            style = LumenType.Title1,
            color = colors.label1,
        )

        // XS 尺寸（14dp）- 列表用
        OrbSizeSection(
            title = "XS (14dp) - 列表项",
            size = OrbSize.XS,
            identity = identity,
        )

        // S 尺寸（24dp）- 顶栏用
        OrbSizeSection(
            title = "S (24dp) - 顶栏",
            size = OrbSize.S,
            identity = identity,
        )

        // M 尺寸（40dp）- 消息头用
        OrbSizeSection(
            title = "M (40dp) - 消息头",
            size = OrbSize.M,
            identity = identity,
        )

        // L 尺寸（128dp）- 首页空态
        OrbSizeSection(
            title = "L (128dp) - 首页空态",
            size = OrbSize.L,
            identity = identity,
        )

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun OrbSizeSection(
    title: String,
    size: OrbSize,
    identity: IdentityPalette,
) {
    val colors = Lumen.colors

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = LumenType.Title2,
            color = colors.label1,
        )

        // 8 种状态横向展示
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OrbStatus.entries.take(4).forEach { status ->
                OrbStatusItem(status = status, size = size, identity = identity)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OrbStatus.entries.drop(4).forEach { status ->
                OrbStatusItem(status = status, size = size, identity = identity)
            }
        }
    }
}

@Composable
private fun OrbStatusItem(
    status: OrbStatus,
    size: OrbSize,
    identity: IdentityPalette,
) {
    val colors = Lumen.colors
    var audioLevel by remember { mutableStateOf(0.5f) }
    val state = remember(status) {
        OrbState(status).apply {
            this.audioLevel = audioLevel
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .width(size.dp * 1.5f)
                .height(size.dp * 1.5f),
            contentAlignment = Alignment.Center,
        ) {
            Orb(
                state = state,
                identity = identity,
                size = size,
            )
        }

        Text(
            text = status.name,
            fontSize = 11.sp,
            fontWeight = FontWeight.Normal,
            color = colors.label2,
        )
    }
}

/**
 * Aurora 漂移展示（调试/预览用）。
 */
@Composable
internal fun AuroraShowcase(modifier: Modifier = Modifier) {
    val identity = Lumen.identity
    val colors = Lumen.colors

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        // 极光画布（全屏）
        InteractiveAuroraCanvas(
            identity = identity,
            intensity = if (colors.isDark) 0.38f else 0.22f,
            overlayAlpha = 0.1f,
        )

        // 顶部标题
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "极光画布 Aurora Canvas",
                style = LumenType.Title1,
                color = colors.label1,
            )
            Text(
                text = "4 色斑 Lissajous 曲线漂移 · 互质周期",
                style = LumenType.Callout,
                color = colors.label2,
            )
        }
    }
}
