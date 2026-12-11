package ai.xiaole.app.ui.design

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text

/**
 * P2 组件预览页（Showcase）。
 *
 * 展示所有 P2.1-P2.3 组件的交互效果，用于真机测试验证。
 */
@Composable
internal fun P2ComponentShowcase() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(LumenSpace.PageHorizontal),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Spacer(Modifier.height(16.dp))

        Text(
            text = "P2 组件预览",
            style = LumenType.LargeTitle,
            color = Lumen.colors.label1,
        )

        // §9.1 按钮
        ShowcaseSection("按钮 (Button)") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LumenButton(text = "Primary 按钮", onClick = {})
                LumenGlassButton(text = "Glass 按钮", onClick = {})
                LumenButton(text = "Tinted 按钮", onClick = {}, variant = ButtonVariant.Tinted)
                LumenButton(text = "Plain 按钮", onClick = {}, variant = ButtonVariant.Plain)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LumenIconButton(onClick = {}) {
                        Text("🔍", style = LumenType.Title2)
                    }
                    LumenIconButton(onClick = {}) {
                        Text("⋯", style = LumenType.Title2)
                    }
                }
                LumenButton(
                    text = "Destructive 按钮",
                    onClick = {},
                    variant = ButtonVariant.Destructive,
                )
            }
        }

        // §9.5 开关
        ShowcaseSection("开关 (Switch)") {
            var checked by remember { mutableStateOf(false) }
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LumenSwitch(checked = checked, onCheckedChange = { checked = it })
                Text("开关状态：${if (checked) "开启" else "关闭"}", style = LumenType.Body1)
            }
        }

        // §9.6 滑块
        ShowcaseSection("滑块 (Slider)") {
            var sliderValue by remember { mutableFloatStateOf(0.5f) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LumenSlider(
                    value = sliderValue,
                    onValueChange = { sliderValue = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("当前值：%.2f".format(sliderValue), style = LumenType.Caption)
            }
        }

        // §9.7 文本输入
        ShowcaseSection("文本输入 (TextField)") {
            var textValue by remember { mutableStateOf("") }
            LumenTextField(
                value = textValue,
                onValueChange = { textValue = it },
                placeholder = "请输入文本",
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // §9.4 Chip
        ShowcaseSection("Chip 标签") {
            var selectedChips by remember { mutableStateOf(setOf("设计")) }
            LumenChipRow(
                items = listOf("设计", "开发", "测试", "发布"),
                selectedItems = selectedChips,
                onItemClick = { item ->
                    selectedChips = if (item in selectedChips) {
                        selectedChips - item
                    } else {
                        selectedChips + item
                    }
                },
            )
        }

        // §9.9 Sheet & §9.10 Dialog
        ShowcaseSection("容器组件") {
            var showSheet by remember { mutableStateOf(false) }
            var showDialog by remember { mutableStateOf(false) }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LumenButton(text = "显示 Sheet", onClick = { showSheet = true })
                LumenButton(text = "显示 Dialog", onClick = { showDialog = true })
            }

            if (showSheet) {
                LumenSheet(
                    visible = showSheet,
                    onDismiss = { showSheet = false },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("底部面板内容", style = LumenType.Title2)
                        Text("这是一个 G2 玻璃面板，可以拖动切换停靠点。", style = LumenType.Body1)
                    }
                }
            }

            if (showDialog) {
                LumenDialog(
                    visible = showDialog,
                    onDismiss = { showDialog = false },
                    title = "对话框标题",
                    onConfirm = { showDialog = false },
                ) {
                    Text("这是对话框的内容区域。", style = LumenType.Body1)
                }
            }
        }

        // §9.15 进度
        ShowcaseSection("进度 (Progress)") {
            var progress by remember { mutableFloatStateOf(0.65f) }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("线性进度：${(progress * 100).toInt()}%", style = LumenType.Caption)
                LumenLinearProgress(
                    progress = progress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                )

                Text("不确定进度（流动光带）", style = LumenType.Caption)
                LumenLinearProgress(
                    progress = 0f,
                    indeterminate = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LumenCircularProgress(progress = progress, size = 48.dp)
                    LumenCircularProgress(progress = 0f, indeterminate = true, size = 48.dp)
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun ShowcaseSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = LumenType.Title2,
            color = Lumen.colors.label1,
        )
        content()
    }
}
