package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `RootWorkerRootService` 生命周期策略的 JVM 可测部分（idle 退出、SELF_SUPERSEDED 接管）。
 */
class RootWorkerRootServiceTest {

    @Test fun idleExitRequiresNoActiveTasksNoSupervisorWorkAndGraceElapsed() {
        val policy = RootWorkerLifecyclePolicy(idleGraceMs = 60_000L)
        // 有活动任务：不退
        assertFalse(policy.idleExitDecision(activeTasks = 1, supervisorActive = 0, idleSinceMs = 1L, nowMs = 100_000L))
        // supervisor 仍在跑：不退
        assertFalse(policy.idleExitDecision(activeTasks = 0, supervisorActive = 1, idleSinceMs = 1L, nowMs = 100_000L))
        // 宽限期未到：不退
        assertFalse(policy.idleExitDecision(activeTasks = 0, supervisorActive = 0, idleSinceMs = 1L, nowMs = 30_000L))
        // 宽限期到：退
        assertTrue(policy.idleExitDecision(activeTasks = 0, supervisorActive = 0, idleSinceMs = 1L, nowMs = 61_000L))
    }

    @Test fun supersedeRefusesNewWorkAndExitsOnlyAfterDrain() {
        val policy = RootWorkerLifecyclePolicy(idleGraceMs = 60_000L)
        assertFalse(policy.isRefusingNewWork())
        policy.beginSupersede()
        assertTrue(policy.isRefusingNewWork())
        // 接管期间拒绝新工作；仍有任务时不退（排空中）
        assertFalse(policy.idleExitDecision(activeTasks = 1, supervisorActive = 0, idleSinceMs = 0L, nowMs = 0L))
        // 排空后立即退出（不等宽限——旧实例必须尽快让位新 daemon）
        assertTrue(policy.idleExitDecision(activeTasks = 0, supervisorActive = 0, idleSinceMs = 0L, nowMs = 0L))
    }
}
