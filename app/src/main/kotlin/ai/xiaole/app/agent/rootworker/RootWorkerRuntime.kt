package ai.xiaole.app.agent.rootworker

import ai.xiaole.app.agent.device.BoundedRootCommandExecutor
import ai.xiaole.app.agent.device.RootAccess
import android.content.Context
import android.os.IBinder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * worker 运行时持有者：装配 Bootstrap/Client/Gateway 生命周期（File Map 的 AgentApp 接线点）。
 *
 * 连接语义：首次 Root 调用时同步建立（有界等待，超时按调用超时）；daemon 复用即重连。
 * 身份选择与 fail-closed 语义见 [RootExecutionGateway]——本类只负责供给可用客户端。
 */
internal class RootWorkerRuntime(
    context: Context,
    private val signerResolver: RootWorkerSignerResolver,
    private val ledger: RootTaskSubmissionLedger,
    private val nowMs: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
    private val bootstrap = RootWorkerBootstrap(context.applicationContext, RootWorkerSignerAnchor(signerResolver))
    private val connection = CompletableFuture<IRootWorker>()
    @Volatile
    private var client: RootWorkerClient? = null

    /** 唯一特权入口（调用方只准用它，不许自建执行器）。 */
    val gateway: RootExecutionGateway = RootExecutionGateway(
        capability = {
            RootExecutionGateway.Capability(
                rootGranted = RootAccess.isGranted,
                workerState = client?.takeIf { it.isAlive() }?.let { RootWorkerConnectionState.READY }
                    ?: RootWorkerConnectionState.UNAVAILABLE,
            )
        },
        client = { ensureClient(timeoutMillis = RootWorkerTimeouts.CALL_TIMEOUT_MS) },
    )

    /** 建立/取得 worker 客户端；有界等待连接。 */
    fun ensureClient(timeoutMillis: Long): RootWorkerClient? {
        client?.takeIf { it.isAlive() }?.let { return it }
        if (!connection.isDone) {
            synchronized(connection) {
                if (!connection.isDone) {
                    bootstrap.startAndConnect { outcome ->
                        when (outcome) {
                            is RootWorkerBootstrap.ConnectionOutcome.Connected ->
                                connection.complete(IRootWorker.Stub::class.java.cast(outcome.binder)
                                    ?: IRootWorker.Proxy(outcome.binder))
                            is RootWorkerBootstrap.ConnectionOutcome.Failed ->
                                connection.completeExceptionally(
                                    IllegalStateException(outcome.reasonCode),
                                )
                        }
                    }
                }
            }
        }
        val binder = runCatching { connection.get(timeoutMillis, TimeUnit.MILLISECONDS) }.getOrNull()
            ?: return null
        val newClient = RootWorkerClient(binder, ledger)
        client = newClient
        return newClient
    }

    fun diagnosticsStatus(): RootWorkerStatus? {
        val rootGranted = RootAccess.isGranted
        if (!rootGranted) return rootWorkerStatusSnapshot(rootGranted = false, protocolVersion = null)
        val liveClient = client?.takeIf { it.isAlive() } ?: return rootWorkerStatusSnapshot(
            rootGranted = true,
            protocolVersion = null,
        )
        return rootWorkerStatusFromHealth(rootGranted = true, health = liveClient.health())
    }

    fun shutdown() {
        client?.close()
        client = null
        bootstrap.close()
        connection.cancel(true)
    }

    companion object {
        @Volatile
        private var instance: RootWorkerRuntime? = null

        fun install(runtime: RootWorkerRuntime) {
            instance = runtime
        }

        fun get(): RootWorkerRuntime? = instance
    }
}

/**
 * 调用面兼容层：继承 [BoundedRootCommandExecutor] 以保持既有调用方的类型/形状，
 * 但 **`execute` 一律转投 [RootExecutionGateway]**（唯一特权入口），自身不再启动 su。
 * 迁移完成后各调用方可改为直接持有 gateway；本类只是收口的机械垫片。
 */
internal class RootCommandGatewayAdapter : BoundedRootCommandExecutor(NoopLogger, rootAvailable = { true }) {

    override fun execute(
        command: String,
        timeoutMillis: Long,
        maxOutputBytes: Int,
        input: ByteArray?,
    ): BoundedRootCommandExecutor.Result {
        val runtime = RootWorkerRuntime.get()
            ?: return BoundedRootCommandExecutor.Result.failed(RootWorkerReasonCodes.WORKER_UNAVAILABLE)
        return runtime.gateway.executeFixedCommand(command, timeoutMillis, maxOutputBytes)
    }

    override fun close() {
        // gateway/客户端由 RootWorkerRuntime 持有生命周期，此处无资源
    }

    private object NoopLogger : ai.xiaole.app.core.AgentLogger {
        override fun debug(message: () -> String) = Unit
        override fun info(message: String) = Unit
        override fun warn(message: String) = Unit
        override fun error(message: String, throwable: Throwable?) = Unit
    }
}

/**
 * 子进程入口会话（WP4 条目 45）：worker 侧映射入口类 + CLASSPATH，返回 `java.lang.Process`
 * 形状（stdin/stdout/waitFor 不变）；调用方不再拼 `app_process` 命令串。
 */
