package io.github.luy.xiaoleai.agent.root

import android.content.Context
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.device.BoundedRootCommandExecutor
import io.github.luy.xiaoleai.agent.device.RootAccess
import io.github.luy.xiaoleai.agent.device.RootAccessStatus
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.data.library.ManagedGroup
import io.github.luy.xiaoleai.data.library.ManagedGroupStore
import io.github.luy.xiaoleai.ui.state.ManagedGroupsController
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import io.github.luy.xiaoleai.data.library.LibraryJson
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/** 模块页里的一项：来源可以是社区目录条目，也可以是手机上已装但不在目录里的模块。 */
internal data class RootModuleEntry(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val state: RootModule.ModuleState,
    val communityId: String? = null,
) {
    val installed: Boolean get() = state != RootModule.ModuleState.NONE
    val enabled: Boolean get() = state == RootModule.ModuleState.ENABLED ||
        state == RootModule.ModuleState.PENDING_UPDATE
}

internal enum class RootModulePhase {
    /** 正在探测 Root 与模块目录。 */
    CHECKING,

    /** 没有 Root 授权。 */
    ROOT_REQUIRED,

    /** 没有找到 Magisk、KernelSuite 或 APatch。 */
    NO_MANAGER,

    /** 可以安装、启停与卸载。 */
    READY,

    /** 正在安装 ZIP。 */
    INSTALLING,

    /** 正在启停或卸载。 */
    APPLYING,

    /** 操作失败；[RootModuleState.reason] 是真实原因。 */
    FAILED,
}

internal data class RootModuleState(
    val phase: RootModulePhase = RootModulePhase.CHECKING,
    val manager: RootManagerInfo? = null,
    val modules: List<RootModuleEntry> = emptyList(),
    val rootStatus: RootAccessStatus? = null,
    val busyModuleId: String? = null,
    val reason: String = "",
    val log: String = "",
    /** 安全模式已开启；[safeDisabledIds] 是本次被安全模式停用的模块，关闭时只恢复这些。 */
    val safeMode: Boolean = false,
    val safeDisabledIds: Set<String> = emptySet(),
    /** 安全模式开启后，关闭时只恢复本次被它停用的模块。 */
) {
    val busy: Boolean get() = phase == RootModulePhase.CHECKING ||
        phase == RootModulePhase.INSTALLING ||
        phase == RootModulePhase.APPLYING

    val canInstall: Boolean get() = !busy && phase == RootModulePhase.READY && manager != null
}

/**
 * Root 模块的 App 级状态：探测、安装 ZIP、启停与卸载。
 *
 * 安装与卸载由应用作用域持有，离开页面不中断；所有 Root 命令经 [BoundedRootCommandExecutor]。
 */
