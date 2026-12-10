package ai.xiaole.app.ui.design

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** §6.5 触感事件 → Android 常量。 */
internal enum class LumenHapticEvent(val constant: Int) {
    /** 按钮按下。 */
    Press(HapticFeedbackConstants.VIRTUAL_KEY),
    /** 发送消息、Agent 完成长任务。 */
    Confirm(HapticFeedbackConstants.CONFIRM),
    /** 开关、Chip、滑块吸附、滚轮刻度。 */
    Tick(HapticFeedbackConstants.CLOCK_TICK),
    /** 长按菜单弹出。 */
    LongPress(HapticFeedbackConstants.LONG_PRESS),
    /** 拖动越过阈值。 */
    ThresholdActivate(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE),
    /** 面板吸附到位。 */
    GestureEnd(HapticFeedbackConstants.GESTURE_END),
    /** 决策卡出现 / 需要你（双击感的第一下）。 */
    GestureStart(HapticFeedbackConstants.GESTURE_START),
    /** 错误 / 拒绝。 */
    Reject(HapticFeedbackConstants.REJECT),
    /** 液态融合/分离瞬间。 */
    SegmentTick(HapticFeedbackConstants.SEGMENT_TICK),
}

/** 语义化触感 API：页面只调用 `haptics.confirm()` 等，不直接写常量。 */
@Stable
internal class LumenHaptics(private val view: View) {
    fun press() = perform(LumenHapticEvent.Press)
    fun confirm() = perform(LumenHapticEvent.Confirm)
    fun tick() = perform(LumenHapticEvent.Tick)
    fun longPress() = perform(LumenHapticEvent.LongPress)
    fun thresholdActivate() = perform(LumenHapticEvent.ThresholdActivate)
    fun gestureEnd() = perform(LumenHapticEvent.GestureEnd)
    fun reject() = perform(LumenHapticEvent.Reject)
    fun segmentTick() = perform(LumenHapticEvent.SegmentTick)

    /** Agent 完成长任务。 */
    fun taskDone() = confirm()

    /** 决策卡出现 / 需要你：GESTURE_START + 50ms 后 CLOCK_TICK。 */
    fun attention() {
        perform(LumenHapticEvent.GestureStart)
        view.postDelayed({ perform(LumenHapticEvent.Tick) }, ATTENTION_GAP_MS)
    }

    fun perform(event: LumenHapticEvent) {
        view.performHapticFeedback(event.constant)
    }

    companion object {
        const val ATTENTION_GAP_MS = 50L
    }
}

@Composable
internal fun rememberLumenHaptics(): LumenHaptics {
    val view = LocalView.current
    return remember(view) { LumenHaptics(view) }
}
