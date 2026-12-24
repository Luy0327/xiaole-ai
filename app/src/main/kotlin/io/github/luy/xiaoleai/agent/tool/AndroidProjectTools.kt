package io.github.luy.xiaoleai.agent.tool

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import androidx.core.content.IntentCompat
import io.github.luy.xiaoleai.agent.terminal.LinuxExecutionBackend
import io.github.luy.xiaoleai.agent.terminal.RootShellTerminalController
import io.github.luy.xiaoleai.agent.terminal.TerminalExecutionContext
import io.github.luy.xiaoleai.agent.terminal.TerminalRuntime
import io.github.luy.xiaoleai.agent.terminal.linux.AndroidSdk
import io.github.luy.xiaoleai.agent.terminal.linux.LinuxPackageProfiles
import io.github.luy.xiaoleai.agent.terminal.linux.linuxPackageProfileReady
import io.github.luy.xiaoleai.core.MapleBrand
import io.github.luy.xiaoleai.ui.state.DependencyInstallStore
import io.github.luy.xiaoleai.ui.state.DependencyTarget
import io.github.luy.xiaoleai.ui.state.DependencyTargetId
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * `android_build` 工具：检查手机内 Android 构建工具链、按需安装、后台执行 Gradle、定位 APK 与提交系统安装。
 * 安装依赖走 App 级 [DependencyInstallStore] 队列，界面上的安装入口与工具调用共用同一份状态与日志。
 */
