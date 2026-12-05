package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RootWorkerResultSpoolTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun spool(
        maxStreamBytes: Long = 1024L * 1024L,
        totalBudgetBytes: Long = 256L * 1024L * 1024L,
        sidecarTtlMs: Long = 7L * 24 * 60 * 60 * 1000,
        now: () -> Long = { 10_000L },
    ) = RootWorkerResultSpool(
        rootDir = tmp.root,
        maxStreamBytes = maxStreamBytes,
        totalBudgetBytes = totalBudgetBytes,
        sidecarTtlMs = sidecarTtlMs,
        now = now,
    )

    @Test fun smallOutputStaysInlineOnly() {
        val captured = spool().capture("fixed_command:t1", ByteArray(100))
        assertNull(captured.outputSpoolId)
        assertEquals(100, captured.inlineTail.size)
        assertFalse(captured.outputTruncated)
    }

    @Test fun largeOutputSpillsToSpoolWithBoundedInlineTail() {
        val captured = spool().capture("fixed_command:t2", ByteArray(40_000))
        assertEquals(RootWorkerContract.MAX_INLINE_TAIL_BYTES, captured.inlineTail.size)
        assertTrue(captured.outputSpoolId != null)
    }

    @Test fun singleStreamOverCapIsTruncated() {
        val captured = spool(maxStreamBytes = 1_000L).capture("fixed_command:t3", ByteArray(2_000))
        assertTrue(captured.outputTruncated)
    }

    @Test fun deliveryDeletesOutputButKeepsSidecar() {
        val spool = spool()
        val captured = spool.capture("fixed_command:t4", ByteArray(40_000))
        spool.writeTerminalSidecar("fixed_command:t4", RootWorkerTaskState.SUCCEEDED, 0, "TASK_SUCCEEDED")
        spool.markDelivered(captured.outputSpoolId)
        // 输出文件已删；sidecar 仍可读（对账证据）
        assertNull(
            runCatching {
                captured.outputSpoolId?.let { java.io.File(java.io.File(tmp.root, "spool"), it).takeIf { f -> f.exists() } }
            }.getOrNull(),
        )
        val sidecar = spool.readTerminalSidecar("fixed_command:t4")
        assertEquals(RootWorkerTaskState.SUCCEEDED, sidecar?.first)
    }

    @Test fun expiredSidecarIsDetectableAndPurgeable() {
        var nowMs = 10_000L
        val spool = spool(sidecarTtlMs = 5_000L, now = { nowMs })
        spool.writeTerminalSidecar("fixed_command:t5", RootWorkerTaskState.FAILED, 1, "TASK_EXIT_NONZERO")
        assertFalse(spool.isSidecarExpired("fixed_command:t5"))
        nowMs = 20_000L
        assertTrue(spool.isSidecarExpired("fixed_command:t5"))
        assertEquals(1, spool.purgeExpired())
    }

    @Test fun budgetEnforcementDropsOldestSpoolFiles() {
        val spool = spool(maxStreamBytes = 40_000L, totalBudgetBytes = 45_000L)
        spool.capture("fixed_command:a", ByteArray(40_000))
        spool.capture("fixed_command:b", ByteArray(40_000))
        val files = java.io.File(tmp.root, "spool").listFiles() ?: emptyArray()
        // 预算 45KB 只容一个 40KB 文件
        assertEquals(1, files.size)
    }
}
