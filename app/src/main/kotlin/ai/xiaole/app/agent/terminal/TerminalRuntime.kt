package ai.xiaole.app.agent.terminal

import android.content.Context
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.agent.device.RootAccess
import ai.xiaole.app.agent.runtime.AgentExecutionService
import java.io.File
import ai.xiaole.app.agent.terminal.linux.LinuxEnvironmentPaths
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallCoordinator
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallRecordStore
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallCompletion
import ai.xiaole.app.agent.terminal.linux.EnvironmentCapabilityStore
import ai.xiaole.app.agent.terminal.linux.EnvironmentDoctor
import ai.xiaole.app.agent.terminal.linux.ManagedComponentActivation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

internal enum class LinuxExecutionBackend(val wireName: String) {
    CHROOT("chroot"),
    PROOT("proot"),
}

/** App 进程的终端运行条件；读取能力不会触发 su 授权。 */
internal object TerminalRuntime {
    const val ROOT_WORKSPACE_PATH = "/data/local/tmp/xiaole"
    const val LINUX_WORKSPACE_PATH = "/workspace"

    @Volatile private var appContext: Context? = null
    private var backgroundJobs: BackgroundTerminalJobs? = null
    private var applicationScope: CoroutineScope? = null
    private var environmentInstallCoordinator: EnvironmentInstallCoordinator? = null

    @Synchronized
    fun backgroundJobs(context: Context): BackgroundTerminalJobs {
        val app = context.applicationContext
        return backgroundJobs ?: BackgroundTerminalJobs(
            supervisor = DetachedTaskSupervisor(AndroidAgentLogger, DetachedTaskSupervisor.defaultRecordsFile(app)),
            logger = AndroidAgentLogger,
            acquireLease = { onStop -> AgentExecutionService.acquire(app, "terminal-background-commands", onStop = onStop) },
            releaseLease = { AgentExecutionService.release("terminal-background-commands") },
            onCompleted = { BackgroundCommandNotification.show(app, it) },
            completionNotificationsEnabled = { app.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled() },
        ).also { backgroundJobs = it }
    }

    @Synchronized
    fun environmentInstalls(context: Context): EnvironmentInstallCoordinator {
        val app = context.applicationContext
        return environmentInstallCoordinator ?: EnvironmentInstallCoordinator(
            store = EnvironmentInstallRecordStore(File(app.filesDir, "environment-install/tasks.json")),
            applicationScope = requireNotNull(applicationScope) { "TerminalRuntime has not been initialized" },
            acquireLease = { id, label, onStop ->
                AgentExecutionService.acquire(app, id, label = label, onStop = onStop)
            },
            releaseLease = AgentExecutionService::release,
            recoverActivation = { request ->
                val stateStore = EnvironmentCapabilityStore(File(app.filesDir, "environment-state"))
                val frozen = request.key
                val currentKey = stateStore.resolveKey(frozen.distribution, frozen.backend, frozen.rootfsPath)
                val activationComponent = when (request.componentId) {
                    EnvironmentDoctor.PYTHON -> "uv"
                    EnvironmentDoctor.NODE -> "node"
                    EnvironmentDoctor.APK_ANALYSIS -> "apk-analysis"
                    else -> null
                }
                when {
                    currentKey != frozen -> EnvironmentInstallCompletion(false, "Environment identity changed; recovery was not applied", "ENVIRONMENT_IDENTITY_CHANGED")
                    frozen.backend == LinuxExecutionBackend.CHROOT && !rootAvailable -> EnvironmentInstallCompletion(false, "Root access is unavailable for activation recovery", EnvironmentDoctor.ROOT_UNAVAILABLE)
                    activationComponent == null -> EnvironmentInstallCompletion(false, "Installation was interrupted; no managed activation to recover", EnvironmentInstallCoordinator.PROCESS_INTERRUPTED)
                    else -> {
                        val result = ManagedComponentActivation.forContext(app).recover(frozen, activationComponent)
                        stateStore.invalidate(frozen, request.componentId, "ACTIVATION_RECOVERED_CHECK_REQUIRED")
                        EnvironmentInstallCompletion(result.success, "Activation recovery finished; check the component before use", result.reasonCode ?: "ACTIVATION_RECOVERED_CHECK_REQUIRED")
                    }
                }
            },
        ).also { environmentInstallCoordinator = it }
    }

    fun acquireUserTask(id: String, onStop: () -> Unit): Boolean =
        appContext?.let { AgentExecutionService.acquire(it, id, onStop = onStop) } ?: true

    fun releaseUserTask(id: String) {
        if (appContext != null) AgentExecutionService.release(id)
    }

    fun initialize(context: Context, scope: CoroutineScope? = null) {
        appContext = context.applicationContext
        applicationScope = scope ?: applicationScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
        File(userWorkspacePath).mkdirs()
    }

    val rootAvailable: Boolean get() = RootAccess.isGranted
    val publicStorageGranted: Boolean get() = appContext != null && android.os.Environment.isExternalStorageManager()
    val nativeLibraryDir: File? get() = appContext?.applicationInfo?.nativeLibraryDir?.let(::File)
    val userWorkspacePath: String get() = appContext?.let {
        TerminalPrivateStorage.workspace(it.filesDir).absolutePath
    } ?: File(System.getProperty("java.io.tmpdir"), "xiaole-terminal-workspace").absolutePath
    val temporaryDirectory: File get() = appContext?.let { File(it.cacheDir, "terminal/proot") }
        ?: File(System.getProperty("java.io.tmpdir"), "xiaole-proot")

    fun defaultIdentity(environment: TerminalEnvironment, rootfsPath: String? = null): String = when {
        environment.isLinux -> if (LinuxEnvironmentPaths.backendOf(rootfsPath) == LinuxExecutionBackend.PROOT) "user" else "root"
        rootAvailable -> "root"
        else -> "user"
    }

    fun workspace(identity: String): String =
        if (identity == "root") ROOT_WORKSPACE_PATH else userWorkspacePath

    fun nativeExecutable(name: String): File? = nativeLibraryDir?.let { File(it, name) }
        ?.takeIf { it.isFile && it.canExecute() }
}
