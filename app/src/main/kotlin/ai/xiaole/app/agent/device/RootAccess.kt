package ai.xiaole.app.agent.device

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import ai.xiaole.app.core.AndroidAgentLogger
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

internal enum class RootAccessStatus { UNKNOWN, UNAVAILABLE, NOT_GRANTED, GRANTED, DENIED, TIMED_OUT }

internal data class RootAccessState(
    val status: RootAccessStatus = RootAccessStatus.UNKNOWN,
    val suPresent: Boolean = false,
    val backend: RootBackend = RootBackend.UNKNOWN,
    val reasonCode: String = rootAccessReasonCode(status),
    val isChecking: Boolean = false,
) {
    val isGranted: Boolean get() = status == RootAccessStatus.GRANTED
}

internal fun rootAccessReasonCode(status: RootAccessStatus): String = when (status) {
    RootAccessStatus.UNKNOWN -> "ROOT_STATUS_UNKNOWN"
    RootAccessStatus.UNAVAILABLE -> "ROOT_UNAVAILABLE"
    RootAccessStatus.NOT_GRANTED -> "ROOT_NOT_GRANTED"
    RootAccessStatus.GRANTED -> "ROOT_GRANTED"
    RootAccessStatus.DENIED -> "ROOT_DENIED"
    RootAccessStatus.TIMED_OUT -> "ROOT_PROBE_TIMED_OUT"
}

/** Root 探测归 App 进程所有；读取能力不会执行 su 或弹出授权。 */
internal object RootAccess {
    private const val PREFERENCES = "xiaole_root_access"
    private const val AUTOMATIC_REQUEST_ATTEMPTED = "automatic_request_attempted"
    private const val LAST_GRANTED = "last_granted"
    private const val RETRY_COOLDOWN_MS = 5_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow(RootAccessState())
    val state: StateFlow<RootAccessState> = mutableState.asStateFlow()
    val isGranted: Boolean get() = mutableState.value.isGranted
    private var preferences: SharedPreferences? = null
    private var probeJob: Job? = null
    @Volatile
    private var lastAutoRetryAtElapsedMs: Long = 0L

    fun initialize(context: Context) {
        synchronized(this) {
            if (preferences != null) return
            preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        }
        refresh(context)
    }

    /** 首次发现 su 时请求一次；拒绝后只有显式 request 才会再次申请。 */
    fun refresh(context: Context): Job = startProbe(context, explicit = false)

    fun request(context: Context): Job = startProbe(context, explicit = true)

    /**
     * 工具或 Runtime 启动阶段等待探测完成；若此前已授过权（last_granted=true）但本次探测处于临时失败态
     * （例如重启后 KernelSU 临时 Root 尚未就绪或超时），在冷却时间后自动复检一次，避免整次进程周期失灵。
     */
    fun awaitOrRetryIfPreviouslyGranted(context: Context, maxWaitMs: Long = 3_000L) {
        if (isGranted) return
        val prefs = preferences ?: context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .also { preferences = it }
        val activeJob = synchronized(this) {
            val currentJob = probeJob?.takeIf { it.isActive }
            if (currentJob != null) {
                currentJob
            } else {
                val status = mutableState.value.status
                val wasGranted = prefs.getBoolean(LAST_GRANTED, false)
                val now = SystemClock.elapsedRealtime()
                if (shouldAutoRetryOnUse(status, wasGranted, now - lastAutoRetryAtElapsedMs)) {
                    lastAutoRetryAtElapsedMs = now
                    startProbe(context, explicit = false)
                } else {
                    null
                }
            }
        }
        if (activeJob != null) {
            runBlocking {
                withTimeoutOrNull(maxWaitMs.coerceAtLeast(200L)) {
                    activeJob.join()
                }
            }
        }
    }

    /** 仅由执行器确认 su 拒绝后调用；普通命令失败不代表授权被撤销。 */
    fun markDenied() {
        preferences?.edit()?.putBoolean(LAST_GRANTED, false)?.apply()
        mutableState.value = mutableState.value.copy(
            status = RootAccessStatus.DENIED,
            reasonCode = rootAccessReasonCode(RootAccessStatus.DENIED),
        )
    }

