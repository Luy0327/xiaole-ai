package ai.xiaole.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppProcessPolicyTest {
    @Test
    fun `仅主进程初始化完整 Runtime 依赖`() {
        assertTrue(AppProcessPolicy.shouldInitializeFullRuntime("ai.xiaole.app", "ai.xiaole.app"))
        assertFalse(AppProcessPolicy.shouldInitializeFullRuntime("ai.xiaole.app:voice", "ai.xiaole.app"))
        assertFalse(AppProcessPolicy.shouldInitializeFullRuntime("ai.xiaole.app:voice_session", "ai.xiaole.app"))
    }
}