internal object RootModuleStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var operation: Job? = null
    private var refresh: Job? = null
    private val mutableState = MutableStateFlow(RootModuleState())
    val state: StateFlow<RootModuleState> = mutableState.asStateFlow()

    private const val PROBE_TIMEOUT_MS = 15_000L
    private const val INSTALL_TIMEOUT_MS = 10 * 60_000L
    private const val APPLY_TIMEOUT_MS = 30_000L
    private const val LOG_TAIL = 8_000

    /** 模块分组：独立于已装列表保存在文件里；[context] 只在首次调用时用于定位应用目录。 */
    private val groupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var groupsController: ManagedGroupsController? = null
    val groups: List<ManagedGroup> get() = groupsController?.groups.orEmpty()
    val groupsBusy: Boolean get() = groupsController?.busy == true
    val groupsNotice: String? get() = groupsController?.notice?.message

    private fun groups(context: Context): ManagedGroupsController =
        groupsController ?: ManagedGroupsController(ManagedGroupStore.modules(context.applicationContext), groupScope)
            .also { groupsController = it }

    fun loadGroups(context: Context) {
        groups(context).load(mutableState.value.modules.mapTo(mutableSetOf()) { it.id })
    }

    fun createGroup(context: Context, name: String): Int? = groups(context).createGroup(name)

    fun moveModuleToGroup(context: Context, moduleId: String, groupId: String) {
        groups(context).assign(moduleId, groupId)
    }

    fun moveModuleGroup(context: Context, groupId: String, offset: Int) {
        groups(context).moveGroup(groupId, offset)
    }

    fun dismissGroupNotice(context: Context) { groups(context).dismissNotice() }

    @Serializable
    private data class SafeModeRecord(
        val enabled: Boolean = false,
        val disabledIds: List<String> = emptyList(),
    )

    private val safeModeSerializer = SafeModeRecord.serializer()

    private fun safeModeFile(context: Context): File = File(context.applicationContext.filesDir, "root-safe-mode.json")

    private fun readSafeMode(context: Context): SafeModeRecord = runCatching {
        val file = safeModeFile(context)
        if (!file.isFile) SafeModeRecord() else LibraryJson.decodeFromString(safeModeSerializer, file.readText())
    }.getOrElse { SafeModeRecord() }

    private fun writeSafeMode(context: Context, record: SafeModeRecord): String? = runCatching {
        val file = safeModeFile(context)
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(LibraryJson.encodeToString(safeModeSerializer, record))
        check(temp.renameTo(file) || (file.delete() && temp.renameTo(file))) { "rename failed" }
    }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }

    /** 读取真实状态；[showProgress] 为 true 时先显示检查中（用户主动重试）。 */
    fun refresh(context: Context, showProgress: Boolean = false) {
        val appContext = context.applicationContext
        synchronized(lock) {
            if (operation?.isActive == true) return
            if (refresh?.isActive == true) return
            refresh = scope.launch {
                if (showProgress) {
                    mutableState.update { it.copy(phase = RootModulePhase.CHECKING, reason = "") }
                }
                val next = inspect(appContext)
                val safe = readSafeMode(appContext)
                mutableState.update {
                    next.copy(
                        safeMode = safe.enabled,
                        safeDisabledIds = safe.disabledIds.toSet(),
                    )
                }
                groups(appContext).load(next.modules.mapTo(mutableSetOf()) { it.id })
            }
        }
    }

    /**
     * 安装一个本地模块 ZIP；成功后刷新列表。
     *
     * [zip] 由本方法接管：无论成功、失败还是排不进队列，都会删除它，
     * 调用方在调用后不要再读取或删除这个文件。
     */
    fun install(context: Context, zip: File) {
        val appContext = context.applicationContext
        val launched = launchOperation {
            try {
                val current = mutableState.value
                val manager = current.manager ?: run {
                    val refreshed = inspect(appContext)
                    mutableState.update { refreshed }
                    groups(appContext).load(refreshed.modules.mapTo(mutableSetOf()) { it.id })
                    refreshed.manager
                }
                if (manager == null) {
                    mutableState.update {
                        it.copy(
                            phase = if (RootAccess.state.value.isGranted) RootModulePhase.NO_MANAGER else RootModulePhase.ROOT_REQUIRED,
                            reason = appContext.getString(
                                if (RootAccess.state.value.isGranted) {
                                    R.string.maple_module_no_manager
                                } else {
                                    R.string.maple_system_reason_root_denied
                                },
                            ),
                        )
                    }
                    return@launchOperation
                }
                mutableState.update {
                    it.copy(phase = RootModulePhase.INSTALLING, reason = "", log = "", busyModuleId = null)
                }
                val result = runInterruptible {
                    rootExecute(RootModule.installCommand(manager, zip.absolutePath), INSTALL_TIMEOUT_MS, input = null)
                }
                val log = (result.stdout + "\n" + result.stderr).trim().takeLast(LOG_TAIL)
                if (!result.ok) {
                    mutableState.update {
                        it.copy(phase = RootModulePhase.FAILED, reason = describeRootFailure(appContext, result), log = log)
                    }
                    return@launchOperation
                }
                val next = inspect(appContext).copy(log = log)
                mutableState.update { next }
                groups(appContext).load(next.modules.mapTo(mutableSetOf()) { it.id })
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.update {
                    it.copy(
                        phase = RootModulePhase.FAILED,
                        busyModuleId = null,
                        reason = failure.message?.takeIf(String::isNotBlank)
                            ?: failure.javaClass.simpleName,
                    )
                }
            } finally {
                zip.delete()
            }
        }
        if (!launched) {
            zip.delete()
            mutableState.update {
                it.copy(reason = appContext.getString(R.string.maple_module_install_busy))
            }
        }
    }

    /** 启用或停用一个已安装模块；[reboot] 标记是否需要重启后生效。 */
    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val appContext = context.applicationContext
        launchOperation {
            mutableState.update { it.copy(phase = RootModulePhase.APPLYING, busyModuleId = id, reason = "", log = "") }
            val result = runInterruptible { rootExecute(RootModule.setEnabledScript(id, enabled), APPLY_TIMEOUT_MS) }
            val log = (result.stdout + "\n" + result.stderr).trim().takeLast(LOG_TAIL)
            if (!result.ok) {
                mutableState.update {
                    it.copy(phase = RootModulePhase.FAILED, busyModuleId = null, reason = describeRootFailure(appContext, result), log = log)
                }
                return@launchOperation
            }
            val next = inspect(appContext).copy(log = log)
            mutableState.update { next }
            groups(appContext).load(next.modules.mapTo(mutableSetOf()) { it.id })
        }
    }

    /** 卸载：打 remove 标记，重启后由管理器清理。 */
    fun remove(context: Context, id: String) {
        val appContext = context.applicationContext
        launchOperation {
            mutableState.update { it.copy(phase = RootModulePhase.APPLYING, busyModuleId = id, reason = "", log = "") }
            val result = runInterruptible { rootExecute(RootModule.removeScript(id), APPLY_TIMEOUT_MS) }
            val log = (result.stdout + "\n" + result.stderr).trim().takeLast(LOG_TAIL)
            if (!result.ok) {
                mutableState.update {
                    it.copy(phase = RootModulePhase.FAILED, busyModuleId = null, reason = describeRootFailure(appContext, result), log = log)
                }
                return@launchOperation
            }
            val next = inspect(appContext).copy(log = log)
            mutableState.update { next }
            groups(appContext).load(next.modules.mapTo(mutableSetOf()) { it.id })
        }
    }

    /**
     * 安全模式：开启时停用所有当前启用的模块，并记下本次停用的 id；关闭时只恢复这些 id。
     * 用户原本就停用的模块不会被误恢复。
     */
    fun setSafeMode(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        val launched = launchOperation {
            mutableState.update { it.copy(phase = RootModulePhase.APPLYING, busyModuleId = null, reason = "", log = "") }
            val before = readSafeMode(appContext)
            val current = mutableState.value
            var log = ""
            if (enabled) {
                val ids = current.modules.filter { it.enabled }.map { it.id }
                val result = runInterruptible {
                    rootExecute(RootModule.disableAllScript(ids), APPLY_TIMEOUT_MS)
                }
                log = (result.stdout + "\n" + result.stderr).trim().takeLast(LOG_TAIL)
                if (!result.ok) {
                    mutableState.update {
                        it.copy(phase = RootModulePhase.FAILED, reason = describeRootFailure(appContext, result), log = log)
                    }
                    return@launchOperation
                }
                val disabled = result.stdout.lineSequence().map(String::trim).filter { it.isNotBlank() }.toSet()
                val writeFailure = writeSafeMode(appContext, SafeModeRecord(enabled = true, disabledIds = disabled.toList()))
                if (writeFailure != null) {
                    mutableState.update {
                        it.copy(phase = RootModulePhase.FAILED, reason = writeFailure, log = log)
                    }
                    return@launchOperation
                }
            } else {
                val ids = before.disabledIds.filter { id -> current.modules.any { it.id == id } }
                for (id in ids) {
                    val result = runInterruptible { rootExecute(RootModule.setEnabledScript(id, true), APPLY_TIMEOUT_MS) }
                    log = (result.stdout + "\n" + result.stderr).trim().takeLast(LOG_TAIL)
                    if (!result.ok) {
                        mutableState.update {
                            it.copy(phase = RootModulePhase.FAILED, reason = describeRootFailure(appContext, result), log = log)
                        }
                        return@launchOperation
                    }
                }
                val writeFailure = writeSafeMode(appContext, SafeModeRecord())
                if (writeFailure != null) {
                    mutableState.update { it.copy(phase = RootModulePhase.FAILED, reason = writeFailure, log = log) }
                    return@launchOperation
                }
            }
            val next = inspect(appContext).copy(log = log)
            val safe = readSafeMode(appContext)
            mutableState.update {
                next.copy(
                    safeMode = safe.enabled,
                    safeDisabledIds = safe.disabledIds.toSet(),
                )
            }
            groups(appContext).load(next.modules.mapTo(mutableSetOf()) { it.id })
        }
        if (!launched) {
            mutableState.update {
                it.copy(reason = appContext.getString(R.string.maple_module_safe_mode_busy))
            }
        }
    }

    fun clearNotice() {
        mutableState.update { it.copy(reason = "") }
    }

    /** 立即重启设备；返回 null 表示命令已发出，否则是失败原因。 */
    suspend fun reboot(context: Context): String? {
        val result = runInterruptible(Dispatchers.IO) { rootExecute(SystemizerModule.REBOOT_COMMAND, APPLY_TIMEOUT_MS) }
        return if (result.ok) null else describeRootFailure(context.applicationContext, result)
    }

    /** 返回是否真正排进了操作队列；已有操作在跑时返回 false，调用方需要自行处理输入。 */
    private fun launchOperation(block: suspend CoroutineScope.() -> Unit): Boolean {
        synchronized(lock) {
            if (operation?.isActive == true) return false
            val pending = refresh
            operation = scope.launch {
                pending?.join()
                block()
            }
            return true
        }
    }

    /** 读取真实状态：Root 授权、Root 管理器、目录里的模块与每个模块的启停标记。 */
    private suspend fun inspect(context: Context): RootModuleState {
        val root = RootAccess.state.value
        if (!root.isGranted) {
            return RootModuleState(
                phase = when {
                    root.isChecking -> RootModulePhase.CHECKING
                    else -> RootModulePhase.ROOT_REQUIRED
                },
                rootStatus = root.status,
            )
        }
        val list = runInterruptible { rootExecute(RootModule.LIST_SCRIPT, PROBE_TIMEOUT_MS) }
        if (!list.ok) {
            return RootModuleState(
                phase = if (list.errorCode == "ROOT_REQUIRED") RootModulePhase.ROOT_REQUIRED else RootModulePhase.FAILED,
                rootStatus = RootAccess.state.value.status,
                reason = if (list.errorCode == "ROOT_REQUIRED") "" else describeRootFailure(context, list),
            )
        }
        val ids = list.stdout.lineSequence().map(String::trim).filter { it.isNotEmpty() }.toList()
        val probeResult = runInterruptible { rootExecute(RootModule.probeScript(ids), PROBE_TIMEOUT_MS) }
        val probe = if (probeResult.ok) {
            RootModule.parseProbe(probeResult.stdout, ids)
        } else {
            RootModule.Probe(manager = null, modules = ids.associateWith { RootModule.ModuleState.ENABLED })
        }
        val entries = ids.map { id ->
            val prop = runInterruptible { rootExecute(RootModule.readPropScript(id), PROBE_TIMEOUT_MS) }
            val info = if (prop.ok) RootModule.parseProp(prop.stdout) else null
            RootModuleEntry(
                id = id,
                name = info?.name ?: id,
                version = info?.version.orEmpty(),
                author = info?.author.orEmpty(),
                description = info?.description.orEmpty(),
                state = probe.modules[id] ?: RootModule.ModuleState.ENABLED,
            )
        }.sortedBy { it.name.lowercase() }
        val manager = probe.manager
        return RootModuleState(
            phase = when {
                manager == null -> RootModulePhase.NO_MANAGER
                else -> RootModulePhase.READY
            },
            manager = manager,
            modules = entries,
            rootStatus = RootAccessStatus.GRANTED,
            reason = if (probeResult.ok) "" else describeRootFailure(context, probeResult),
        )
    }

    private fun rootExecute(
        command: String,
        timeoutMillis: Long,
        input: ByteArray? = null,
    ): BoundedRootCommandExecutor.Result =
        BoundedRootCommandExecutor(AndroidAgentLogger).use { executor ->
            executor.execute(command, timeoutMillis, 64 * 1024, input)
        }
}
