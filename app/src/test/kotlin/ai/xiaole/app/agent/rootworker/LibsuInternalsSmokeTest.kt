package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * libsu 内部机制冒烟（升级护栏）：断言固定构件仍含适配器依赖的类/方法签名。
 * 只证存在性，不证信任链语义（语义靠 instrumentation/真机门槛）。
 */
class LibsuInternalsSmokeTest {

    @Test fun rootServiceExposesDaemonModeAndLifecycleApi() {
        val rootService = Class.forName("com.topjohnwu.superuser.ipc.RootService")
        assertTrue(rootService.getMethod("stopSelf").returnType == Void.TYPE)
        assertTrue(rootService.getDeclaredMethod("onBind", android.content.Intent::class.java) != null)
        val category = rootService.getField("CATEGORY_DAEMON_MODE")
        assertTrue(category.get(null) is String)
    }

    @Test fun libsuInternalClassesUsedByBootstrapArePresent() {
        // RootWorkerBootstrap 依赖的 libsu 公共 API 类
        Class.forName("com.topjohnwu.superuser.ipc.RootService")
        // 内部机制类（证据表引用；缺失即触发升级重审）
        listOf(
            "com.topjohnwu.superuser.internal.RootServiceServer",
            "com.topjohnwu.superuser.internal.RootServiceManager",
        ).forEach { className ->
            assertTrue("missing $className", runCatching { Class.forName(className) }.isSuccess)
        }
    }
}
