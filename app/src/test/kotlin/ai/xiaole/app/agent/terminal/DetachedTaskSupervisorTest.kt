package ai.xiaole.app.agent.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP4 条目 49：DetachedTaskSupervisor 迁移面契约——root 启动器走 worker，
 * 无 worker 环境 fail-closed（结构化失败码），守护任务逃离回收语义不变。
 */
class DetachedTaskSupervisorTest {

    @Test fun rootLaunchWithoutWorkerFailsClosedWithStructuredCode() {
        val supervisor = DetachedTaskSupervisor(
            logger = NoopLogger,
            recordsFile = java.io.File.createTempFile("tasks", ".json").also { it.deleteOnExit() },
            daemonDir = java.nio.file.Files.createTempDirectory("daemon-dir").toFile().also { it.deleteOnExit() }.path,
        )
        // 无 worker runtime：root 一次性命令 fail-closed（不抛，结构化失败）
        val result = supervisor.launchRaw(
            identity = "root",
            environment = TerminalEnvironment.ANDROID,
            script = "id -u",
            timeoutSeconds = 2,
        )
        assertEquals(-1, result.exitCode)
        assertTrue("应带结构化失败说明", result.stderr.isNotEmpty())
    }

    private object NoopLogger : ai.xiaole.app.core.AgentLogger {
        override fun debug(message: () -> String) = Unit
        override fun info(message: String) = Unit
        override fun warn(message: String) = Unit
        override fun error(message: String, throwable: Throwable?) = Unit
    }
}
