package ai.xiaole.app.agent.runtime.archive

import android.content.Context
import androidx.room.withTransaction
import ai.xiaole.app.agent.model.AgentContextSnapshot
import ai.xiaole.app.agent.model.AgentConversationCodec
import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.agent.model.AgentToolBatchRecovery
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.RuntimeInFlightEventEntity
import ai.xiaole.app.data.db.RuntimeInFlightRunEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ai.xiaole.app.agent.runtime.AgentRuntimeProcessIdentity
import ai.xiaole.app.agent.runtime.decision.DecisionResolution
import ai.xiaole.app.agent.runtime.decision.DecisionResolutionLedger
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import ai.xiaole.app.agent.runtime.decision.PendingDecisionGate
import ai.xiaole.app.agent.runtime.ipc.AgentEvent
import ai.xiaole.app.agent.runtime.ipc.AgentEventJsonCodec
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire

/** R30 恢复读取视图：待决 Decision + 续行材料（contextSnapshot/transcript）。 */
internal data class PendingDecisionCheckpoint(
    val runId: String,
    val decision: PendingDecision,
    val contextSnapshot: AgentContextSnapshot,
    val transcript: List<AgentModelClient.ConversationMessage>,
)

/**
 * 在途 run 的 UI 事件、完整脱敏 transcript 与模型上下文快照。
 * 三者用途独立；配置和密钥不落盘，敏感工具原始数据由会话 codec 过滤。
 */
internal object AgentRunCheckpointStore {
    data class Checkpoint(
        val runId: String,
        val ownerInstanceId: String,
        val handoff: AgentRuntimeWire.EntryHandoff,
        val events: List<AgentEvent>,
        val createdAt: Long,
        val updatedAt: Long,
        val contextSnapshot: AgentContextSnapshot? = null,
        val operation: String = AgentRuntimeWire.OP_CHAT,
        val transcript: List<AgentModelClient.ConversationMessage> = emptyList(),
        val rewriteTargetMessageId: String? = null,
        val eventsCorrupt: Boolean = false,
    )

    /**
     * checkpoint 承接范围（R29/R30）：Agent UI 既有路径不变；scheduled handoff 仅当承载
     * 待决 Decision 时才进入 checkpoint；其他来源不泛化。
     */
    internal fun acceptsHandoff(handoffSource: String, carriesPendingDecision: Boolean): Boolean =
        when (handoffSource) {
            AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE -> true
            AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE -> carriesPendingDecision
            else -> false
        }

    fun start(
        context: Context,
        request: AgentRuntimeWire.RunRequest,
        ownerInstanceId: String = AgentRuntimeProcessIdentity.id,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val handoff = request.handoff ?: return false
        if (!acceptsHandoff(handoff.source, carriesPendingDecision = false)) return false
        val runId = request.runId.takeIf(String::isNotBlank) ?: return false
        runBlocking(Dispatchers.IO) {
            XiaoleDatabase.get(context.applicationContext).runtimeRunDao().replaceInFlightRun(
                RuntimeInFlightRunEntity(
                    runId = runId,
                    ownerInstanceId = ownerInstanceId,
                    operation = request.operation,
                    rewriteTargetMessageId = request.rewriteTargetMessageId,
                    handoffId = handoff.id,
                    handoffSource = handoff.source,
                    handoffPayload = handoff.payload,
                    dismissEntrySurface = handoff.dismissEntrySurfaceOnForegroundOperation,
                    createdAt = now,
                    updatedAt = now,
                )
            )
        }
        return true
    }

    fun append(
        context: Context,
        runId: String,
        sortIndex: Int,
        event: AgentEvent,
        now: Long = System.currentTimeMillis(),
    ) {
        val durableEvent = event.recoveryProjection() ?: return
        runBlocking(Dispatchers.IO) {
            XiaoleDatabase.get(context.applicationContext).runtimeRunDao().appendInFlightEvent(
                event = RuntimeInFlightEventEntity(
                    runId = runId,
                    sortIndex = sortIndex,
                    eventJson = AgentEventJsonCodec.encode(durableEvent),
                ),
                updatedAt = now,
            )
        }
    }

    /** 供运行中 recorder 与外部原子写入共用同一单调事件序号。 */
    fun nextSortIndex(context: Context, runId: String): Int = runBlocking(Dispatchers.IO) {
        val stored = XiaoleDatabase.get(context.applicationContext)
            .runtimeRunDao()
            .inFlightRunRows()
            .firstOrNull { it.run.runId == runId }
            ?.events.orEmpty()
        (stored.maxOfOrNull { it.sortIndex } ?: -1) + 1
    }

