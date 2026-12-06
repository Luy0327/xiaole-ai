package ai.xiaole.app.agent.runtime.receipt

import ai.xiaole.app.autonomy.ActionRisk
import ai.xiaole.app.autonomy.AutonomyDomain
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AgentActionReceiptStoreTest {
    private val file: File = Files.createTempFile("agent-receipts", ".jsonl").toFile()

    @After
    fun tearDown() {
        file.delete()
    }

    @Test
    fun receiptsAreAppendOnlyAndFilteredByTask() {
        AgentActionReceiptStore.record(file, receipt(taskId = "task-1", summary = "发送消息", runId = "run-1"))
        AgentActionReceiptStore.record(file, receipt(taskId = "task-2", summary = "删除文件", runId = "run-2"))

        val firstTask = AgentActionReceiptStore.list(file, taskId = "task-1")
        assertEquals(1, firstTask.size)
        assertEquals("发送消息", firstTask.single().summary)
        assertEquals("run-1", firstTask.single().runId)

        val all = AgentActionReceiptStore.list(file)
        assertEquals(listOf("删除文件", "发送消息"), all.map { it.summary })
    }

    @Test
    fun malformedLinesAreIgnoredAndDecisionIdSurvives() {
        AgentActionReceiptStore.record(
            file,
            receipt(taskId = "task-3", summary = "支付", runId = "run-3").copy(decisionId = "dec-3"),
        )
        file.appendText("{broken\n")

        val loaded = AgentActionReceiptStore.list(file, taskId = "task-3").single()
        assertEquals("dec-3", loaded.decisionId)
        assertFalse(loaded.reversible)
    }

    private fun receipt(taskId: String, summary: String, runId: String) =
        AgentActionReceiptStore.newReceipt(
            runId = runId,
            taskId = taskId,
            decisionId = null,
            toolName = "browser_use",
            domain = AutonomyDomain.EXTERNAL_ACTIONS,
            risk = ActionRisk.HIGH,
            reversible = false,
            target = "https://example.com",
            summary = summary,
            createdAt = 100L,
        )
}
