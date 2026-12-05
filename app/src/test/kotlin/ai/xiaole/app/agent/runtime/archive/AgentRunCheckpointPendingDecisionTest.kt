package ai.xiaole.app.agent.runtime.archive

import ai.xiaole.app.agent.model.AgentContextSnapshot
import ai.xiaole.app.agent.model.AgentConversationCodec
import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.DecisionResolution
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import ai.xiaole.app.agent.runtime.ipc.AgentEvent
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * design_draft §5.1.1 R29/R30（scheduled 半边）纯 JVM 契约：
 * - checkpoint 只承接 Agent UI 与“承载待决 Decision”的 scheduled handoff，不泛化到其他来源；
 * - DecisionRequired 事件 + 续行材料必须先持久化成功才 publish（PendingDecisionGate 顺序）；
 * - 恢复读取不猜测续行：事件损坏 / 缺续行 cursor / 已裁决 / runId 不一致一律返回 null；
 * - DecisionResolved 按 decisionId 幂等写事件流，未持久化 DecisionRequired 的裁决不写入。
 */
class AgentRunCheckpointPendingDecisionTest {

    private val decision = PendingDecision(
        decisionId = "dec-1",
        taskId = "sched:task-1",
        runId = "sched-1",
        nodeId = "node-2",
        actionScope = "向联系人 A 发送消息",
        onReject = OnReject.SKIP_ACTION,
    )

    private fun required(d: PendingDecision = decision) = AgentEvent.DecisionRequired(d)

    private fun resolved(
        id: String,
        outcome: DecisionOutcome,
        at: Long = 1L,
    ) = AgentEvent.DecisionResolved(DecisionResolution(id, outcome, resolvedAt = at))

    private fun snapshot() = AgentContextSnapshot(
        operationId = "op-1",
        messages = listOf(AgentModelClient.ConversationMessage(role = "user", content = "你好")),
    )

    private fun transcript() = listOf(AgentModelClient.ConversationMessage(role = "assistant", content = "在的"))

    // ---- 接受策略：scheduled 仅在承载待决 Decision 时进入 checkpoint ----

    @Test
    fun acceptsHandoff_agentUiAlwaysScheduledOnlyWhenCarryingDecision() {
        assertTrue(
            "Agent UI handoff 既有路径不变",
            AgentRunCheckpointStore.acceptsHandoff(AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE, carriesPendingDecision = false),
        )
        assertTrue(
            AgentRunCheckpointStore.acceptsHandoff(AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE, carriesPendingDecision = true),
        )
        assertFalse(
            "scheduled run 不承载待决 Decision 时不得进入 checkpoint",
            AgentRunCheckpointStore.acceptsHandoff(AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE, carriesPendingDecision = false),
        )
        assertTrue(
            "承载待决 Decision 的 scheduled handoff 必须被接受（R30）",
            AgentRunCheckpointStore.acceptsHandoff(AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE, carriesPendingDecision = true),
        )
    }

    @Test
    fun acceptsHandoff_otherSourcesNeverGeneralized() {
        assertFalse(
            AgentRunCheckpointStore.acceptsHandoff("external_assistant", carriesPendingDecision = false),
        )
        assertFalse(
            "不得泛化到其他来源",
            AgentRunCheckpointStore.acceptsHandoff("external_assistant", carriesPendingDecision = true),
        )
        assertFalse(
            AgentRunCheckpointStore.acceptsHandoff("", carriesPendingDecision = true),
        )
    }

    // ---- R30 原子顺序门：persist 成功才 publish ----

    @Test
    fun gate_neverPublishesWhenPersistFails() {
        val published = mutableListOf<PendingDecision>()
        val ok = AgentRunCheckpointStore.requestPendingDecisionWithGate(
            persist = { false },
            publish = { published += it },
            decision = decision,
        )
        assertFalse("持久化失败必须返回失败", ok)
        assertTrue("持久化失败不得发布待确认", published.isEmpty())
    }

    @Test
    fun gate_publishesOnceAfterPersistSucceeds() {
        val order = mutableListOf<String>()
        val published = mutableListOf<PendingDecision>()
        val ok = AgentRunCheckpointStore.requestPendingDecisionWithGate(
            persist = {
                order += "persist"
                true
            },
            publish = {
                order += "publish"
                published += it
            },
            decision = decision,
        )
        assertTrue(ok)
        assertEquals(listOf("persist", "publish"), order)
        assertEquals(listOf(decision), published)
    }

    // ---- 恢复读取装配：不猜测续行 ----

    @Test
    fun recovery_keepsDecisionMetadataAndContinuationMaterials() {
        val restored = AgentRunCheckpointStore.pendingDecisionCheckpointFrom(
            runId = "sched-1",
            storedEvents = listOf(required()),
            contextSnapshot = AgentContextSnapshot.decode(snapshot().encode()),
            transcript = AgentConversationCodec.decodeTranscript(
                AgentConversationCodec.encodeTranscriptForStorage(transcript())
            ),
        )

        assertNotNull(restored)
        val checkpoint = restored!!
        assertEquals("sched-1", checkpoint.runId)
        assertEquals("dec-1", checkpoint.decision.decisionId)
        assertEquals("sched:task-1", checkpoint.decision.taskId)
        assertEquals("sched-1", checkpoint.decision.runId)
        assertEquals("node-2", checkpoint.decision.nodeId)
        assertEquals("向联系人 A 发送消息", checkpoint.decision.actionScope)
        assertEquals(OnReject.SKIP_ACTION, checkpoint.decision.onReject)
        assertEquals(snapshot(), checkpoint.contextSnapshot)
        assertEquals(transcript(), checkpoint.transcript)
    }

