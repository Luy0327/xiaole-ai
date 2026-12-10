package ai.xiaole.app.ui.components.decision

import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 共用裁决函数：检查点写入失败时返回 WRITE_FAILED，且不推进调度状态。
 * 空 runId 在落盘前即被拒绝，不依赖 SQLite native，宿主沙箱可跑。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class ScheduledDecisionResolverTest {

    private fun decision(runId: String) = DecisionUiState(
        decisionId = "dec-1",
        taskId = "sched:task-1",
        runId = runId,
        nodeId = "node-1",
        actionDescription = "向联系人 A 发送消息",
        onReject = DecisionOnRejectUi.SKIP_ACTION,
    )

    @Test
    fun writeFailure_rejectWithReason_returnsWriteFailed() = runBlocking {
        val result = resolveScheduledDecision(
            context = RuntimeEnvironment.getApplication(),
            decision = decision(runId = ""),
            outcome = DecisionOutcome.REJECT,
            conversationId = null,
            reason = "不要发",
        )
        assertEquals(ScheduledDecisionResult.WRITE_FAILED, result)
    }

    @Test
    fun writeFailure_allowWithoutReason_returnsWriteFailed() = runBlocking {
        val result = resolveScheduledDecision(
            context = RuntimeEnvironment.getApplication(),
            decision = decision(runId = " "),
            outcome = DecisionOutcome.ALLOW,
            conversationId = "conv-1",
        )
        assertEquals(ScheduledDecisionResult.WRITE_FAILED, result)
    }
}
