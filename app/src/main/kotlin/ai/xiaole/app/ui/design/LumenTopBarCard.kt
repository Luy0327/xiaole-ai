package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text

/**
 * 琉光 v2 §9.2 悬浮玻璃顶栏。
 *
 * 不是通栏，而是**悬浮玻璃胶囊组**：左侧返回/侧栏圆钮，中间标题，右侧按钮胶囊组。
 * 顶栏后方 40dp 渐进模糊（TODO）。
 * 滚动时：右侧圆钮融合为胶囊；大标题收缩进入中间（TODO）。
 */
@Composable
internal fun LumenTopBar(
    title: String,
    onNavigationClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    val colors = Lumen.colors

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                // G2 玻璃背景（悬浮胶囊）
                drawRoundRect(
                    color = colors.surfaceRaised,
                    cornerRadius = CornerRadius(LumenRadius.M.toPx()),
                )
                drawContent()
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        // 左侧导航按钮
        if (navigationIcon != null || onNavigationClick != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .then(
                        if (onNavigationClick != null) {
                            Modifier.pressable(
                                onClick = onNavigationClick,
                                shape = RoundedCornerShape(999.dp),
                            )
                        } else Modifier
                    )
                    .padding(8.dp),
            ) {
                navigationIcon?.invoke() ?: Text("←", style = LumenType.Title2)
            }
        }

        // 中间标题
        Text(
            text = title,
            style = LumenType.Title2,
            color = colors.label1,
            modifier = Modifier.align(Alignment.Center),
        )

        // 右侧操作按钮
        if (actions != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(8.dp),
            ) {
                actions()
            }
        }
    }
}

/**
 * 琉光 v2 §9.8 列表卡片。
 *
 * 分组卡片 surface.solid（极光页面上用 G2），r.l；行高 56-68dp；
 * 左侧 30dp 圆角彩底白色线性图标；分隔线缩进到文字起点。
 * 点击：fill.1（t.instant）+ 折射涟漪；进入二级页前先按压 60ms。
 * 滑动操作：左滑露出的按钮为圆形玻璃从行内挤出（TODO）。
 * 拖动排序：长按 300ms 抬起（1.03、Z3 投影），其他行让位（TODO）。
 */
@Composable
internal fun LumenCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = Lumen.colors
    val identity = Lumen.identity
    val haptics = rememberLumenHaptics()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                // surface.solid 或 G2 背景
                drawRoundRect(
                    color = colors.surfaceSolid,
                    cornerRadius = CornerRadius(LumenRadius.L.toPx()),
                )
                drawContent()
            }
            .pressable(
                onClick = {
                    // 按压 60ms 后进入二级页（TODO: 延迟）
                    haptics.press()
                    onClick()
                },
                enabled = enabled,
                shape = RoundedCornerShape(LumenRadius.L),
            )
            .padding(horizontal = 16.dp, vertical = if (subtitle != null) 12.dp else 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 左侧图标
            if (leadingIcon != null) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .drawWithContent {
                            // 彩色圆角底
                            drawRoundRect(
                                color = identity.solid.copy(alpha = 0.15f),
                                cornerRadius = CornerRadius(8.dp.toPx()),
                            )
                            drawContent()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    leadingIcon()
                }
            }

            // 标题 + 副标题
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = LumenType.Body1,
                    color = if (enabled) colors.label1 else colors.label3,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = LumenType.Footnote,
                        color = colors.label2,
                    )
                }
            }

            // 右侧内容
            trailingContent?.invoke()
        }
    }
}

/**
 * 琉光 v2 §9.12 Popup 下拉菜单。
 *
 * 从锚点展开（G2），spring.bouncy；支持按住滑选（TODO）。
 * 用于模型选择、排序、筛选。
 */
@Composable
internal fun LumenPopupMenu(
    visible: Boolean,
    onDismiss: () -> Unit,
    items: List<String>,
    onItemClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Lumen.colors
    val scope = rememberCoroutineScope()
    val level = Lumen.motion

    val scale = remember { Animatable(0.6f) }
    val fadeAlpha = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            launch { scale.animateTo(1f, LumenMotion.enter(LumenSpring.Bouncy, level)) }
            launch { fadeAlpha.animateTo(1f, LumenMotion.enter(LumenSpring.Bouncy, level)) }
        } else {
            launch { scale.animateTo(0.6f, LumenMotion.exit(LumenSpring.Snappy, level)) }
            launch { fadeAlpha.animateTo(0f, LumenMotion.exit(LumenSpring.Snappy, level)) }
        }
    }

    if (visible || fadeAlpha.value > 0f) {
        Box(
            modifier = modifier
                .drawWithContent {
                    // G2 玻璃背景
                    drawRoundRect(
                        color = colors.surfaceRaised.copy(alpha = fadeAlpha.value),
                        cornerRadius = CornerRadius(LumenRadius.L.toPx()),
                    )
                    drawContent()
                }
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    alpha = fadeAlpha.value
                }
                .padding(8.dp),
        ) {
            Column {
                items.forEachIndexed { index, item ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressable(
                                onClick = {
                                    onItemClick(index)
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(LumenRadius.S),
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = item,
                            style = LumenType.Body1,
                            color = colors.label1,
                        )
                    }
                }
            }
        }
    }
}
