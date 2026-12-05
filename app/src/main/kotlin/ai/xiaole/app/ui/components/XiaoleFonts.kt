package ai.xiaole.app.ui.components

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ai.xiaole.app.R

/**
 * 随包的等宽字体。部分系统会把 [FontFamily.Monospace] 替换成比例字体，终端列宽与对齐随之失效；
 * 终端界面统一使用这份字体，CJK 等缺失字形由系统字体回退，网格对齐由按单元格绘制保证。
 * 采用无连字版本，避免 `->`、`!=` 在命令与代码里被合成单个字形。
 */
internal val XiaoleMonospace = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/**
 * design_draft §9.2：5 级字体 + 等宽。字号 sp、行高以倍数换算；
 * 系统缩放支持 100%–200%，等比放大（版式约束见 §9.2）。
 */
internal object Ui2TypeScale {
    val T1: TextStyle = textStyle(28f, 1.4f, FontWeight.Medium) // 展示：主页状态语、空态标题
    val T2: TextStyle = textStyle(20f, 1.5f, FontWeight.Medium) // 标题：页面标题、卡片标题
    val T3: TextStyle = textStyle(16f, 1.6f, FontWeight.Normal) // 正文
    val T4: TextStyle = textStyle(14f, 1.5f, FontWeight.Normal) // 辅助：摘要、说明、时间
    val T5: TextStyle = textStyle(12f, 1.4f, FontWeight.Medium) // 标记：标签、徽标、状态文字
    val Mono: TextStyle = textStyle(14f, 1.4f, FontWeight.Normal, XiaoleMonospace) // 代码、日志、终端

    private fun textStyle(sp: Float, lineHeightMultiplier: Float, weight: FontWeight, family: FontFamily? = null): TextStyle =
        TextStyle(
            fontSize = sp.sp,
            lineHeight = (sp * lineHeightMultiplier).sp,
            fontWeight = weight,
            fontFamily = family,
        )
}