    @Test
    fun recovery_corruptEventYieldsNullWithoutGuessing() {
        assertNull(
            "事件损坏不得猜测续行",
            AgentRunCheckpointStore.pendingDecisionCheckpointFrom(
                runId = "sched-1",
                storedEvents = listOf(required(), null),
                contextSnapshot = snapshot(),
                transcript = transcript(),
            ),
        )
    }

    @Test
    fun recovery_missingContinuationCursorYieldsNull() {
        assertNull(
            "缺续行 cursor 不得猜测续行",
            AgentRunCheckpointStore.pendingDecisionCheckpointFrom(
                runId = "sched-1",
                storedEvents = listOf(required()),
                contextSnapshot = null,
                transcript = transcript(),
            ),
        )
    }

    @Test
    fun recovery_corruptTranscriptYieldsNull() {
        assertNull(
            AgentRunCheckpointStore.pendingDecisionCheckpointFrom(
                runId = "sched-1",
                storedEvents = listOf(required()),
                contextSnapshot = snapshot(),
                transcript = null,
            ),
        )
    }

    @Test
    fun recovery_resolvedDecisionYieldsNull() {
        assertNull(
            "已裁决不再是待决",
            AgentRunCheckpointStore.pendingDecisionCheckpointFrom(
                runId = "sched-1",
                storedEvents = listOf(required(), resolved("dec-1", DecisionOutcome.ALLOW)),
                contextSnapshot = snapshot(),
                transcript = transcript(),
            ),
        )
    }

    @Test
    fun recovery_decisionRunIdMismatchYieldsNull() {
        val mismatched = decision.copy(runId = "other-run")
        assertNull(
            "Decision 与 checkpoint runId 不一致视为损坏，不得猜测续行",
            AgentRunCheckpointStore.pendingDecisionCheckpointFrom(
                runId = "sched-1",
                storedEvents = listOf(required(mismatched)),
                contextSnapshot = snapshot(),
                transcript = transcript(),
            ),
        )
    }

    // ---- 待决提取 ----

    @Test
    fun findPendingDecision_prefersLastUnresolvedDecision() {
        val second = decision.copy(decisionId = "dec-2")
        assertEquals(
            "已裁决的 dec-2 之后仍应返回未裁决的 dec-1",
            decision,
            AgentRunCheckpointStore.findPendingDecision(
                listOf(required(), required(second), resolved("dec-2", DecisionOutcome.REJECT))
            ),
        )
        assertEquals(
            second,
            AgentRunCheckpointStore.findPendingDecision(listOf(required(), required(second))),
        )
        assertNull(
            AgentRunCheckpointStore.findPendingDecision(
                listOf(required(), resolved("dec-1", DecisionOutcome.ALLOW))
            ),
        )
        assertNull(AgentRunCheckpointStore.findPendingDecision(emptyList()))
    }

    // ---- DecisionResolved 幂等写事件流 ----

    @Test
    fun resolution_firstWriteWinsDuplicatesIgnored() {
        val first = AgentRunCheckpointStore.resolutionEventToAppend(
            listOf(required()),
            DecisionResolution("dec-1", DecisionOutcome.ALLOW, resolvedAt = 1L),
        )
        assertNotNull(first)

        val duplicate = AgentRunCheckpointStore.resolutionEventToAppend(
            listOf(required(), resolved("dec-1", DecisionOutcome.ALLOW)),
            DecisionResolution("dec-1", DecisionOutcome.REJECT, resolvedAt = 2L),
        )
        assertNull("重复裁决不重复写入", duplicate)
    }

    @Test
    fun resolution_unknownDecisionIsNotWritten() {
        assertNull(
            "未持久化 DecisionRequired 的裁决不写入（不猜测）",
            AgentRunCheckpointStore.resolutionEventToAppend(
                emptyList(),
                DecisionResolution("dec-unknown", DecisionOutcome.ALLOW, resolvedAt = 1L),
            ),
        )
    }

    // ---- DecisionRequired 事件写入幂等 ----

    @Test
    fun decisionEvent_isAppendedOnlyOncePerDecisionId() {
        assertNotNull(
            AgentRunCheckpointStore.decisionEventToAppend(emptyList(), decision),
        )
        assertNull(
            "同一 decisionId 的 DecisionRequired 不得重复写入",
            AgentRunCheckpointStore.decisionEventToAppend(listOf(required()), decision),
        )
        assertNotNull(
            "不同 decision 仍可写入",
            AgentRunCheckpointStore.decisionEventToAppend(
                listOf(required()),
                decision.copy(decisionId = "dec-2"),
            ),
        )
    }
}
