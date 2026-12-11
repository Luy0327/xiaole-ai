package ai.xiaole.app.data.dsh

import android.content.Context

/**
 * DSH 插件运行时 API 契约。
 *
 * 本接口定义 DSH 插件管理 UI 所需的所有 Runtime 接口，作为后端实现的 API 契约。
 * UI 层通过此接口与 DSH Runtime 交互，不直接依赖具体实现。
 *
 * 实现方应提供 `DshPluginRuntimeFactory(context).create()` 或类似工厂方法返回此接口实例。
 */
interface DshPluginRuntime {
    /**
     * 确保 DSH Host 环境就绪（Node profile + DSH profile + CLI 工具）。
     *
     * @return [DshHostEnsureResult] 表示准备结果：
     *   - [DshHostEnsureResult.AlreadyReady]: 已就绪
     *   - [DshHostEnsureResult.Installed]: 准备完成
     *   - [DshHostEnsureResult.EnvironmentNotReady]: Linux 环境未安装
     *   - [DshHostEnsureResult.DependencyMissing]: 缺少 profile 依赖
     *   - [DshHostEnsureResult.Failed]: 安装失败
     */
    suspend fun ensureHost(): DshHostEnsureResult

    /**
     * 获取当前 Host 状态（Linux 环境、Node、DSH CLI 版本等）。
     */
    suspend fun getHostStatus(): DshHostStatusInfo

    /**
     * 获取指定 profile 下已安装的插件列表。
     *
     * @param profileName profile 名称（如 "web"）
     * @return 已安装插件列表
     */
    suspend fun getInstalledPlugins(profileName: String): List<DshInstalledPlugin>

    /**
     * 安装插件（npm、Git/GitHub 或本地）。
     *
     * @param profileName 目标 profile 名称
     * @param source 插件来源（如 "@xiazhi88/dshgo", "github:user/plugin", 本地路径）
     * @param manifest 可选：已预解析的 manifest（本地插件预检查后传入）
     */
    suspend fun install(profileName: String, source: String, manifest: DshPluginManifest? = null)

    /**
     * 卸载插件（从 npm 依赖删除并从 profile 移除）。
     *
     * @param profileName profile 名称
     * @param packageName 插件包名
     */
    suspend fun remove(profileName: String, packageName: String)

    /**
     * 启用或停用插件（修改 DSH profile 的 `dsh.profile.bundles`，不删除 npm 依赖）。
     *
     * @param profileName profile 名称
     * @param packageName 插件包名
     * @param enabled true=启用，false=停用
     */
    suspend fun setEnabled(profileName: String, packageName: String, enabled: Boolean)

    /**
     * 安装完成后刷新 registry（扫描已安装插件并更新 registry）。
     *
     * @param profileName profile 名称
     * @param source 安装来源（用于匹配新安装的插件）
     */
    suspend fun refreshInstalled(profileName: String, source: String)

    /**
     * 启动 DSH 进程（执行 `dsh start <profile>`）。
     *
     * @param profileName profile 名称
     * @return [DshPluginProcessHandle] 进程句柄
     */
    suspend fun start(profileName: String): DshPluginProcessHandle

    /**
     * 解析本地插件 manifest（用于安装前预检查）。
     *
     * @param packageRoot 插件包根目录路径
     * @return [DshPluginManifestResult] 解析结果或错误码
     */
    suspend fun parseManifest(packageRoot: String): DshPluginManifestResult
}

/**
 * DSH 插件运行时工厂。
 */
interface DshPluginRuntimeFactory {
    /**
     * 确保 Host 环境就绪（会触发下载和安装）。
     */
    suspend fun ensureHost(): DshHostEnsureResult

    companion object {
        /**
         * 创建 DSH Runtime 工厂实例。
         *
         * UI 层通过此方法获取 Runtime 实例：
         * ```
         * val factory = DshPluginRuntimeFactory(context)
         * val result = factory.ensureHost()
         * ```
         */
        operator fun invoke(context: Context): DshPluginRuntimeFactory {
            // TODO: 实现方应在此返回真实工厂实例
            // return DshPluginRuntimeFactoryImpl(context)
            throw NotImplementedError("DSH Runtime not implemented yet")
        }
    }
}

sealed interface DshHostEnsureResult {
    data object AlreadyReady : DshHostEnsureResult
    data object Installed : DshHostEnsureResult
    data class EnvironmentNotReady(val message: String) : DshHostEnsureResult
    data class DependencyMissing(val profiles: List<String>) : DshHostEnsureResult
    data class Failed(val profile: String, val stage: String, val error: String) : DshHostEnsureResult
}

data class DshHostStatusInfo(
    val isReady: Boolean,
    val linuxDistribution: String?, // "Alpine" / "Debian"
    val executionBoundary: String?, // "PRoot" / "chroot"
    val nodeInstalled: Boolean,
    val dshInstalled: Boolean,
    val nodeVersion: String?,
    val dshVersion: String?,
    val pnpmVersion: String?,
)

data class DshInstalledPlugin(
    val packageName: String,
    val version: String,
    val name: String,
    val description: String,
    val source: String, // npm / github / git / local
    val enabled: Boolean,
    val hasBundle: Boolean,
    val hasClient: Boolean,
    val nodeEngine: String?,
    val bundleFiles: List<String> = emptyList(),
    val clientPlatform: String?,
    val clientEntry: String?,
    val clientInjects: List<String> = emptyList(),
)

data class DshPluginManifest(
    val name: String,
    val version: String,
    val description: String,
    val nodeEngine: String?,
    val hasBundle: Boolean,
    val hasClient: Boolean,
    val bundleFiles: List<String>,
    val clientPlatform: String?,
    val clientEntry: String?,
    val clientInjects: List<String>,
)

sealed interface DshPluginManifestResult {
    data class Success(val manifest: DshPluginManifest) : DshPluginManifestResult
    data class Error(val code: DshPluginManifestErrorCode, val message: String) : DshPluginManifestResult
}

enum class DshPluginManifestErrorCode {
    INVALID_PACKAGE,
    MISSING_FIELD,
    MISSING_DSH_DECLARATION,
    INVALID_DSH_DECLARATION,
    ENTRY_NOT_FOUND,
    UNSAFE_PATH,
    UNSUPPORTED_NODE_ENGINE,
}

/**
 * DSH 进程句柄（内存中持有，App 重启后不可恢复）。
 */
interface DshPluginProcessHandle {
    val profile: String
    val isAlive: Boolean
    val startedAt: Long

    /**
     * 停止 DSH 进程。
     */
    suspend fun stop()
}
