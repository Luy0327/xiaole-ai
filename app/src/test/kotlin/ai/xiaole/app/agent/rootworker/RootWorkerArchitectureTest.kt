package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP4 条目 48：架构不变式门槛（源码扫描型）。
 *
 * 锁定的不变式（设计修正案"唯一特权入口"）：
 * 1. `ProcessBuilder("su"` 直启仅允许在白名单文件（RootAccess 探测 + BoundedRootCommandExecutor）。
 * 2. `app_process` 命令串拼接仅允许在 worker 侧（RootWorkerSupervisor 装配）。
 * 3. Root worker 协议类型（IRootWorker/Contract/Registry）不被 device/terminal/phone 包外引用
 *    ——业务调用只经 RootExecutionGateway/RootWorkerRuntime。
 */
class RootWorkerArchitectureTest {

    private val sourceRoot: File = File("src/main/kotlin/ai/xiaole/app")

    private fun kotlinFiles(): List<File> =
        sourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test fun suDirectLaunchIsWhitelistedOnly() {
        val allowed = setOf("RootAccess.kt", "BoundedRootCommandExecutor.kt")
        val offenders = kotlinFiles().filter { file ->
            file.name !in allowed &&
                file.readText().let { text ->
                    Regex("ProcessBuilder\\s*\\(\\s*\"su\"").containsMatchIn(text) ||
                        Regex("\"su\"\\s*,\\s*\"-c\"").containsMatchIn(text)
                }
        }
        assertTrue(
            "su 直启越界：${offenders.map { it.path }}",
            offenders.isEmpty(),
        )
    }

    @Test fun appProcessCommandAssemblyIsWorkerSideOnly() {
        val allowed = setOf("RootWorkerSupervisor.kt")
        val offenders = kotlinFiles().filter { file ->
            file.name !in allowed &&
                file.readText().let { text ->
                    Regex("app_process").containsMatchIn(text) &&
                        !text.lines().any { line ->
                            val trimmed = line.trim()
                            trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
                        }.let { allCommented -> allCommented && false } &&
                        text.lines().any { line ->
                            val trimmed = line.trim()
                            Regex("app_process").containsMatchIn(line) &&
                                !trimmed.startsWith("//") && !trimmed.startsWith("*") && !trimmed.startsWith("/*")
                        }
                }
        }
        assertTrue(
            "app_process 拼接越界：${offenders.map { it.path }}",
            offenders.isEmpty(),
        )
    }

    @Test fun rootWorkerProtocolTypesAreNotReferencedOutsideTheMigrationSurface() {
        // 业务调用只准经 RootExecutionGateway/RootWorkerRuntime；协议类型（Contract/Registry/
        // IRootWorker）的引用者必须在 rootworker 包内或显式集成面（AppContainer/执行器白名单）。
        val allowedFiles = setOf(
            "AppContainer.kt",
            "RootAccess.kt",
            "BoundedRootCommandExecutor.kt",
            "AgentFileReferenceGateway.kt",
            "ShellProcessSupervisor.kt",
            "DetachedTaskSupervisor.kt",
            "RootWorkerRuntime.kt",
            "RootTaskLedgerDataStore.kt",
        )
        val protocolMarkers = listOf(
            "RootWorkerContract.", "RootWorkerTaskRegistry.", "IRootWorker.",
            "RootWorkerTransport.", "RootTaskSubmissionLedger.",
        )
        val offenders = kotlinFiles().filter { file ->
            file.parentFile?.path?.contains("rootworker") != true &&
                file.name !in allowedFiles &&
                protocolMarkers.any { marker -> file.readText().contains(marker) }
        }
        assertTrue(
            "协议类型越界引用：${offenders.map { it.path }}",
            offenders.isEmpty(),
        )
    }
}