    private fun startProbe(context: Context, explicit: Boolean): Job = synchronized(this) {
        probeJob?.takeIf { it.isActive }?.let { return@synchronized it }
        val prefs = preferences ?: context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .also { preferences = it }
        val backend = detectRootBackend(context)
        mutableState.value = mutableState.value.copy(isChecking = true)
        scope.launch {
            try {
                val attempted = prefs.getBoolean(AUTOMATIC_REQUEST_ATTEMPTED, false)
                val wasGranted = prefs.getBoolean(LAST_GRANTED, false)
                val present = suExists()
                // 若此前已授过权（wasGranted=true），即使 KernelSU 隐藏 su 文件或 PATH 不可见，也允许尝试执行 su。
                if (!shouldProbeRoot(explicit, present, backend, wasGranted)) {
                    mutableState.value = RootAccessState(RootAccessStatus.UNAVAILABLE, backend = backend)
                    return@launch
                }
                if (!shouldRequestRoot(explicit, attempted, wasGranted)) {
                    mutableState.value = mutableState.value.copy(
                        status = if (mutableState.value.status == RootAccessStatus.UNKNOWN) {
                            RootAccessStatus.NOT_GRANTED
                        } else {
                            mutableState.value.status
                        },
                        suPresent = present,
                        backend = backend,
                        reasonCode = rootAccessReasonCode(
                            if (mutableState.value.status == RootAccessStatus.UNKNOWN) {
                                RootAccessStatus.NOT_GRANTED
                            } else {
                                mutableState.value.status
                            },
                        ),
                    )
                    return@launch
                }
                // 先记住尝试，进程在授权弹窗期间退出也不会在下次启动再次打扰用户。
                if (!prefs.edit().putBoolean(AUTOMATIC_REQUEST_ATTEMPTED, true).commit()) {
                    mutableState.value = RootAccessState(
                        RootAccessStatus.NOT_GRANTED,
                        suPresent = present,
                        backend = backend,
                    )
                    AndroidAgentLogger.warn("Root access probe outcome=preferences_unavailable")
                    return@launch
                }
                val result = runInterruptible {
                    var last: BoundedRootCommandExecutor.Result? = null
                    for (suCommand in rootSuCandidates(backend, present)) {
                        val attempt = BoundedRootCommandExecutor(
                            AndroidAgentLogger,
                            rootAvailable = { true },
                            suCommand = suCommand,
                        ).use {
                            it.execute("id -u", timeoutMillis = 30_000L, maxOutputBytes = 256)
                        }
                        last = attempt
                        // ROOT_UNAVAILABLE 表示该路径没有 su 二进制，换下一个候选；
                        // 其余结果（授予/拒绝/超时）说明 su 已到达，停止尝试以免重复弹授权框。
                        if (attempt.errorCode != "ROOT_UNAVAILABLE") break
                    }
                    last!!
                }
                val (status, nextLastGranted) = classifyRootProbeOutcome(
                    wasGranted = wasGranted,
                    result = result,
                )
                if (nextLastGranted != wasGranted) {
                    prefs.edit().putBoolean(LAST_GRANTED, nextLastGranted).apply()
                }
                if (status != RootAccessStatus.GRANTED) {
                    AndroidAgentLogger.warn(
                        "Root access probe outcome=${status.name.lowercase()} " +
                            "suPresent=$present exit=${result.exitCode} err=${result.errorCode.ifBlank { "none" }}",
                    )
                }
                mutableState.value = RootAccessState(
                    status = status,
                    suPresent = present || status == RootAccessStatus.GRANTED,
                    backend = backend,
                    reasonCode = rootAccessReasonCode(status),
                )
            } finally {
                mutableState.value = mutableState.value.copy(isChecking = false)
            }
        }.also { probeJob = it }
}

private fun detectRootBackend(context: Context): RootBackend {
    val packages = setOf(
        "com.topjohnwu.magisk",
        "me.weishu.kernelsu",
        "me.bmax.apatch",
        "com.resukisu.resukisu",
    )
    val installed = packages.filterTo(mutableSetOf()) { packageName ->
        runCatching {
            context.packageManager.getPackageInfo(
                packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0),
            )
        }.isSuccess
    }
    return rootBackendFromPackages(installed)
}

private fun suExists(): Boolean = System.getenv("PATH").orEmpty()
        .split(File.pathSeparatorChar)
        .filter(String::isNotBlank)
        .any { path -> File(path, "su").let { it.isFile && it.canExecute() } }
}

internal fun shouldRequestRoot(explicit: Boolean, attempted: Boolean, wasGranted: Boolean): Boolean =
    explicit || !attempted || wasGranted

internal fun shouldProbeRoot(
    explicit: Boolean,
    suPresent: Boolean,
    backend: RootBackend,
    wasGranted: Boolean,
): Boolean = explicit || suPresent || backend != RootBackend.UNKNOWN || wasGranted

/**
 * 探测用 su 候选路径：PATH 上的 su 优先，其次是探测到的管理器已知路径，
 * 最后是通用回退。解决"管理器已知但 su 不在 PATH"（如 BakaSU 形态）时
 * 裸 `ProcessBuilder("su")` 必然失败的窄缺口。
 */
internal fun rootSuCandidates(
    backend: RootBackend,
    pathSuPresent: Boolean,
): List<String> {
    val candidates = mutableListOf<String>()
    if (pathSuPresent) candidates += "su"
    when (backend) {
        RootBackend.KERNELSU, RootBackend.BAKASU -> candidates += "/data/adb/ksu/bin/su"
        RootBackend.APATCH -> candidates += "/data/adb/ap/bin/su"
        RootBackend.MAGISK, RootBackend.UNKNOWN -> Unit
    }
    candidates += listOf("/system/bin/su", "/system/xbin/su", "/sbin/su")
    return candidates
}

internal fun shouldAutoRetryOnUse(
    status: RootAccessStatus,
    wasGranted: Boolean,
    elapsedSinceLastRetryMs: Long,
    cooldownMs: Long = 5_000L,
): Boolean = wasGranted &&
    status != RootAccessStatus.GRANTED &&
    status != RootAccessStatus.DENIED &&
    elapsedSinceLastRetryMs >= cooldownMs

internal fun classifyRootProbeOutcome(
    wasGranted: Boolean,
    result: BoundedRootCommandExecutor.Result,
): Pair<RootAccessStatus, Boolean> {
    val granted = result.ok && result.stdout.trim() == "0"
    if (granted) return RootAccessStatus.GRANTED to true
    val status = when {
        result.errorCode == "ROOT_UNAVAILABLE" -> RootAccessStatus.UNAVAILABLE
        result.timedOut -> RootAccessStatus.TIMED_OUT
        result.errorCode == "ROOT_INPUT_FAILED" || result.errorCode == "ROOT_OUTPUT_FAILED" -> RootAccessStatus.UNAVAILABLE
        else -> RootAccessStatus.DENIED
    }
    // 临时不可用或超时不擦除历史授权，仅在确认被拒绝时清除 last_granted。
    val keepLastGranted = wasGranted && status != RootAccessStatus.DENIED
    return status to keepLastGranted
}
