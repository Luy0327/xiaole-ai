package io.github.luy.xiaoleai.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import io.github.luy.xiaoleai.R
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * XiaoLe_Ai 服务商标识：小乐的单色徽章，按主题主色着色，明暗与主题色下都不用另备资源。
 * 图形由 tools/render_maple_ai_brand.py 从 assets/brand/icons/maple-ai-mark.jpg 生成。
 */
@Composable
internal fun MapleAiMark(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(R.drawable.maple_ai_mark),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.primary),
        modifier = modifier.size(size),
    )
}
