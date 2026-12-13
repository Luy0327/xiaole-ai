package ai.xiaole.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenSpace
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor

/** 长列表保持逐项组合，仅对分组首尾绘制分组卡片标准圆角，避免将大量动态行塞入单个容器。 */
@Composable
internal fun PreferenceGroupItem(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = Lumen.colors
    val radius = CardDefaults.CornerRadius
    val surface = if (isFirst || isLast) {
        Modifier.squircleSurface(
            color = colors.surfaceSolid,
            topStart = if (isFirst) radius else 0.dp,
            topEnd = if (isFirst) radius else 0.dp,
            bottomStart = if (isLast) radius else 0.dp,
            bottomEnd = if (isLast) radius else 0.dp,
        )
    } else {
        Modifier.background(colors.surfaceSolid)
    }
    CompositionLocalProvider(LocalContentColor provides colors.label1) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpace.X12)
                .padding(bottom = if (isLast) LumenSpace.X12 else 0.dp)
                .then(surface),
        ) {
            content()
        }
    }
}
