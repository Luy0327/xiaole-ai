package ai.xiaole.app.agent.terminal

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP4 条目 49：ShellProcessSupervisor 迁移面契约——root 分支走注入工厂/worker 会话，
 * 无 worker 环境返回 null（fail-closed 不抛），user 分支不受迁移影响。
 */
class ShellProcessSupervisorTest {

    @Test fun rootBranchUsesInjectedFactoryWhenProvided() {
        var launched: String? = null
        val supervisor = ShellProcessSupervisor(
            allowTreeFallback = false,
            rootAvailable = { true },
            rootProcessFactory = { command ->
                launched = command
                null // 工厂返回 null ⇒ 启动失败路径（不抛）
            },
        )
        val process = supervisor.startShellProcess("root", "id -u", mergeStderr = true)
        assertNull(process)
        assertNotNull("工厂应收到 launcher", launched)
    }

    @Test fun rootBranchWithoutFactoryOrWorkerFailsClosed() {
        val supervisor = ShellProcessSupervisor(
            allowTreeFallback = false,
            rootAvailable = { true },
            rootProcessFactory = null,
        )
        // 无注入工厂且无 worker runtime：返回 null（fail-closed），不抛
        assertNull(supervisor.startShellProcess("root", "id -u", mergeStderr = true))
    }

    @Test fun rootUnavailableRefusesRootIdentity() {
        val supervisor = ShellProcessSupervisor(
            allowTreeFallback = false,
            rootAvailable = { false },
            rootProcessFactory = { command -> throw AssertionError("不应被调用：$command") },
        )
        assertNull(supervisor.startShellProcess("root", "id -u", mergeStderr = true))
    }

    @Test fun invalidIdentityIsRejected() {
        val supervisor = ShellProcessSupervisor(allowTreeFallback = false)
        var thrown = false
        runCatching { supervisor.startShellProcess("daemon", "id", mergeStderr = true) }
            .onFailure { thrown = true }
        assertTrue(thrown)
    }
}