    /** 该 run 是否曾在 checkpoint 中产生过 Decision（用于防止决策后续行重复推进排期）。 */
    fun hasDecision(context: Context, runId: String): Boolean = runCatching {
        runBlocking(Dispatchers.IO) {
            XiaoleDatabase.get(context.applicationContext)
                .runtimeRunDao()
                .inFlightRunRows()
                .firstOrNull { it.run.runId == runId }
                ?.events.orEmpty()
                .mapNotNull { AgentEventJsonCodec.decode(it.eventJson) }
                .any { it is AgentEvent.DecisionRequired }
        }
    }.getOrDefault(false)

    /** 读取已持久化的首次裁决；未裁决或 checkpoint 缺失返回 null。 */
    fun decisionResolution(context: Context, runId: String, decisionId: String): DecisionResolution? =
        runCatching {
            runBlocking(Dispatchers.IO) {
                val stored = XiaoleDatabase.get(context.applicationContext)
                    .runtimeRunDao()
                    .inFlightRunRows()
                    .firstOrNull { it.run.runId == runId }
                    ?.events.orEmpty()
                stored
                    .sortedBy { it.sortIndex }
                    .mapNotNull { AgentEventJsonCodec.decode(it.eventJson) }
                    .filterIsInstance<AgentEvent.DecisionResolved>()
                    .firstOrNull { it.resolution.decisionId == decisionId }
                    ?.resolution
            }
        }.getOrNull()

    /** 返回所有未确认 run；是否 active 或已完成由恢复协调器结合 Runtime 状态判断。 */
    fun list(context: Context): List<Checkpoint> =
        runBlocking(Dispatchers.IO) {
            XiaoleDatabase.get(context.applicationContext)
                .runtimeRunDao()
                .inFlightRuns()
                .asSequence()
                .map { stored ->
                    val decodedEvents = stored.events
                        .sortedBy { it.sortIndex }
                        .map { AgentEventJsonCodec.decode(it.eventJson) }
                    Checkpoint(
                        runId = stored.run.runId,
                        ownerInstanceId = stored.run.ownerInstanceId,
                        contextSnapshot = AgentContextSnapshot.decode(stored.run.contextSnapshotJson),
                        operation = stored.run.operation,
                        rewriteTargetMessageId = stored.run.rewriteTargetMessageId,
                        transcript = AgentToolBatchRecovery.completeInterrupted(AgentConversationCodec.decodeTranscript(stored.run.transcriptJson)),
                        handoff = AgentRuntimeWire.EntryHandoff(
                            id = stored.run.handoffId,
                            source = stored.run.handoffSource,
                            payload = stored.run.handoffPayload,
                            dismissEntrySurfaceOnForegroundOperation =
                                stored.run.dismissEntrySurface,
                        ),
                        events = decodedEvents.filterNotNull(),
                        createdAt = stored.run.createdAt,
                        updatedAt = stored.run.updatedAt,
                        eventsCorrupt = decodedEvents.any { it == null },
                    )
                }
                .toList()
        }

    fun saveTranscript(context: Context, runId: String, transcript: List<AgentModelClient.ConversationMessage>) {
        runBlocking(Dispatchers.IO) {
            XiaoleDatabase.get(context.applicationContext).runtimeRunDao()
                .updateTranscript(runId, AgentConversationCodec.encodeTranscriptForStorage(transcript))
        }
    }

    fun saveContext(context: Context, runId: String, snapshot: AgentContextSnapshot) {
        runBlocking(Dispatchers.IO) {
            XiaoleDatabase.get(context.applicationContext).runtimeRunDao().updateContextSnapshot(runId, snapshot.encode())
        }
    }

    fun remove(context: Context, runId: String) {
        if (runId.isBlank()) return
        runBlocking(Dispatchers.IO) {
            XiaoleDatabase.get(context.applicationContext)
                .runtimeRunDao()
                .deleteInFlightRun(runId)
        }
    }

    // ---- R30 scheduled 半边：待决 Decision 原子 checkpoint 与幂等裁决 ----

    /**
     * R30：承载待决 Decision 的 Run（scheduled handoff 或既有 UI checkpoint）在决策点
     * **原子持久化** DecisionRequired 事件 + 续行材料（transcript/contextSnapshot），
     * 成功后才经 [publish] 发布待确认（[PendingDecisionGate] 语义：persist 失败不发布）。
     * 事件损坏时整体回滚、不发布，交由调用方转"结果未知"。
     */
    fun requestPendingDecision(
        context: Context,
        request: AgentRuntimeWire.RunRequest,
        decision: PendingDecision,
        contextSnapshot: AgentContextSnapshot,
        transcript: List<AgentModelClient.ConversationMessage> = emptyList(),
        ownerInstanceId: String = AgentRuntimeProcessIdentity.id,
        now: Long = System.currentTimeMillis(),
        publish: (PendingDecision) -> Unit,
    ): Boolean {
        val handoff = request.handoff ?: return false
        val runId = request.runId.takeIf(String::isNotBlank) ?: return false
        if (decision.runId != runId) return false
        if (!acceptsHandoff(handoff.source, carriesPendingDecision = true)) return false
        return requestPendingDecisionWithGate(
            persist = {
                persistPendingDecision(
                    context = context,
                    request = request,
                    decision = it,
                    contextSnapshot = contextSnapshot,
                    transcript = transcript,
                    ownerInstanceId = ownerInstanceId,
                    now = now,
                )
            },
            publish = publish,
            decision = decision,
        )
    }

