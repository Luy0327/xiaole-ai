package ai.xiaole.app.ui.state

import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus

/** P30 结果未知的三个人工出口；不代表系统已自动核验外部现状。 */
internal enum class UnknownResultAction {
    CONFIRM_NOT_EXECUTED,
    CONFIRM_EXECUTED,
    STILL_UNKNOWN,
}

internal object UnknownResultResolution {
    /** 外部副作用未核对前禁止重跑，防止重复发送/支付/写入。 */
    fun blocksRerun(run: ScheduledTaskRun): Boolean =
        run.status == ScheduledTaskRunStatus.UNKNOWN_RESULT

    /** 幂等：只有 UNKNOWN_RESULT 接受人工核对；其他状态不被迟到操作改写。 */
    fun resolve(run: ScheduledTaskRun, action: UnknownResultAction, nowMs: Long): ScheduledTaskRun {
        if (run.status != ScheduledTaskRunStatus.UNKNOWN_RESULT) return run
        return when (action) {
            UnknownResultAction.STILL_UNKNOWN -> run
            UnknownResultAction.CONFIRM_NOT_EXECUTED -> run.copy(
                status = ScheduledTaskRunStatus.INTERRUPTED,
                finishedAt = nowMs,
                pendingDecisionId = null,
                summary = appendProvenance(run.summary, "人工确认未执行；运行已中断，可重新运行"),
            )
            UnknownResultAction.CONFIRM_EXECUTED -> run.copy(
                status = ScheduledTaskRunStatus.DELIVERED,
                finishedAt = nowMs,
                pendingDecisionId = null,
                summary = appendProvenance(run.summary, "人工确认已执行；此外部结果由用户核对落定"),
            )
        }
    }

    private fun appendProvenance(existing: String, provenance: String): String =
        listOf(existing.trim(), provenance).filter(String::isNotEmpty).joinToString("；")
}
