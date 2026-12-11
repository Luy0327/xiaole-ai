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
 * **已废弃**：Ui2TypeScale（design_draft §9.2 旧字体系统）已被 [LumenType] 完全取代。
 *
 * 历史映射（已删除）：
 * - T1 (28sp) → LumenType.Hero (40sp) 或 LumenType.LargeTitle (30sp)
 * - T2 (20sp) → LumenType.Title1 (22sp)
 * - T3 (16sp) → LumenType.Body1 (16sp)
 * - T4 (14sp) → LumenType.Callout (15sp) 或 LumenType.Subhead (14sp)
 * - T5 (12sp) → LumenType.Caption (11sp)
 * - Mono (14sp) → LumenType.Mono (13sp) 或直接使用 [XiaoleMonospace]
 *
 * 新代码必须使用 `ai.xiaole.app.ui.design.LumenType`（琉光 v2 §5.1）。
 * 参考文档：`docs/design-new/UI_COMPONENT_GUIDELINES.md`
 */