    /** R30 原子顺序门装配点：persist（checkpoint 写入）成功才 publish，顺序可独立验证。 */
    internal fun requestPendingDecisionWithGate(
        persist: (PendingDecision) -> Boolean,
        publish: (PendingDecision) -> Unit,
        decision: PendingDecision,
    ): Boolean = PendingDecisionGate(persist, publish).request(decision)

    /**
     * R30 恢复读取：按 runId 取回 pending Decision + 续行材料，供 scheduler 在用户处理后
     * 以同一 runId 续行。checkpoint 丢失/损坏、缺续行 cursor 或决策已裁决时返回 null——
     * 调用方转"结果未知"，不得猜测续行。
     */
    fun pendingDecisionCheckpoint(context: Context, runId: String): PendingDecisionCheckpoint? {
        if (runId.isBlank()) return null
        return runCatching {
            runBlocking(Dispatchers.IO) {
                val dao = XiaoleDatabase.get(context.applicationContext).runtimeRunDao()
                val stored = dao.inFlightRunRows().firstOrNull { it.run.runId == runId }
                    ?: return@runBlocking null
                val run = dao.restoreInFlightRun(stored.run)
                val events = stored.events
                    .sortedBy { it.sortIndex }
                    .map { AgentEventJsonCodec.decode(it.eventJson) }
                val contextSnapshot = runCatching { AgentContextSnapshot.decode(run.contextSnapshotJson) }.getOrNull()
                val transcript = runCatching {
                    AgentToolBatchRecovery.completeInterrupted(
                        AgentConversationCodec.decodeTranscript(run.transcriptJson)
                    )
                }.getOrNull()
                pendingDecisionCheckpointFrom(runId, events, contextSnapshot, transcript)
            }
        }.getOrNull()
    }

    /**
     * R30：DecisionResolved 幂等写事件流（[DecisionResolutionLedger] 语义）——同一 decisionId
     * 只写首次裁决，重复裁决返回 false 且不重复写入；未持久化 DecisionRequired 或 checkpoint
     * 损坏时同样不写入。
     */
    fun resolvePendingDecision(
        context: Context,
        runId: String,
        resolution: DecisionResolution,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (runId.isBlank()) return false
        return runCatching {
            runBlocking(Dispatchers.IO) {
                val database = XiaoleDatabase.get(context.applicationContext)
                database.withTransaction {
                    val dao = database.runtimeRunDao()
                    val stored = dao.inFlightRunRows().firstOrNull { it.run.runId == runId }
                        ?.events.orEmpty()
                    val decoded = stored
                        .sortedBy { it.sortIndex }
                        .map { AgentEventJsonCodec.decode(it.eventJson) }
                    if (decoded.any { it == null }) error("damaged checkpoint")
                    val event = resolutionEventToAppend(decoded.filterIsInstance<AgentEvent>(), resolution)
                        ?: return@withTransaction false
                    dao.appendInFlightEvent(
                        event = RuntimeInFlightEventEntity(
                            runId = runId,
                            sortIndex = (stored.maxOfOrNull { it.sortIndex } ?: -1) + 1,
                            eventJson = AgentEventJsonCodec.encode(event),
                        ),
                        updatedAt = now,
                    )
                    true
                }
            }
        }.getOrDefault(false)
    }

    /** 待决提取：取最后一个尚未裁决的 DecisionRequired；无待决返回 null。 */
    internal fun findPendingDecision(events: List<AgentEvent>): PendingDecision? {
        val resolvedIds = events
            .filterIsInstance<AgentEvent.DecisionResolved>()
            .mapTo(mutableSetOf()) { it.resolution.decisionId }
        return events
            .filterIsInstance<AgentEvent.DecisionRequired>()
            .lastOrNull { it.decision.decisionId !in resolvedIds }
            ?.decision
    }

    /** 同一 decisionId 的 DecisionRequired 只写一次；已写入返回 null。 */
    internal fun decisionEventToAppend(
        events: List<AgentEvent>,
        decision: PendingDecision,
    ): AgentEvent.DecisionRequired? =
        if (events.filterIsInstance<AgentEvent.DecisionRequired>()
                .any { it.decision.decisionId == decision.decisionId }
        ) {
            null
        } else {
            AgentEvent.DecisionRequired(decision)
        }

