package io.github.luy.xiaoleai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppProcessPolicyTest {
    @Test
    fun `仅主进程初始化完整 Runtime 依赖`() {
        assertTrue(AppProcessPolicy.shouldInitializeFullRuntime("io.github.luy.xiaoleai", "io.github.luy.xiaoleai"))
        assertFalse(AppProcessPolicy.shouldInitializeFullRuntime("io.github.luy.xiaoleai:voice", "io.github.luy.xiaoleai"))
        assertFalse(AppProcessPolicy.shouldInitializeFullRuntime("io.github.luy.xiaoleai:voice_session", "io.github.luy.xiaoleai"))
    }
}
