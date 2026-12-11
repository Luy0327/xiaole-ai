package ai.xiaole.app.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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
    cancelText: String = "Cancel",
    onCancel: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    cancelEnabled: Boolean = true,
    destructive: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 取消按钮
        onCancel?.let {
            LumenButton(
                text = cancelText,
                onClick = it,
                enabled = cancelEnabled,
                variant = ButtonVariant.Glass,
                modifier = Modifier.weight(1f),
            )
        }

        // 确认按钮
        LumenButton(
            text = confirmText,
            onClick = onConfirm,
            enabled = confirmEnabled,
            variant = if (destructive) ButtonVariant.Destructive else ButtonVariant.Primary,
            modifier = Modifier.weight(1f),
        )
    }
}