    /** 裁决写入候选：首次裁决返回事件；重复裁决或未持久化 DecisionRequired 返回 null（不写入）。 */
    internal fun resolutionEventToAppend(
        events: List<AgentEvent>,
        resolution: DecisionResolution,
    ): AgentEvent.DecisionResolved? {
        val requested = events
            .filterIsInstance<AgentEvent.DecisionRequired>()
            .any { it.decision.decisionId == resolution.decisionId }
        if (!requested) return null
        val ledger = DecisionResolutionLedger()
        events.filterIsInstance<AgentEvent.DecisionResolved>().forEach { ledger.resolve(it.resolution) }
        return if (ledger.resolve(resolution)) AgentEvent.DecisionResolved(resolution) else null
    }

    /**
     * R30 恢复装配（纯逻辑）：[storedEvents] 中 null 表示事件解码失败（损坏），
     * [transcript] 为 null 表示续行材料损坏。任一损坏、缺续行 cursor、Decision 与 checkpoint
     * runId 不一致或已裁决时一律返回 null，不猜测续行。
     */
    internal fun pendingDecisionCheckpointFrom(
        runId: String,
        storedEvents: List<AgentEvent?>,
        contextSnapshot: AgentContextSnapshot?,
        transcript: List<AgentModelClient.ConversationMessage>?,
    ): PendingDecisionCheckpoint? {
        if (storedEvents.any { it == null }) return null
        val events = storedEvents.filterIsInstance<AgentEvent>()
        val cursor = contextSnapshot ?: return null
        val messages = transcript ?: return null
        val decision = findPendingDecision(events) ?: return null
        if (decision.runId != runId) return null
        return PendingDecisionCheckpoint(
            runId = runId,
            decision = decision,
            contextSnapshot = cursor,
            transcript = messages,
        )
    }

    private fun persistPendingDecision(
        context: Context,
        request: AgentRuntimeWire.RunRequest,
        decision: PendingDecision,
        contextSnapshot: AgentContextSnapshot,
        transcript: List<AgentModelClient.ConversationMessage>,
        ownerInstanceId: String,
        now: Long,
    ): Boolean {
        val handoff = request.handoff ?: return false
        return runCatching {
            runBlocking(Dispatchers.IO) {
                val database = XiaoleDatabase.get(context.applicationContext)
                // 原子：checkpoint 行 + 续行材料 + DecisionRequired 事件同一事务提交；
                // 任一步失败（含事件损坏）整体回滚，不落半截"等待中"状态。
                database.withTransaction {
                    val dao = database.runtimeRunDao()
                    val transcriptJson = AgentConversationCodec.encodeTranscriptForStorage(transcript)
                    val contextSnapshotJson = contextSnapshot.encode()
                    if (dao.hasInFlightRun(decision.runId)) {
                        dao.updateTranscript(decision.runId, transcriptJson)
                        dao.updateContextSnapshot(decision.runId, contextSnapshotJson)
                    } else {
                        dao.upsertInFlightRun(
                            RuntimeInFlightRunEntity(
                                transcriptJson = transcriptJson,
                                runId = decision.runId,
                                ownerInstanceId = ownerInstanceId,
                                contextSnapshotJson = contextSnapshotJson,
                                operation = request.operation,
                                rewriteTargetMessageId = request.rewriteTargetMessageId,
                                handoffId = handoff.id,
                                handoffSource = handoff.source,
                                handoffPayload = handoff.payload,
                                dismissEntrySurface = handoff.dismissEntrySurfaceOnForegroundOperation,
                                createdAt = now,
                                updatedAt = now,
                            )
                        )
                    }
                    val stored = dao.inFlightRunRows()
                        .firstOrNull { it.run.runId == decision.runId }
                        ?.events.orEmpty()
                    val decoded = stored
                        .sortedBy { it.sortIndex }
                        .map { AgentEventJsonCodec.decode(it.eventJson) }
                    if (decoded.any { it == null }) error("damaged checkpoint")
                    val event = decisionEventToAppend(decoded.filterIsInstance<AgentEvent>(), decision)
                        ?: return@withTransaction
                    dao.appendInFlightEvent(
                        event = RuntimeInFlightEventEntity(
                            runId = decision.runId,
                            sortIndex = (stored.maxOfOrNull { it.sortIndex } ?: -1) + 1,
                            eventJson = AgentEventJsonCodec.encode(event),
                        ),
                        updatedAt = now,
                    )
                }
                true
            }
        }.getOrDefault(false)
    }
}
