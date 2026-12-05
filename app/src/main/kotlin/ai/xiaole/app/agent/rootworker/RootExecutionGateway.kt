package ai.xiaole.app.agent.rootworker

/**
 * `RootExecutionGateway`：Root 执行唯一入口（修正案 §3，fail-closed 不降级）。
 *
 * 身份选择：
 * - Root 已授权且 worker 可用 ⇒ UID 0（经 worker）；
 * - 未授权 ⇒ 既有 App UID 能力（仅限明确允许非 Root 的操作）；
 * - 已选 Root 的任务失败**绝不**静默改走 App UID——按稳定原因码拒绝并给修复入口。
 *
 * 依赖以函数式接口注入，JVM 可测。
 */
internal class RootExecutionGateway(
    private val capability: () -> Capability,
    private val client: () -> RootWorkerClient?,
    private val appUidExecutor: (String) -> AppUidOutcome = { AppUidOutcome.Refused },
) {
    data class Capability(
        val rootGranted: Boolean,
        val workerState: RootWorkerConnectionState,
    )

    sealed interface AppUidOutcome {
        data class Done(val exitCode: Int) : AppUidOutcome
        data object Refused : AppUidOutcome
    }

    sealed interface GatewayResult {
        data class RootExecuted(val result: RootWorkerResult) : GatewayResult
        data class FailClosed(val reasonCode: String, val repairHint: String) : GatewayResult
        data class AppUidExecuted(val exitCode: Int) : GatewayResult
    }

    /** 执行 Root 任务（执行类）。fail-closed 映射见修正案"原因码映射表"。 */
    fun executeRoot(request: RootWorkerRequest): GatewayResult {
        val cap = capability()
        if (!cap.rootGranted) {
            // 未授权：只有明确允许 App UID 的操作才走回退；Root 任务直接拒
            return when (val outcome = appUidExecutor(request.sourceType)) {
                is AppUidOutcome.Done -> GatewayResult.AppUidExecuted(outcome.exitCode)
                AppUidOutcome.Refused -> failClosed(RootWorkerReasonCodes.WORKER_UNAVAILABLE)
            }
        }
        // 状态映射先于客户端存在性：连接在但协议不兼容/被替换时给精确原因码
        return when (cap.workerState) {
            RootWorkerConnectionState.INCOMPATIBLE -> failClosed(RootWorkerReasonCodes.WORKER_PROTOCOL_MISMATCH)
            RootWorkerConnectionState.SELF_SUPERSEDED -> failClosed(RootWorkerReasonCodes.WORKER_SELF_SUPERSEDED)
            RootWorkerConnectionState.UNAVAILABLE, RootWorkerConnectionState.CRASHED,
            RootWorkerConnectionState.STOPPED, RootWorkerConnectionState.STARTING,
            -> failClosed(RootWorkerReasonCodes.WORKER_UNAVAILABLE)
            RootWorkerConnectionState.READY -> {
                val worker = client() ?: return failClosed(RootWorkerReasonCodes.WORKER_UNAVAILABLE)
                when (val outcome = worker.execute(request)) {
                    is RootWorkerClient.SubmitOutcome.Accepted -> GatewayResult.RootExecuted(outcome.result)
                    is RootWorkerClient.SubmitOutcome.Rejected -> failClosed(outcome.reasonCode)
                }
            }
        }
    }

    /** 查询（控制类，永不因 worker 状态拒答——不可达时给 Reconnecting 语义）。 */
    fun query(
        sourceType: String,
        sourceTaskId: String,
        currentWorkerInstanceId: String?,
    ): RootTaskSubmissionLedger.Reconciliation {
        val worker = client()
            ?: return RootTaskSubmissionLedger.Reconciliation.Reconnecting
        return worker.query(sourceType, sourceTaskId, currentWorkerInstanceId)
    }

    private fun failClosed(reasonCode: String): GatewayResult.FailClosed =
        GatewayResult.FailClosed(reasonCode = reasonCode, repairHint = repairHintFor(reasonCode))

    /** 修复入口（按码定动作，修正案"原因码映射表"）。 */
    private fun repairHintFor(reasonCode: String): String = when (reasonCode) {
        RootWorkerReasonCodes.WORKER_UNAVAILABLE -> "启动 worker / 检查 Root 授权"
        RootWorkerReasonCodes.WORKER_BOOTSTRAP_FAILED -> "查看证据表 / 反馈设备"
        RootWorkerReasonCodes.WORKER_HANDOFF_FAILED -> "重试绑定 / 反馈 ROM"
        RootWorkerReasonCodes.WORKER_PROTOCOL_MISMATCH -> "更新 App 或 worker"
        RootWorkerReasonCodes.WORKER_SELF_SUPERSEDED -> "无需动作（自动重试）"
        RootWorkerReasonCodes.TASK_REJECTED_CAPACITY -> "等待 / 取消旧任务"
        else -> "查看原因码说明"
    }
}
