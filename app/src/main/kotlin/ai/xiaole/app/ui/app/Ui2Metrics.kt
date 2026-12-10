package ai.xiaole.app.ui.app

import ai.xiaole.app.data.model.AppearanceDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** design_draft §9.3：三级圆角（尺寸 dp）。 */
internal object Ui2Radius {
    val Small = 8.dp // 小控件/标签
    val Medium = 16.dp // 卡片/弹窗/输入框
    val Large = 24.dp // 大容器/全屏面板
}

/** §9.3：间距严格 8 基准网格，只允许 8/16/24/32/48dp（R20/N3）。 */
internal object Ui2Spacing {
    val Xs = 8.dp
    val Sm = 16.dp
    val Md = 24.dp
    val Lg = 32.dp
    val Xl = 48.dp
}

/** §9.3 密度分档（R8）：长浏览页默认舒适，P52 提供切换。 */
/** 密度令牌：一槽一值。 */
internal data class Ui2DensityTokens(
    val cardPadding: Dp,
    val cardGap: Dp,
    val pageMargin: Dp,
    val groupGap: Dp,
    val listRowMinHeight: Dp,
    val maxPageContentWidth: Dp,
)

internal object Ui2DensityTable {
    val Compact = Ui2DensityTokens(
        cardPadding = 16.dp,
        cardGap = 8.dp,
        pageMargin = 16.dp,
        groupGap = 24.dp,
        listRowMinHeight = 48.dp,
        maxPageContentWidth = 720.dp,
    )
    val Comfortable = Ui2DensityTokens(
        cardPadding = 16.dp,
        cardGap = 16.dp,
        pageMargin = 24.dp,
        groupGap = 32.dp,
        listRowMinHeight = 56.dp,
        maxPageContentWidth = 800.dp,
    )

    fun of(density: AppearanceDensity): Ui2DensityTokens = when (density) {
        AppearanceDensity.COMPACT -> Compact
        AppearanceDensity.COMFORTABLE -> Comfortable
    }
}
