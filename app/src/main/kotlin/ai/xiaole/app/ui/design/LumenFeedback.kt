package ai.xiaole.app.ui.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.ui.app.LocalUi2ColorTokens
import top.yukonga.miuix.kmp.basic.Text

/**
 * 琉光 v2 §7.9 数字滚动：逐位滚动，增大向上、减小向下。
 * 只有变化的位参与动画；无障碍读出完整数字。
 */
@Composable
internal fun RollingNumber(
    value: Int,
    modifier: Modifier = Modifier,
    color: Color = LocalUi2ColorTokens.current.textPrimary,
    fontSize: TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
) {
    val text = value.toString()
    // transitionSpec 不是 @Composable 上下文：先读出动效等级再在 lambda 内使用。
    val level = LocalMotionLevel.current
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEachIndexed { index, char ->
            // 以右对齐位序为 key，保证位数变化时个位仍与个位对应。
            val place = text.length - index
            AnimatedContent(
                targetState = char to value,
                transitionSpec = {
                    val up = targetState.second > initialState.second
                    (slideInVertically(LumenMotion.enter(LumenSpring.Snappy, level)) { if (up) it else -it } +
                        fadeIn(LumenMotion.duration(LumenDuration.Fast, level))) togetherWith
                        (slideOutVertically(LumenMotion.exit(LumenSpring.Snappy, level)) { if (up) -it else it } +
                            fadeOut(LumenMotion.duration(LumenDuration.Fast, level)))
                },
                contentKey = { it.first },
                label = "digit$place",
            ) { (digit, _) ->
                Text(
                    text = digit.toString(),
                    style = TextStyle(
                        color = color,
                        fontSize = fontSize,
                        fontWeight = fontWeight,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
    }
}

/** §9.14 计数徽标：高 18、最小宽 18；出现缩放 spring.bouncy，数字滚动。 */
@Composable
internal fun LumenBadge(count: Int, modifier: Modifier = Modifier, color: Color? = null) {
    val tokens = LocalUi2ColorTokens.current
    AnimatedVisibility(
        visible = count > 0,
        modifier = modifier,
        enter = scaleIn(enterSpec(LumenSpring.Bouncy)),
        exit = scaleOut(exitSpec(LumenSpring.Snappy)) + fadeOut(fadeSpec<Float>(LumenDuration.Fast)),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 18.dp)
                .widthIn(min = 18.dp)
                .background(color ?: tokens.warning, RoundedCornerShape(50))
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            RollingNumber(count.coerceAtMost(99), color = tokens.bgPage, fontSize = 11.sp)
        }
    }
}

/**
 * §9.16 骨架屏光带：`fill.2` 底 + 20° 斜向光带 1500ms 扫过。
 * 动效等级非 Full 时只保留静态底色（循环静止，§6.4-7）。
 */
internal fun Modifier.skeleton(shape: RoundedCornerShape = RoundedCornerShape(8.dp)): Modifier = composed {
    val tokens = LocalUi2ColorTokens.current
    val base = tokens.stateSelected
    val animate = LumenMotion.decorative(LocalMotionLevel.current)
    val sweep = if (animate) {
        val transition = rememberInfiniteTransition(label = "skeleton")
        val p by transition.animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "skeletonSweep",
        )
        p
    } else {
        null
    }
    this
        .clip(shape)
        .background(base)
        .drawWithContent {
            drawContent()
            if (sweep != null) {
                val band = size.width * 0.35f
                val x = size.width * sweep
                // tan(20°) ≈ 0.364：光带向右上倾斜。
                val dy = size.height * 0.364f
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, tokens.surface1.copy(alpha = 0.55f), Color.Transparent),
                        start = Offset(x - band, dy),
                        end = Offset(x, 0f),
                    ),
                )
            }
        }
}

/** 通用列表骨架：行形状贴近真实列表行（标题 + 摘要两行）。 */
@Composable
internal fun SkeletonList(rows: Int = 6, modifier: Modifier = Modifier, rowHeight: Dp = 64.dp) {
    Column(modifier.clearAndSetSemantics { contentDescription = "loading" }) {
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth().height(rowHeight).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).skeleton(RoundedCornerShape(50)))
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth(0.55f).height(14.dp).skeleton())
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.85f).height(12.dp).skeleton())
                }
            }
        }
    }
}
