package ai.xiaole.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.xiaole.app.ui.app.LocalUi2Density
import ai.xiaole.app.ui.app.Ui2DensityTable
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 长列表保持逐项组合，仅对分组首尾绘制分组卡片标准圆角，避免将大量动态行塞入单个容器。 */
@Composable
internal fun PreferenceGroupItem(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val radius = CardDefaults.CornerRadius
    val metrics = Ui2DensityTable.of(LocalUi2Density.current)
    val surface = if (isFirst || isLast) {
        Modifier.squircleSurface(
            color = colors.surfaceContainer,
            topStart = if (isFirst) radius else 0.dp,
            topEnd = if (isFirst) radius else 0.dp,
            bottomStart = if (isLast) radius else 0.dp,
            bottomEnd = if (isLast) radius else 0.dp,
        )
    } else {
        Modifier.background(colors.surfaceContainer)
    }
    CompositionLocalProvider(LocalContentColor provides colors.onSurfaceContainer) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = metrics.pageMargin / 2)
                .padding(bottom = if (isLast) metrics.cardGap else 0.dp)
                .then(surface),
        ) {
            content()
        }
    }
}
