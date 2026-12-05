package ai.xiaole.app.agent.rootworker

internal enum class RootWorkerConnectionState {
    STOPPED,
    STARTING,
    READY,
    UNAVAILABLE,
    INCOMPATIBLE,
    INTERRUPTED,
}

internal data class RootWorkerStatus(
    val state: RootWorkerConnectionState = RootWorkerConnectionState.STOPPED,
    val protocolVersion: Int? = null,
    val reasonCode: String = "ROOT_WORKER_STOPPED",
)

internal fun workerStatusAfterHandshake(
    expectedProtocolVersion: Int,
    workerProtocolVersion: Int?,
): RootWorkerStatus = when {
    workerProtocolVersion == null -> RootWorkerStatus(
        state = RootWorkerConnectionState.UNAVAILABLE,
        reasonCode = "ROOT_WORKER_UNAVAILABLE",
    )
    workerProtocolVersion != expectedProtocolVersion -> RootWorkerStatus(
        state = RootWorkerConnectionState.INCOMPATIBLE,
        protocolVersion = workerProtocolVersion,
        reasonCode = "ROOT_WORKER_PROTOCOL_MISMATCH",
    )
    else -> RootWorkerStatus(
        state = RootWorkerConnectionState.READY,
        protocolVersion = workerProtocolVersion,
        reasonCode = "ROOT_WORKER_READY",
    )
}
