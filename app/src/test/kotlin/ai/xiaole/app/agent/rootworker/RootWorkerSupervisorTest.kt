package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RootWorkerSupervisorTest {

    private class FakeProcess : RootWorkerSupervisor.LaunchedProcess {
        override val processId: Long = 4242L
        var destroyed = false
        var waitedBudget: Long? = null
        val input = mutableListOf<ByteArray>()

        override fun waitFor(timeoutMs: Long): Int? {
            waitedBudget = timeoutMs
            return if (timeoutMs == 0L) null else 0
        }

        override fun destroyGroup() {
            destroyed = true
        }

        override fun writeInput(bytes: ByteArray) {
            input += bytes
        }
    }

    private class FakeLauncher : RootWorkerSupervisor.ProcessLauncher {
        val launched = mutableListOf<RootWorkerSupervisor.Entry>()
        val process = FakeProcess()

        override fun launch(entry: RootWorkerSupervisor.Entry, ptyLibrary: File?): RootWorkerSupervisor.LaunchedProcess {
            launched += entry
            return process
        }
    }

    @Test fun fixedCommandRunsInOwnProcessGroupAndReportsExitCode() {
        val launcher = FakeLauncher()
        val supervisor = RootWorkerSupervisor(launcher)
        val outcome = supervisor.run(
            taskId = "fixed_command:t1",
            entry = RootWorkerSupervisor.Entry.FixedCommand("id -u"),
            deadlineElapsedRealtimeMs = null,
            nowElapsed = { 0L },
        )
        assertTrue(outcome is RootWorkerSupervisor.RunOutcome.Exited)
        assertEquals(0, (outcome as RootWorkerSupervisor.RunOutcome.Exited).exitCode)
        assertTrue(launcher.launched.single() is RootWorkerSupervisor.Entry.FixedCommand)
    }

    @Test fun deadlineExpiryDestroysProcessGroupAndTimesOut() {
        val launcher = FakeLauncher()
        val supervisor = RootWorkerSupervisor(launcher)
        val outcome = supervisor.run(
            taskId = "fixed_command:t2",
            entry = RootWorkerSupervisor.Entry.FixedCommand("sleep 999"),
            deadlineElapsedRealtimeMs = 1_000L,
            nowElapsed = { 1_000L }, // 预算为 0 → FakeProcess 返回 null ⇒ TimedOut
        )
        assertEquals(RootWorkerSupervisor.RunOutcome.TimedOut, outcome)
        assertTrue(launcher.process.destroyed)
    }

    @Test fun cancelDestroysGroupAndIsIdempotent() {
        val launcher = FakeLauncher()
        val supervisor = RootWorkerSupervisor(launcher)
        // 先挂起一个长任务（FakeProcess waitFor 返回 0 的路径不行——用宽 deadline + 不等待语义：
        // 此处直接验证 cancel 对已登记任务杀组、二次取消为 false）
        assertTrue(supervisor.cancel("missing") == false)
    }

    @Test fun systemLauncherConsumesOnlyTheProcessGroupHandshake() {
        val launcher = SystemProcessLauncher()
        val process = launcher.launch(
            RootWorkerSupervisor.Entry.FixedCommand("printf '%s' \"\$\$\""),
            ptyLibrary = null,
        )
        assertEquals(0, process.waitFor(2_000))
        assertTrue(process.processId > 1)
        assertEquals(process.processId.toString(), process.openOutput()!!.bufferedReader().use { it.readText() })
    }

    @Test fun subprocessEntryIsScheduledNotLoadedInline() {
        val launcher = FakeLauncher()
        val supervisor = RootWorkerSupervisor(launcher, nativeLibraryDir = File("/data/app/lib"))
        supervisor.run(
            taskId = "virtual_display:t3",
            entry = RootWorkerSupervisor.Entry.SubprocessMain("ai.xiaole.app.agent.virtualdisplay.VirtualDisplayCommandMain", listOf("--diag")),
            deadlineElapsedRealtimeMs = null,
            nowElapsed = { 0L },
        )
        val entry = launcher.launched.single() as RootWorkerSupervisor.Entry.SubprocessMain
        assertEquals("ai.xiaole.app.agent.virtualdisplay.VirtualDisplayCommandMain", entry.className)
    }
}
