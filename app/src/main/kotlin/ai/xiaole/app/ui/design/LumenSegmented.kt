package ai.xiaole.app.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.ui.app.LocalUi2ColorTokens
import top.yukonga.miuix.kmp.basic.Text

/**
 * 琉光 v2 §9.3 液态分段控件。
 *
 * 指示块用 spring.jelly 流向新位置；前沿先到、后沿后到，形成液态拉伸（§7.1）。
 * 选中文字字重 400→600。可选 [badges] 在分段右侧显示计数（数字滚动）。
 */
@Composable
internal fun LumenSegmented(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    badges: List<Int?> = emptyList(),
) {
    require(items.isNotEmpty())
    val tokens = LocalUi2ColorTokens.current
    val haptics = LocalHapticFeedback.current
    val trackShape = RoundedCornerShape(50)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val required = items.mapIndexed { index, label ->
            val size = measurer.measure(label, TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), softWrap = false).size
            val badge = if ((badges.getOrNull(index) ?: 0) > 0) 40.dp else 0.dp
            with(density) { size.width.toDp() } + badge + 16.dp
        }.max()
        val available = maxWidth - 6.dp
        if (available / items.size < required || density.fontScale > 1.5f) {
            val columns = if (available / 2 >= required) 2 else 1
            Column(Modifier.fillMaxWidth().selectableGroup().background(tokens.stateSelected, RoundedCornerShape(20.dp)).padding(3.dp)) {
                items.indices.chunked(columns).forEach { indices ->
                    Row(Modifier.fillMaxWidth()) {
                        indices.forEach { index ->
                            val selected = selectedIndex == index
                            Row(Modifier.weight(1f).heightIn(min = 44.dp)
                                .then(if (selected) Modifier.background(tokens.surface1, RoundedCornerShape(18.dp)) else Modifier)
                                .selectable(selected, role = Role.Tab) {
                                    if (!selected) {
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        onSelect(index)
                                    }
                                }.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                                Text(items[index], modifier = Modifier.weight(1f, fill = false), fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) tokens.textPrimary else tokens.textSecondary)
                                badges.getOrNull(index)?.takeIf { it > 0 }?.let { LumenBadge(it, Modifier.padding(start = 6.dp)) }
                            }
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(40.dp).background(tokens.stateSelected, trackShape).padding(3.dp)) {
        val segment: Dp = maxWidth / items.size
        val target = segment * selectedIndex
        // 前沿用 snappy 抢先、后沿用 jelly 拖尾：两端距离差即为拉伸量。
        val lead by animateDpAsState(target, enterSpec(LumenSpring.Snappy), label = "segLead")
        val trail by animateDpAsState(target, enterSpec(LumenSpring.Jelly), label = "segTrail")
        val left = minOf(lead, trail)
        val width = segment + (lead - trail).let { if (it < 0.dp) -it else it }
        Box(
            modifier = Modifier
                .offset(x = left)
                .width(width)
                .fillMaxHeight()
                .shadow(4.dp, trackShape, clip = false)
                .background(tokens.surface1, trackShape),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight().selectableGroup()) {
            items.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val color by animateColorAsState(
                    if (selected) tokens.textPrimary else tokens.textSecondary,
                    fadeSpec(LumenDuration.Fast),
                    label = "segColor",
                )
                Box(
                    modifier = Modifier
                        .width(segment)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (!selected) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSelect(index)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = label,
                            color = color,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        badges.getOrNull(index)?.takeIf { it > 0 }?.let { count ->
                            LumenBadge(count, Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
        }
    }
}
