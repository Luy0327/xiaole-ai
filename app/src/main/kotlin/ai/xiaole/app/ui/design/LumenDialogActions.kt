package ai.xiaole.app.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import ai.xiaole.app.R

/**
 * 琉光 v2 对话框按钮行：替代 DialogActions。
 *
 * 用于所有对话框底部的确认/取消按钮行。
 * 使用 LumenButton 实现，自动处理 destructive 样式。
 */
@Composable
fun LumenDialogActions(
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    cancelText: String = stringResource(R.string.action_cancel),
    onCancel: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    cancelEnabled: Boolean = true,
    destructive: Boolean = false,
) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 16.dp)) {
        val measurer = rememberTextMeasurer()
        val style = LumenType.Body1.copy(fontWeight = FontWeight.Medium)
        val labelWidth = listOf(confirmText, cancelText).maxOf { measurer.measure(it, style, softWrap = false).size.width }
        val needed = with(LocalDensity.current) { labelWidth.toDp() } + 48.dp
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (maxWidth < needed * 2 + 12.dp || destructive) 1 else 2,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (onCancel != null) {
                LumenButton(
                    text = cancelText,
                    onClick = onCancel,
                    enabled = cancelEnabled,
                    variant = ButtonVariant.Glass,
                    modifier = Modifier.weight(1f),
                )
            }
            LumenButton(
                text = confirmText,
                onClick = onConfirm,
                enabled = confirmEnabled,
                variant = if (destructive) ButtonVariant.Destructive else ButtonVariant.Primary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
