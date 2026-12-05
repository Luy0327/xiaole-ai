package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootWorkerContractTest {

    private fun request(
        operation: RootWorkerOperation = RootWorkerOperation.FIXED_COMMAND,
        payload: ByteArray = byteArrayOf(1, 2, 3),
        sourceType: String = "fixed_command",
        sourceTaskId: String = "task-1",
        taskDeadline: Long? = 1_000L,
    ) = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "1.0.0",
        ownerUid = 10123,
        androidUserId = 0,
        sourceType = sourceType,
        sourceTaskId = sourceTaskId,
        operation = operation,
        callTimeoutMs = RootWorkerTimeouts.callTimeoutFor(operation),
        taskDeadlineElapsedRealtimeMs = taskDeadline,
        payload = payload,
    )

    @Test fun validRequestPasses() {
        assertEquals(RootWorkerValidation.Valid, RootWorkerContract.validate(request(), nowElapsedRealtimeMs = 0L))
    }

    @Test fun invalidMagicVersionAndTaskIdAreRejected() {
        assertTrue(
            RootWorkerContract.validate(
                request().withMagic("BAD"), nowElapsedRealtimeMs = 0L,
            ) is RootWorkerValidation.Invalid,
        )
        assertTrue(
            RootWorkerContract.validate(
                request().withProtocol(999), nowElapsedRealtimeMs = 0L,
            ) is RootWorkerValidation.Invalid,
        )
        assertEquals(
            RootWorkerReasonCodes.TASK_ID_INVALID,
            (RootWorkerContract.validate(request(sourceTaskId = "bad id"), 0L) as RootWorkerValidation.Invalid).reasonCode,
        )
        // sourceType 必须在闭集内
        assertEquals(
            RootWorkerReasonCodes.TASK_ID_INVALID,
            (RootWorkerContract.validate(request(sourceType = "unknown_kind"), 0L) as RootWorkerValidation.Invalid).reasonCode,
        )
    }

    @Test fun perOperationPayloadCapsApply() {
        val oversized = ByteArray(RootWorkerOperation.TERMINAL_SESSION_RESIZE.maxPayloadBytes + 1)
        assertEquals(
            RootWorkerReasonCodes.INPUT_LIMIT,
            (
                RootWorkerContract.validate(
                    request(operation = RootWorkerOperation.TERMINAL_SESSION_RESIZE, payload = oversized),
                    0L,
                ) as RootWorkerValidation.Invalid
                ).reasonCode,
        )
    }

    @Test fun channelCallsAreExemptFromTaskDeadline() {
        // 通道调用：即使任务 deadline 字段为过去也不拒
        val query = request(operation = RootWorkerOperation.TASK_QUERY, taskDeadline = 1L)
        assertEquals(RootWorkerValidation.Valid, RootWorkerContract.validate(query, nowElapsedRealtimeMs = 100L))
        // 执行类操作：过期 deadline 拒绝
        val command = request(operation = RootWorkerOperation.FIXED_COMMAND, taskDeadline = 1L)
        assertEquals(
            RootWorkerReasonCodes.DEADLINE_EXPIRED,
            (RootWorkerContract.validate(command, nowElapsedRealtimeMs = 100L) as RootWorkerValidation.Invalid).reasonCode,
        )
    }

    @Test fun timeoutDefaultsAndClampsArePinned() {
        assertEquals(5_000L, RootWorkerTimeouts.callTimeoutFor(RootWorkerOperation.TASK_QUERY))
        assertEquals(10_000L, RootWorkerTimeouts.callTimeoutFor(RootWorkerOperation.FIXED_COMMAND))
        assertEquals(RootWorkerTimeouts.TASK_DEADLINE_DEFAULT_MS, RootWorkerTimeouts.clampTaskDeadline(null))
        assertEquals(RootWorkerTimeouts.TASK_DEADLINE_MAX_MS, RootWorkerTimeouts.clampTaskDeadline(Long.MAX_VALUE))
    }

    @Test fun requestIsImmutableAndEqualityUsesContentDigest() {
        val source = byteArrayOf(1, 2, 3)
        val a = request(payload = source)
        source[0] = 9 // 构造后改原数组不影响请求
        val b = request(payload = byteArrayOf(1, 2, 3))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertEquals(3, a.payloadSize)
        val copy = a.payload
        copy[0] = 7 // 访问器返回副本
        assertEquals(1, a.payload[0].toInt())
        assertNotEquals(a, request(payload = byteArrayOf(9, 2, 3)))
    }

    @Test fun conflictEnvelopeCarriesZeroExecutionPayload() {
        val envelope = RootWorkerResult.conflictEnvelope(10123, 0, "fixed_command", "task-1")
        assertEquals(RootWorkerReasonCodes.TASK_ID_CONFLICT, envelope.reasonCode)
        assertEquals(0, envelope.inlineTailSize)
        assertEquals(-1, envelope.exitCode)
        assertEquals("", envelope.workerTaskId)
        assertEquals(0L, envelope.generation)
        // 不继承任何执行字段
        assertEquals(null, envelope.outputSpoolId)
    }

    @Test fun taskTransitionsEncodeEdgeRules() {
        // 取消粘滞
        assertEquals(RootWorkerTaskState.CANCELLED, RootWorkerTaskTransitions.cancelNext(RootWorkerTaskState.ACCEPTED))
        assertEquals(RootWorkerTaskState.CANCEL_REQUESTED, RootWorkerTaskTransitions.cancelNext(RootWorkerTaskState.RUNNING))
        assertEquals(null, RootWorkerTaskTransitions.cancelNext(RootWorkerTaskState.CANCELLED))
        assertEquals(null, RootWorkerTaskTransitions.cancelNext(RootWorkerTaskState.SUCCEEDED))
        // 完成：取消确认优先于晚到完成
        assertEquals(
            RootWorkerTaskState.CANCELLED,
            RootWorkerTaskTransitions.completeNext(RootWorkerTaskState.CANCEL_REQUESTED, 0),
        )
        assertEquals(RootWorkerTaskState.SUCCEEDED, RootWorkerTaskTransitions.completeNext(RootWorkerTaskState.RUNNING, 0))
        assertEquals(RootWorkerTaskState.FAILED, RootWorkerTaskTransitions.completeNext(RootWorkerTaskState.RUNNING, 1))
        assertEquals(null, RootWorkerTaskTransitions.completeNext(RootWorkerTaskState.ACCEPTED, 0))
        // 超时：ACCEPTED/RUNNING 可超时，终态不可
        assertTrue(RootWorkerTaskTransitions.canTimeOut(RootWorkerTaskState.ACCEPTED))
        assertFalse(RootWorkerTaskTransitions.canTimeOut(RootWorkerTaskState.CANCELLED))
    }

    @Test fun reasonCodeTableCoversFailClosedCodes() {
        listOf(
            RootWorkerReasonCodes.WORKER_UNAVAILABLE,
            RootWorkerReasonCodes.WORKER_BOOTSTRAP_FAILED,
            RootWorkerReasonCodes.WORKER_HANDOFF_FAILED,
            RootWorkerReasonCodes.WORKER_PROTOCOL_MISMATCH,
        ).forEach { code -> assertTrue(code in RootWorkerReasonCodes.userFacing) }
    }
}

private fun RootWorkerRequest.withMagic(magic: String): RootWorkerRequest = RootWorkerRequest(
    magic, protocolVersion, appVersion, ownerUid, androidUserId, sourceType, sourceTaskId,
    operation, callTimeoutMs, taskDeadlineElapsedRealtimeMs, payload,
)

private fun RootWorkerRequest.withProtocol(version: Int): RootWorkerRequest = RootWorkerRequest(
    magic, version, appVersion, ownerUid, androidUserId, sourceType, sourceTaskId,
    operation, callTimeoutMs, taskDeadlineElapsedRealtimeMs, payload,
)