internal fun RootWorkerRuntime.openSubprocessSession(
    sourceType: String,
    initialInput: ByteArray = ByteArray(0),
): java.lang.Process? {
    val client = ensureClient(RootWorkerTimeouts.CALL_TIMEOUT_MS) ?: return null
    val handle = client.openSession(
        RootWorkerRequest(
            magic = RootWorkerContract.MAGIC,
            protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
            appVersion = "1.0.0",
            ownerUid = android.os.Process.myUid(),
            androidUserId = android.os.Process.myUid() / 100000,
            sourceType = sourceType,
            sourceTaskId = "$sourceType-${System.nanoTime()}",
            operation = RootWorkerOperation.TERMINAL_SESSION_START,
            callTimeoutMs = RootWorkerTimeouts.callTimeoutFor(RootWorkerOperation.TERMINAL_SESSION_START),
            taskDeadlineElapsedRealtimeMs = null,
            payload = initialInput,
        ),
    ) ?: return null
    return RootWorkerSessionProcess(handle)
}

/**
 * 子进程入口调用面（WP4 条目 44/45）：payload 即 stdin JSON，入口类由 worker 侧
 * 按 sourceType 映射（phone_tool→PhoneCommandMain、virtual_display→
 * VirtualDisplayCommandMain）并装配 CLASSPATH——调用方不再拼 `app_process` 命令串。
 */
internal fun RootExecutionGateway.executeSubprocess(
    sourceType: String,
    input: ByteArray,
    timeoutMillis: Long = RootWorkerTimeouts.TASK_DEADLINE_DEFAULT_MS,
    maxOutputBytes: Int = 768 * 1024,
): BoundedRootCommandExecutor.Result {
    val request = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "1.0.0",
        ownerUid = android.os.Process.myUid(),
        androidUserId = android.os.Process.myUid() / 100000,
        sourceType = sourceType,
        sourceTaskId = "$sourceType-${System.nanoTime()}",
        operation = RootWorkerOperation.FIXED_COMMAND,
        callTimeoutMs = RootWorkerTimeouts.callTimeoutFor(RootWorkerOperation.FIXED_COMMAND),
        taskDeadlineElapsedRealtimeMs = android.os.SystemClock.elapsedRealtime() + timeoutMillis,
        payload = input,
    )
    return when (val outcome = executeRoot(request)) {
        is RootExecutionGateway.GatewayResult.RootExecuted -> {
            val result = outcome.result
            BoundedRootCommandExecutor.Result(
                exitCode = result.exitCode,
                stdout = String(result.inlineTail, Charsets.UTF_8),
                stderr = "",
                timedOut = result.state == RootWorkerTaskState.TIMED_OUT,
                truncated = result.outputTruncated,
            )
        }
        is RootExecutionGateway.GatewayResult.FailClosed ->
            BoundedRootCommandExecutor.Result.failed(outcome.reasonCode)
        is RootExecutionGateway.GatewayResult.AppUidExecuted ->
            BoundedRootCommandExecutor.Result.failed("ROOT_REQUIRED")
    }
}

/**
 * 有界执行调用面（保留既有 `BoundedRootCommandExecutor.Result` 形状，调用方无需改结果处理）。
 *
 * 单流语义（修正案 spool 单流）：stderr 与 stdout 合并在 worker 输出中；
 * 依赖 stderr 的判定（如授权标记探测）仍走 RootAccess 白名单路径，不受影响。
 */
internal fun RootExecutionGateway.executeFixedCommand(
    command: String,
    timeoutMillis: Long = RootWorkerTimeouts.TASK_DEADLINE_DEFAULT_MS,
    maxOutputBytes: Int = 256 * 1024,
): BoundedRootCommandExecutor.Result {
    val request = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "1.0.0",
        ownerUid = android.os.Process.myUid(),
        androidUserId = android.os.Process.myUid() / 100000,
        sourceType = "fixed_command",
        sourceTaskId = "cmd-${System.nanoTime()}",
        operation = RootWorkerOperation.FIXED_COMMAND,
        callTimeoutMs = RootWorkerTimeouts.callTimeoutFor(RootWorkerOperation.FIXED_COMMAND),
        taskDeadlineElapsedRealtimeMs = android.os.SystemClock.elapsedRealtime() + timeoutMillis,
        payload = command.toByteArray(Charsets.UTF_8),
    )
    return when (val outcome = executeRoot(request)) {
        is RootExecutionGateway.GatewayResult.RootExecuted -> {
            val result = outcome.result
            BoundedRootCommandExecutor.Result(
                exitCode = result.exitCode,
                stdout = String(result.inlineTail, Charsets.UTF_8),
                stderr = "",
                timedOut = result.state == RootWorkerTaskState.TIMED_OUT,
                truncated = result.outputTruncated,
            )
        }
        is RootExecutionGateway.GatewayResult.FailClosed ->
            BoundedRootCommandExecutor.Result.failed(outcome.reasonCode)
        is RootExecutionGateway.GatewayResult.AppUidExecuted ->
            BoundedRootCommandExecutor.Result.failed("ROOT_REQUIRED")
    }
}
