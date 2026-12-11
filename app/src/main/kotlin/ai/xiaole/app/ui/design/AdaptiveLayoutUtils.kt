package ai.xiaole.app.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import ai.xiaole.app.ui.layout.WindowSizeClass
import ai.xiaole.app.ui.layout.rememberWindowSizeClass

/**
 * 琉光 v2 §13 响应式布局工具。
 *
 * 在 Medium/Expanded 模式下自动应用更大的水平内边距，
 * 在 Expanded 模式下限制内容最大宽度为 720dp。
 */

/** 根据 WindowSizeClass 返回适配的水平页面内边距。 */
@Composable
internal fun adaptiveHorizontalPadding(): androidx.compose.ui.unit.Dp {
    val sizeClass = rememberWindowSizeClass()
    return when (sizeClass) {
        WindowSizeClass.Compact -> LumenSpace.X20
        WindowSizeClass.Medium -> LumenSpace.X32
        WindowSizeClass.Expanded -> LumenSpace.X40
    }
}

/**
 * 在宽屏（≥840dp Expanded）时限制内容最大宽度为 720dp，
 * 其他尺寸不限制。
 */
@Composable
internal fun Modifier.maxContentWidth(): Modifier {
    val sizeClass = rememberWindowSizeClass()
    return if (sizeClass == WindowSizeClass.Expanded) {
        this.widthIn(max = LumenSpace.MaxContentWidth)
    } else {
        this
    }
}

/**
 * 根据窗口宽度自动切换水平内边距（§5.2 页面水平边距 20dp，宽屏适当放大）。
 */
@Composable
internal fun Modifier.adaptivePagePadding(): Modifier {
    return this.padding(horizontal = adaptiveHorizontalPadding())
}
