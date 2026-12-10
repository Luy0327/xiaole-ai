package ai.xiaole.app.ui.design

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.ui.app.LocalUi2ColorTokens
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text

/**
 * 琉光 v2 §9.13 灵动提示。替代全部 `Toast.makeText`。
 *
 * 任何位置（Composable、ViewModel、Store）都可直接调用 [LumenToast.show]；
 * 根宿主 [DynamicToastHost] 在 `AgentAppTheme` 中挂载，按顺序逐条展示。
 */
internal enum class ToastKind { Info, Success, Warning, Error }

internal data class ToastAction(val label: String, val onAction: () -> Unit)

internal data class ToastRequest(
    val message: String,
    val kind: ToastKind = ToastKind.Info,
    /** 带动作时（如撤销）显示 5s 并绘制倒计时环；否则 3s。 */
    val action: ToastAction? = null,
    /** 未点动作且提示消失时调用；撤销模式下在此提交真正的删除。 */
    val onDismissWithoutAction: (() -> Unit)? = null,
) {
    val durationMillis: Long get() = if (action != null) 5_000L else 3_000L
}

internal object LumenToast {
    private val channel = Channel<ToastRequest>(capacity = Channel.BUFFERED)
    internal val requests = channel.receiveAsFlow()

    fun show(request: ToastRequest) {
        channel.trySend(request)
    }

    fun show(message: String, kind: ToastKind = ToastKind.Info) = show(ToastRequest(message, kind))

    fun show(context: Context, @StringRes message: Int, kind: ToastKind = ToastKind.Info) =
        show(ToastRequest(context.getString(message), kind))

    /**
     * 可撤销操作：立即在界面上表现为已完成，提示期间可撤销；
     * 提示结束未撤销时调用 [commit] 执行真正写入。
     */
    fun undoable(message: String, undoLabel: String, onUndo: () -> Unit, commit: () -> Unit) =
        show(
            ToastRequest(
                message = message,
                kind = ToastKind.Info,
                action = ToastAction(undoLabel, onUndo),
                onDismissWithoutAction = commit,
            ),
        )
}

@Composable
internal fun BoxScope.DynamicToastHost() {
    var current by remember { mutableStateOf<ToastRequest?>(null) }
    var visible by remember { mutableStateOf(false) }
    val progress = remember { Animatable(1f) }
    val dismissSignal = remember { Channel<Boolean>(Channel.CONFLATED) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        // 只在前台 Activity 消费：主界面与浏览器同时存在时，提示出现在用户正在看的窗口；
        // 后台期间的提示排队，回到前台再显示。
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            LumenToast.requests.collect { request ->
                // 清掉上一条残留的关闭信号（如上滑与计时同时触发）。
                dismissSignal.tryReceive()
                current = request
                visible = true
                progress.snapTo(1f)
                var resolved = false
                try {
                    val timer = launch {
                        progress.animateTo(0f, tween(request.durationMillis.toInt(), easing = LinearEasing))
                        dismissSignal.trySend(false)
                    }
                    val actionTaken = dismissSignal.receive()
                    timer.cancel()
                    resolved = true
                    visible = false
                    if (!actionTaken) request.onDismissWithoutAction?.invoke()
                } finally {
                    // 提示中途离开前台被取消：视为撤销窗口结束，必须提交，不能丢失写入。
                    if (!resolved) {
                        visible = false
                        request.onDismissWithoutAction?.invoke()
                    }
                }
                // 等退出动效完成后再展示下一条。
                delay(220)
            }
        }
    }

    val level = LocalMotionLevel.current
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 8.dp, start = 24.dp, end = 24.dp),
        enter = slideInVertically(LumenMotion.enter(LumenSpring.Jelly, level)) { -it } +
            scaleIn(LumenMotion.enter(LumenSpring.Jelly, level), initialScale = 0.6f) +
            fadeIn(LumenMotion.duration(LumenDuration.Fast, level)),
        exit = slideOutVertically(LumenMotion.exit(LumenSpring.Smooth, level)) { -it } +
            scaleOut(LumenMotion.exit(LumenSpring.Smooth, level), targetScale = 0.6f) +
            fadeOut(LumenMotion.duration(LumenDuration.Fast, level)),
    ) {
        current?.let { request ->
            ToastCapsule(
                request = request,
                countdown = progress.value,
                onAction = {
                    request.action?.onAction?.invoke()
                    dismissSignal.trySend(true)
                },
                onSwipeAway = { dismissSignal.trySend(false) },
            )
        }
    }
}

@Composable
private fun ToastCapsule(
    request: ToastRequest,
    countdown: Float,
    onAction: () -> Unit,
    onSwipeAway: () -> Unit,
) {
    val tokens = LocalUi2ColorTokens.current
    val accent = when (request.kind) {
        ToastKind.Info -> tokens.info
        ToastKind.Success -> tokens.success
        ToastKind.Warning -> tokens.warning
        ToastKind.Error -> tokens.danger
    }
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .heightIn(min = 44.dp)
            .shadow(12.dp, shape, clip = false)
            .background(tokens.surface1.copy(alpha = 0.92f), shape)
            .border(0.5.dp, tokens.borderSubtle, shape)
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount -> if (dragAmount < -12f) onSwipeAway() }
            }
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(start = 14.dp, end = if (request.action != null) 6.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 状态三重编码：色点 + 文字 + （Error/Warning 时）加粗字重。
        Box(Modifier.size(8.dp).background(accent, RoundedCornerShape(50)))
        Text(
            text = request.message,
            color = tokens.textPrimary,
            fontSize = 14.sp,
            fontWeight = if (request.kind == ToastKind.Error || request.kind == ToastKind.Warning) {
                FontWeight.SemiBold
            } else {
                FontWeight.Normal
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = 10.dp),
        )
        request.action?.let { action ->
            Spacer(Modifier.size(2.dp))
            Row(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .background(tokens.stateSelected, shape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CountdownRing(countdown, tokens.primaryContent)
                Text(
                    text = action.label,
                    color = tokens.primaryContent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun CountdownRing(progress: Float, color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2
        drawArc(
            color = color.copy(alpha = 0.2f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke),
        )
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 360f * progress,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}
