package io.github.luy.xiaoleai.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * 保留最近一次非空值：结果文案、错误原因收起时仍显示原文，直到收起动画结束，
 * 不会在动画中途变成空白。值本身不进快照，避免组合期回写。
 */
@Composable
internal fun <T : Any> rememberRetained(value: T?): T? {
    val last = remember { RetainedValue<T>() }
    if (value != null) last.value = value
    return value ?: last.value
}

private class RetainedValue<T : Any> {
    var value: T? = null
}
