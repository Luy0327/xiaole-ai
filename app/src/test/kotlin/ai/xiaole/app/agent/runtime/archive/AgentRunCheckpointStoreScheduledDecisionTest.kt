package ai.xiaole.app.agent.runtime.archive

import ai.xiaole.app.agent.model.AgentContextSnapshot
import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.data.db.RuntimeInFlightEventEntity
import ai.xiaole.app.data.db.RuntimeInFlightRunEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.DecisionResolution
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import ai.xiaole.app.agent.runtime.ipc.AgentEvent
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire

/**
 * design_draft §5.1.1 R30（scheduled 半边）DB 级验收：
 * DecisionRequired + 续行材料原子持久化后才 publish；按 runId 恢复读取；
 * resolution 幂等写事件流；损坏 checkpoint 不发布、不猜测续行。
 *
 * 说明：Robolectric/SQLite 用例在宿主沙箱因 native 加载失败（glibc 墙），
 * 需在 proot 门（-PfullSuite=true）下验证；宿主红绿证据见
 * [AgentRunCheckpointPendingDecisionTest]。
 */
@RunWith(RobolectricTestRunner::class)
// 数据库由用例管理，避免 XiaoleApp 的后台预热与关闭、重开数据库竞争。
@Config(sdk = [36], application = android.app.Application::class)
class AgentRunCheckpointStoreScheduledDecisionTest {
    private lateinit var context: android.content.Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        XiaoleDatabase.closeForTests()
        context.deleteDatabase("xiaole.db")
    }

    @After
    fun tearDown() {
        XiaoleDatabase.closeForTests()
        context.deleteDatabase("xiaole.db")
    }

    @Test
    fun scheduledDecision_persistsDecisionAndContinuationBeforePublish() {
        var published: PendingDecision? = null

        val ok = AgentRunCheckpointStore.requestPendingDecision(
            context = context,
            request = scheduledRequest("sched-1"),
            decision = decision("sched-1"),
            contextSnapshot = snapshot(),
            transcript = transcript(),
        ) { d ->
            // publish 必须晚于持久化：此时已可按同一 runId 读回待决与续行材料
            assertNotNull(AgentRunCheckpointStore.pendingDecisionCheckpoint(context, "sched-1"))
            published = d
        }

        assertTrue(ok)
        assertEquals(decision("sched-1"), published)

        val checkpoint = AgentRunCheckpointStore.list(context).single()
        assertEquals("sched-1", checkpoint.runId)
        assertEquals(AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE, checkpoint.handoff.source)
        assertEquals(snapshot(), checkpoint.contextSnapshot)
        assertEquals(transcript(), checkpoint.transcript)
        val required = checkpoint.events.filterIsInstance<AgentEvent.DecisionRequired>()
        assertEquals(1, required.size)
        assertEquals(decision("sched-1"), required.single().decision)

        val pending = AgentRunCheckpointStore.pendingDecisionCheckpoint(context, "sched-1")
        assertNotNull(pending)
        assertEquals(decision("sched-1"), pending!!.decision)
        assertEquals(snapshot(), pending.contextSnapshot)
        assertEquals(transcript(), pending.transcript)
    }

    @Test
    fun repeatedDecisionRequest_doesNotDuplicateDecisionEvent() {
        assertTrue(
            AgentRunCheckpointStore.requestPendingDecision(
                context = context,
                request = scheduledRequest("sched-2"),
                decision = decision("sched-2"),
                contextSnapshot = snapshot(),
                publish = {},
            )
        )
        assertTrue(
            AgentRunCheckpointStore.requestPendingDecision(
                context = context,
                request = scheduledRequest("sched-2"),
                decision = decision("sched-2"),
                contextSnapshot = snapshot(),
                publish = {},
            )
        )

        val events = AgentRunCheckpointStore.list(context).single().events
        assertEquals(1, events.filterIsInstance<AgentEvent.DecisionRequired>().size)
    }

    @Test
    fun externalHandoffSource_isNotAcceptedAndNeverPublished() {
        var published = false
        val request = scheduledRequest("sched-3").copy(
            handoff = AgentRuntimeWire.EntryHandoff(
                id = "sched-3",
                source = "external_assistant",
                payload = "external-1",
            ),
        )

        val ok = AgentRunCheckpointStore.requestPendingDecision(
            context = context,
            request = request,
            decision = decision("sched-3"),
            contextSnapshot = snapshot(),
            publish = { published = true },
        )

        assertFalse("不得泛化到其他 handoff 来源", ok)
        assertFalse("未持久化不得发布", published)
        assertTrue(AgentRunCheckpointStore.list(context).isEmpty())
    }

    @Test
    fun mismatchedRunIds_areRejectedBeforePersisting() {
        var published = false
        val ok = AgentRunCheckpointStore.requestPendingDecision(
            context = context,
            request = scheduledRequest("sched-4"),
            decision = decision("sched-4").copy(runId = "other-run"),
            contextSnapshot = snapshot(),
            publish = { published = true },
        )
        assertFalse(ok)
        assertFalse(published)
        assertTrue(AgentRunCheckpointStore.list(context).isEmpty())
    }

    @Test
    fun damagedCheckpoint_persistsNothingAndNeverPublishes() {
        runBlocking {
            val dao = XiaoleDatabase.get(context).runtimeRunDao()
            dao.replaceInFlightRun(
                RuntimeInFlightRunEntity(
                    runId = "sched-5",
                    ownerInstanceId = "test",
                    handoffId = "sched-5",
                    handoffSource = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
                    handoffPayload = "scheduled-run-5",
                    dismissEntrySurface = false,
                    createdAt = 1L,
                    updatedAt = 1L,
                )
            )
            dao.appendInFlightEvent(
                event = RuntimeInFlightEventEntity(
                    runId = "sched-5",
                    sortIndex = 0,
                    eventJson = "{corrupt",
                ),
                updatedAt = 1L,
            )
        }

        var published = false
        val ok = AgentRunCheckpointStore.requestPendingDecision(
            context = context,
            request = scheduledRequest("sched-5"),
            decision = decision("sched-5"),
            contextSnapshot = snapshot(),
            publish = { published = true },
        )

        assertFalse("损坏 checkpoint 不得发布待确认", ok)
        assertFalse(published)
        val events = AgentRunCheckpointStore.list(context).single().events
        assertTrue(
            "失败必须整体回滚，不得留下半截 DecisionRequired",
            events.none { it is AgentEvent.DecisionRequired },
        )
    }

    @Test
    fun resolution_writesEventStreamOncePerDecisionId() {
        assertTrue(
            AgentRunCheckpointStore.requestPendingDecision(
                context = context,
                request = scheduledRequest("sched-6"),
                decision = decision("sched-6"),
                contextSnapshot = snapshot(),
                publish = {},
            )
        )

        assertTrue(
            AgentRunCheckpointStore.resolvePendingDecision(
                context = context,
                runId = "sched-6",
                resolution = DecisionResolution("dec-1", DecisionOutcome.ALLOW, resolvedAt = 1L),
            )
        )
        assertFalse(
            "重复裁决不重复写入",
            AgentRunCheckpointStore.resolvePendingDecision(
                context = context,
                runId = "sched-6",
                resolution = DecisionResolution("dec-1", DecisionOutcome.REJECT, resolvedAt = 2L),
            )
        )

        val events = AgentRunCheckpointStore.list(context).single().events
        val resolutions = events.filterIsInstance<AgentEvent.DecisionResolved>()
        assertEquals(1, resolutions.size)
        assertEquals(DecisionOutcome.ALLOW, resolutions.single().resolution.outcome)
        assertNull(AgentRunCheckpointStore.pendingDecisionCheckpoint(context, "sched-6"))
    }

    @Test
    fun resolution_isReadableByRuntimeAndNextSortIndexNeverOverwritesIt() {
        assertTrue(
            AgentRunCheckpointStore.requestPendingDecision(
                context = context,
                request = scheduledRequest("sched-8"),
                decision = decision("sched-8"),
                contextSnapshot = snapshot(),
                publish = {},
            )
        )
        val expected = DecisionResolution("dec-1", DecisionOutcome.ALLOW, resolvedAt = 9L)
        assertTrue(
            AgentRunCheckpointStore.resolvePendingDecision(
                context = context,
                runId = "sched-8",
                resolution = expected,
            )
        )

        assertEquals(expected, AgentRunCheckpointStore.decisionResolution(context, "sched-8", "dec-1"))
        val events = AgentRunCheckpointStore.list(context).single().events
        assertEquals(events.size, AgentRunCheckpointStore.nextSortIndex(context, "sched-8"))
        assertNull(AgentRunCheckpointStore.decisionResolution(context, "sched-8", "other"))
    }

    @Test
    fun recovery_returnsPendingDecisionAfterRestart_andNullWhenMissing() {
        assertTrue(
            AgentRunCheckpointStore.requestPendingDecision(
                context = context,
                request = scheduledRequest("sched-7"),
                decision = decision("sched-7"),
                contextSnapshot = snapshot(),
                transcript = transcript(),
                publish = {},
            )
        )

        // 模拟进程重启：关闭后重开数据库再按同一 runId 续行
        XiaoleDatabase.closeForTests()

        val pending = AgentRunCheckpointStore.pendingDecisionCheckpoint(context, "sched-7")
        assertNotNull(pending)
        assertEquals(decision("sched-7"), pending!!.decision)
        assertEquals(snapshot(), pending.contextSnapshot)
        assertEquals(transcript(), pending.transcript)
        assertNull(
            "不存在的 checkpoint 不得猜测",
            AgentRunCheckpointStore.pendingDecisionCheckpoint(context, "unknown-run"),
        )
    }

    private fun decision(runId: String) = PendingDecision(
        decisionId = "dec-1",
        taskId = "sched:task-1",
        runId = runId,
        nodeId = "node-2",
        actionScope = "向联系人 A 发送消息",
        onReject = OnReject.SKIP_ACTION,
    )

    private fun snapshot() = AgentContextSnapshot(
        operationId = "op-1",
        messages = listOf(AgentModelClient.ConversationMessage(role = "user", content = "你好")),
    )

    private fun transcript() = listOf(AgentModelClient.ConversationMessage(role = "assistant", content = "在的"))

    private fun scheduledRequest(runId: String): AgentRuntimeWire.RunRequest =
        AgentRuntimeWire.RunRequest(
            runId = runId,
            prompt = "测试",
            config = AgentModelClient.ModelConfig(
                baseUrl = "https://example.com/v1",
                apiKey = "test-key",
                model = "test-model",
                systemPrompt = "",
            ),
            images = emptyList(),
            handoff = AgentRuntimeWire.EntryHandoff(
                id = runId,
                source = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
                payload = "scheduled-run-1",
            ),
        )
}