internal class AndroidProjectTools(
    private val context: Context,
    private val terminalController: RootShellTerminalController,
    private val executionContext: TerminalExecutionContext,
) {
    fun execute(args: JSONObject): String = when (val action = args.optString("action").lowercase()) {
        "status" -> status(args)
        "prepare" -> prepare()
        "build" -> build(args)
        "sdk" -> sdk(args)
        "apks" -> apks(args)
        "install" -> install(args)
        else -> errorResult("INVALID_ARGUMENT", "android_build action 仅支持 status/prepare/build/sdk/apks/install，收到：$action")
    }

    private fun rootfsFile(): File? = executionContext.linuxRootfsPath?.let(::File)

    private fun toolchainReady(): Boolean {
        val rootfs = rootfsFile() ?: return false
        return executionContext.linuxReady &&
            linuxPackageProfileReady(rootfs, LinuxPackageProfiles.ANDROID_SDK) &&
            AndroidSdk.installed(rootfs) &&
            AndroidSdk.javaPresent(rootfs)
    }

    private fun publicStorageMounted(): Boolean =
        executionContext.linuxBackend == LinuxExecutionBackend.CHROOT || TerminalRuntime.publicStorageGranted

    private fun status(args: JSONObject): String {
        val rootfs = rootfsFile()
        val result = JSONObject()
            .put("ok", true)
            .put("tool", "android_build")
            .put("action", "status")
            .put("distribution", executionContext.linuxEnvironment.linuxDistribution?.wireName ?: JSONObject.NULL)
            .put("backend", executionContext.linuxBackend.wireName)
            .put("environment_ready", executionContext.linuxReady)
            .put("common_tools_ready", executionContext.linuxCommonToolsReady)
            .put("toolchain_ready", toolchainReady())
            .put("android_home", AndroidSdk.ROOT)
            .put("platform", AndroidSdk.PLATFORM)
            .put("build_tools", AndroidSdk.BUILD_TOOLS)
            .put("gradle_version", AndroidSdk.GRADLE_VERSION)
        if (rootfs != null && executionContext.linuxReady) {
            result.put("profile_ready", linuxPackageProfileReady(rootfs, LinuxPackageProfiles.ANDROID_SDK))
            result.put("missing_components", JSONArray(AndroidSdk.missingComponents(rootfs)))
            result.put("java_present", AndroidSdk.javaPresent(rootfs))
            result.put("gradle_present", AndroidSdk.gradlePresent(rootfs))
            result.put("installed_platforms", JSONArray(AndroidSdk.installedPlatforms(rootfs)))
            result.put("installed_build_tools", JSONArray(AndroidSdk.installedBuildTools(rootfs)))
        }
        projectArg(args)?.let { project ->
            val linuxPath = AndroidSdk.linuxProjectPath(
                project.path,
                executionContext.linuxHostWorkspacePath,
                publicStorageMounted(),
            )
            result.put(
                "project",
                JSONObject()
                    .put("path", project.path)
                    .put("exists", project.directory.isDirectory)
                    .put("gradlew", File(project.directory, "gradlew").isFile)
                    .put("linux_path", linuxPath ?: JSONObject.NULL)
                    .put("linux_path_error", if (linuxPath == null) OUTSIDE_LINUX_MESSAGE else JSONObject.NULL),
            )
        }
        return result.toString()
    }

    private fun prepare(): String {
        val distribution = executionContext.linuxEnvironment.linuxDistribution
            ?: return errorResult("ENVIRONMENT_NOT_READY", "尚未选择 Linux 发行版，请先在 Linux 环境页完成配置")
        if (!DependencyTarget.ANDROID_SDK.availableOn(distribution)) {
            return errorResult("UNSUPPORTED", "Android SDK 只支持 Debian 发行版；请在 Linux 环境页切换为 Debian 后再安装")
        }
        if (!executionContext.linuxReady) {
            return errorResult("ENVIRONMENT_NOT_READY", "Linux 基础环境尚未就绪，请先安装基础环境与基础工具")
        }
        return try {
            runBlocking {
                DependencyInstallStore.get(context)
                    .prepareAndAwait(DependencyTargetId(distribution, DependencyTarget.ANDROID_SDK))
            }
            val ready = toolchainReady()
            JSONObject()
                .put("ok", ready)
                .put("tool", "android_build")
                .put("action", "prepare")
                .put("installed", ready)
                .put("android_home", AndroidSdk.ROOT)
                .put("message", if (ready) "Android 构建工具链已就绪" else "安装流程结束但工具链检查未通过，请用 status 查看缺失组件")
                .toString()
        } catch (failure: Exception) {
            errorResult("INSTALL_FAILED", failure.message ?: failure.javaClass.simpleName)
        }
    }

    private fun build(args: JSONObject): String {
        if (!toolchainReady()) {
            return errorResult("TOOLCHAIN_NOT_READY", "Android 构建工具链未就绪：先调用 android_build action=prepare 安装，再用 status 确认")
        }
        val project = projectArg(args)
            ?: return errorResult("INVALID_ARGUMENT", "build 需要 project 参数（项目根目录）")
        val directory = project.directory
        if (!directory.isDirectory) return errorResult("PROJECT_NOT_FOUND", "项目目录不存在：${project.path}")
        val hasWrapper = File(directory, "gradlew").isFile
        val rootfs = rootfsFile()
        val requestWrapper = args.optBoolean("use_wrapper", true)
        val useWrapper = requestWrapper && hasWrapper
        if (!useWrapper && (rootfs == null || !AndroidSdk.gradlePresent(rootfs))) {
            return errorResult(
                "GRADLE_MISSING",
                if (hasWrapper && !requestWrapper) {
                    "工具链里没有可用的随装 Gradle：先调用 android_build action=prepare 修复工具链"
                } else {
                    "项目缺少 gradlew，工具链里也没有可用的随装 Gradle：先调用 android_build action=prepare 修复工具链"
                },
            )
        }
        val linuxPath = AndroidSdk.linuxProjectPath(
            project.path,
            executionContext.linuxHostWorkspacePath,
            publicStorageMounted(),
        ) ?: return errorResult("PROJECT_OUTSIDE_LINUX", OUTSIDE_LINUX_MESSAGE)
        val task = AndroidSdk.gradleTask(args.optString("task", "assembleDebug").ifBlank { "assembleDebug" })
            ?: return errorResult("INVALID_ARGUMENT", "task 只能包含字母、数字和 _:.-")
        val extraArgs = AndroidSdk.gradleArgs(args.optString("gradle_args"))
            ?: return errorResult("INVALID_ARGUMENT", "gradle_args 含无效参数或过长参数")
        val timeoutMs = args.optLong("timeout_ms", 1_800_000).coerceIn(60_000, 3_600_000)
        val command = AndroidSdk.buildCommand(linuxPath, task, extraArgs, useWrapper)
        val started = JSONObject(
            terminalController.executeTool(
                "terminal_job",
                JSONObject()
                    .put("action", "start")
                    .put("command", command)
                    .put("environment", "linux")
                    .put("cwd", linuxPath)
                    .put("description", "Gradle $task")
                    .put("timeout_ms", timeoutMs),
            ),
        )
        if (!started.optBoolean("ok", false)) return started.toString()
        return started
            .put("tool", "android_build")
            .put("action", "build")
            .put("project", project.path)
            .put("linux_path", linuxPath)
            .put("task", task)
            .put("used_wrapper", useWrapper)
            .put("note", "构建在后台运行；用 terminal_job action=read 查看日志、action=wait 等待结果，完成后用 android_build action=apks 定位 APK")
            .toString()
    }

    private fun sdk(args: JSONObject): String {
        if (!executionContext.linuxReady) {
            return errorResult("ENVIRONMENT_NOT_READY", "Linux 基础环境尚未就绪，请先安装基础环境与基础工具")
        }
        val rootfs = rootfsFile()
        if (rootfs == null || !AndroidSdk.installed(rootfs)) {
            return errorResult("TOOLCHAIN_NOT_READY", "Android SDK 尚未安装：先调用 android_build action=prepare")
        }
        val packages = AndroidSdk.sdkPackages(args.optString("packages"))
            ?: return errorResult(
                "INVALID_ARGUMENT",
                "packages 需要一个或多个 sdkmanager 包名（空格分隔），例如 platforms;android-37.2 build-tools;37.0.0",
            )
        val timeoutMs = args.optLong("timeout_ms", 1_800_000).coerceIn(60_000, 3_600_000)
        val started = JSONObject(
            terminalController.executeTool(
                "terminal_job",
                JSONObject()
                    .put("action", "start")
                    .put("command", AndroidSdk.sdkInstallCommand(packages))
                    .put("environment", "linux")
                    .put("description", "sdkmanager ${packages.joinToString(" ")}")
                    .put("timeout_ms", timeoutMs),
            ),
        )
        if (!started.optBoolean("ok", false)) return started.toString()
        return started
            .put("tool", "android_build")
            .put("action", "sdk")
            .put("packages", JSONArray(packages))
            .put("note", "SDK 组件安装在后台运行；用 terminal_job action=read/wait 查看结果，完成后用 android_build action=status 核对已装组件")
            .toString()
    }

    private fun apks(args: JSONObject): String {
        val project = projectArg(args)
            ?: return errorResult("INVALID_ARGUMENT", "apks 需要 project 参数（项目根目录）")
        if (!project.directory.isDirectory) return errorResult("PROJECT_NOT_FOUND", "项目目录不存在：${project.path}")
        val list = AndroidSdk.findApks(project.directory)
        val items = JSONArray()
        list.forEach { apk ->
            items.put(
                JSONObject()
                    .put("path", apk.path)
                    .put("bytes", apk.bytes)
                    .put("modified_at", apk.modifiedAt),
            )
        }
        return JSONObject()
            .put("ok", true)
            .put("tool", "android_build")
            .put("action", "apks")
            .put("project", project.path)
            .put("count", items.length())
            .put("apks", items)
            .toString()
    }

    private fun install(args: JSONObject): String {
        val explicit = args.optString("apk").takeIf { it.isNotBlank() }?.let(::resolveAndroidPath)
        val apkFile = explicit ?: projectArg(args)?.let { project ->
            AndroidSdk.findApks(project.directory).firstOrNull()?.let { apk -> File(apk.path) }
        } ?: return errorResult("INVALID_ARGUMENT", "install 需要 apk 参数，或提供 project 以便取最新构建产物")
        if (!apkFile.isFile) return errorResult("APK_NOT_FOUND", "APK 文件不存在：${apkFile.path}")
        if (!context.packageManager.canRequestPackageInstalls()) {
            return errorResult(
                "INSTALL_PERMISSION_REQUIRED",
                "系统设置未允许 ${MapleBrand.APP_NAME} 安装应用：请在「安装未知应用」中允许本应用后再试",
            )
        }
        return try {
            submitInstallSession(apkFile)
        } catch (failure: Exception) {
            errorResult("INSTALL_FAILED", failure.message ?: failure.javaClass.simpleName)
        }
    }

    /** 通过 PackageInstaller 会话提交安装，拿到系统确认页并打开；结果由系统界面展示。 */
    private fun submitInstallSession(apk: File): String {
        val installer = context.packageManager.packageInstaller
        val size = apk.length()
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(size)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        val sessionId = installer.createSession(params)
        val action = "${context.packageName}.ANDROID_BUILD_INSTALL.$sessionId"
        val latch = CountDownLatch(1)
        val confirmation = java.util.concurrent.atomic.AtomicReference<Intent?>(null)
        val statusMessage = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                statusMessage.set(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.trim()?.takeIf { it.isNotEmpty() })
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    confirmation.set(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java))
                }
                latch.countDown()
            }
        }
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite(PACKAGE_ENTRY, 0, size).use { output ->
                    apk.inputStream().use { input -> input.copyTo(output) }
                    session.fsync(output)
                }
                val callback = android.app.PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    Intent(action).setPackage(context.packageName),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE,
                )
                session.commit(callback.intentSender)
            }
            latch.await(5, TimeUnit.SECONDS)
            val confirm = confirmation.get()
            if (confirm != null) {
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return JSONObject()
                    .put("ok", true)
                    .put("tool", "android_build")
                    .put("action", "install")
                    .put("apk", apk.absolutePath)
                    .put("awaiting_user_confirmation", true)
                    .put("message", "已把安装包交给系统安装确认页，等待用户在系统界面确认")
                    .toString()
            }
            return errorResult(
                "INSTALL_FAILED",
                statusMessage.get() ?: "系统没有打开安装确认页，安装未继续",
            )
        } catch (failure: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw failure
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    private data class ProjectArgument(val path: String, val directory: File, val message: String?)

    private fun projectArg(args: JSONObject): ProjectArgument? {
        val raw = args.optString("project").takeIf { it.isNotBlank() } ?: return null
        val file = resolveAndroidPath(raw)
        return ProjectArgument(file.absolutePath, file, null)
    }

    private fun resolveAndroidPath(path: String): File {
        val candidate = File(path)
        return if (candidate.isAbsolute) candidate else File(executionContext.androidWorkspacePath, path)
    }

    private fun errorResult(code: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("tool", "android_build")
            .put("code", code)
            .put("message", message)
            .toString()

    private companion object {
        const val PACKAGE_ENTRY = "base.apk"
        const val OUTSIDE_LINUX_MESSAGE = "项目不在 Linux 可访问的目录：请把它放在工作区或已挂载的共享存储里"
    }
}
