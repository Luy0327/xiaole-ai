package ai.xiaole.app.agent.rootworker

/**
 * worker 连接状态模型（修正案计划 `:56` 修订口径）。
 *
 * - `CRASHED`（原 `INTERRUPTED`）：worker 进程非正常终止；与任务态 `INTERRUPTED`（App 对账派生）
 *   分属两个词表，禁止混用。
 * - `SELF_SUPERSEDED` 是状态而非原因码，原因字段取 `ROOT_WORKER_SELF_SUPERSEDED`。
 * - 引导失败按阶段细分码（BOOTSTRAP/HANDOFF/PROTOCOL/UNAVAILABLE）。
 */
internal enum class RootWorkerConnectionState {
    STOPPED,
    STARTING,
    READY,
    UNAVAILABLE,
    INCOMPATIBLE,
    CRASHED,
    SELF_SUPERSEDED,
}

internal data class RootWorkerStatus(
    val state: RootWorkerConnectionState = RootWorkerConnectionState.STOPPED,
    val protocolVersion: Int? = null,
    val reasonCode: String = RootWorkerReasonCodes.WORKER_STOPPED,
    val lastTransitionAt: Long = 0L,
)

internal fun expectedRootWorkerProtocolVersion(): Int = RootWorkerContract.CURRENT_PROTOCOL_VERSION

internal fun rootWorkerStatusSnapshot(
    rootGranted: Boolean,
    protocolVersion: Int?,
    nowElapsedRealtimeMs: Long = 0L,
): RootWorkerStatus? {
    if (!rootGranted) return null
    protocolVersion ?: return RootWorkerStatus(
            state = RootWorkerConnectionState.UNAVAILABLE,
            reasonCode = RootWorkerReasonCodes.WORKER_UNAVAILABLE,
        )
    return workerStatusAfterHandshake(
        expectedProtocolVersion = expectedRootWorkerProtocolVersion(),
        workerProtocolVersion = protocolVersion,
        nowElapsedRealtimeMs = nowElapsedRealtimeMs,
    )
}

internal fun rootWorkerStatusFromHealth(rootGranted: Boolean, health: android.os.Bundle?): RootWorkerStatus? =
    rootWorkerStatusSnapshot(
        rootGranted = rootGranted,
        protocolVersion = health?.takeIf { it.containsKey("protocol_version") }?.getInt("protocol_version"),
        nowElapsedRealtimeMs = android.os.SystemClock.elapsedRealtime(),
    )

internal fun workerStatusAfterHandshake(
    expectedProtocolVersion: Int,
    workerProtocolVersion: Int?,
    nowElapsedRealtimeMs: Long = 0L,
): RootWorkerStatus = when {
    workerProtocolVersion == null -> RootWorkerStatus(
        state = RootWorkerConnectionState.UNAVAILABLE,
        reasonCode = RootWorkerReasonCodes.WORKER_UNAVAILABLE,
        lastTransitionAt = nowElapsedRealtimeMs,
    )
    workerProtocolVersion != expectedProtocolVersion -> RootWorkerStatus(
        state = RootWorkerConnectionState.INCOMPATIBLE,
        protocolVersion = workerProtocolVersion,
        reasonCode = RootWorkerReasonCodes.WORKER_PROTOCOL_MISMATCH,
        lastTransitionAt = nowElapsedRealtimeMs,
    )
    else -> RootWorkerStatus(
        state = RootWorkerConnectionState.READY,
        protocolVersion = workerProtocolVersion,
        reasonCode = RootWorkerReasonCodes.WORKER_READY,
        lastTransitionAt = nowElapsedRealtimeMs,
    )
}

/** `SELF_SUPERSEDED`：握手发现已载代码路径/版本不符，旧实例退出、客户端有界重试新 daemon。 */
internal fun workerStatusSuperseded(
    protocolVersion: Int?,
    nowElapsedRealtimeMs: Long = 0L,
): RootWorkerStatus = RootWorkerStatus(
    state = RootWorkerConnectionState.SELF_SUPERSEDED,
    protocolVersion = protocolVersion,
    reasonCode = RootWorkerReasonCodes.WORKER_SELF_SUPERSEDED,
    lastTransitionAt = nowElapsedRealtimeMs,
)

internal fun workerStatusCrashed(
    protocolVersion: Int? = null,
    nowElapsedRealtimeMs: Long = 0L,
): RootWorkerStatus = RootWorkerStatus(
    state = RootWorkerConnectionState.CRASHED,
    protocolVersion = protocolVersion,
    reasonCode = RootWorkerReasonCodes.WORKER_UNAVAILABLE,
    lastTransitionAt = nowElapsedRealtimeMs,
)
