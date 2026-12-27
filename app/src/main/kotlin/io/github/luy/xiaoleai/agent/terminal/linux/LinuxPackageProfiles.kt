package io.github.luy.xiaoleai.agent.terminal.linux

import android.content.Context
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import io.github.luy.xiaoleai.agent.terminal.LinuxDistribution
import io.github.luy.xiaoleai.agent.terminal.terminalEnvironment

internal enum class PackageProfileInstallStage {
    CHECKING,
    DOWNLOADING,
    INSTALLING,
    COMPLETE,
}

internal data class PackageProfileInstallProgress(
    val stage: PackageProfileInstallStage,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
)

internal sealed interface PackageProfileInstallResult {
    data object AlreadyReady : PackageProfileInstallResult
    data object EnvironmentNotReady : PackageProfileInstallResult

    /** 依赖的 profile 尚未安装，按依赖链先装它。 */
    data class DependencyMissing(val profileId: String) : PackageProfileInstallResult

    /** 当前发行版的仓库里没有这组软件包。 */
    data object Unsupported : PackageProfileInstallResult
    data object Installed : PackageProfileInstallResult

    /** [cause] 是真实原因（HTTP 状态、退出码与输出尾部），由界面层组织成文案。 */
    data class Failed(val stage: PackageProfileInstallStage, val cause: InstallFailure? = null) : PackageProfileInstallResult
}

internal data class LinuxPackageSpec(
    val packages: List<String> = emptyList(),
    val managedTool: ManagedLinuxTool? = null,
    val setupScript: String? = null,
)

internal data class LinuxPackageProfile(
    val id: String,
    val markerName: String,
    val revision: Int,
    val specs: Map<LinuxDistribution, LinuxPackageSpec>,
    /** 安装前必须就绪的前置 profile。 */
    val dependsOn: LinuxPackageProfile? = null,
    /** 包管理器与设置脚本各自的超时；体积大的工具组（编译器、FFmpeg）放宽。 */
    val timeoutSeconds: Long = 600L,
) {
    fun supports(distribution: LinuxDistribution): Boolean = distribution in specs

    fun spec(distribution: LinuxDistribution): LinuxPackageSpec = requireNotNull(specs[distribution])
}

internal object LinuxPackageProfiles {
    val PYTHON = LinuxPackageProfile(
        id = "python",
        markerName = AlpineEnvironmentPaths.PYTHON_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.PYTHON_TOOLS_REVISION,
        specs = mapOf(
            LinuxDistribution.ALPINE to LinuxPackageSpec(
                managedTool = ManagedLinuxTool.UV,
                setupScript = """
                    UV_PYTHON_INSTALL_DIR=/opt/eta/python UV_PYTHON_BIN_DIR=/usr/local/bin UV_PYTHON_INSTALL_BIN=1 uv python install --default --force
                """.trimIndent(),
            ),
            LinuxDistribution.DEBIAN to LinuxPackageSpec(
                managedTool = ManagedLinuxTool.UV,
                setupScript = """
                    UV_PYTHON_INSTALL_DIR=/opt/eta/python UV_PYTHON_BIN_DIR=/usr/local/bin UV_PYTHON_INSTALL_BIN=1 uv python install --default --force
                """.trimIndent(),
            ),
        ),
    )
    val NODE = LinuxPackageProfile(
        id = "node",
        markerName = AlpineEnvironmentPaths.NODE_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.NODE_TOOLS_REVISION,
        specs = mapOf(
            LinuxDistribution.ALPINE to LinuxPackageSpec(
                packages = listOf("nodejs-current", "npm"),
            ),
            LinuxDistribution.DEBIAN to LinuxPackageSpec(
                // Node 官方 arm64 二进制链接 libatomic.so.1，归档安装不含系统依赖，需补装。
                packages = listOf("libatomic1"),
                managedTool = ManagedLinuxTool.NODE,
            ),
        ),
    )
    val SSH = LinuxPackageProfile(
        id = "ssh",
        markerName = AlpineEnvironmentPaths.SSH_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.SSH_TOOLS_REVISION,
        specs = mapOf(
            LinuxDistribution.ALPINE to LinuxPackageSpec(
                packages = listOf("openssh"),
                setupScript = "ssh-keygen -A >/dev/null 2>&1 || true",
            ),
            LinuxDistribution.DEBIAN to LinuxPackageSpec(
                packages = listOf("openssh-client", "openssh-server"),
                setupScript = "ssh-keygen -A >/dev/null 2>&1 || true",
            ),
        ),
    )
    val ALL: List<LinuxPackageProfile> get() = listOf(PYTHON, NODE, SSH) + TOOL_GROUPS + KIMI_CLI

    /*
     * 工具组以发行版仓库安装为主（Alpine 3.24 main/community、Debian 13 main），不另下载预编译文件；
     * ANDROID_SDK 例外：除仓库里的 JDK 21 与基础工具外，还从 Google 下载 Android SDK 组件到 rootfs 的 /opt/android-sdk。
     * 包名已对照两个发行版的仓库索引核实；仓库里没有的组（Alpine 的 Android 构建工具与 Android SDK）不提供该发行版的规格。
     * 设置脚本在写完成标记前逐个确认命令或组件可用，缺任何一个都写出缺的是哪个并以非零退出码失败。
     */
    val DEVELOPMENT = LinuxPackageProfile(
        id = "development",
        markerName = AlpineEnvironmentPaths.DEVELOPMENT_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.DEVELOPMENT_TOOLS_REVISION,
        specs = mapOf(
            LinuxDistribution.ALPINE to LinuxPackageSpec(
                packages = listOf("build-base", "make", "cmake", "pkgconf"),
                setupScript = verifyCommands("cc", "c++", "make", "cmake", "pkg-config"),
            ),
            LinuxDistribution.DEBIAN to LinuxPackageSpec(
                packages = listOf("build-essential", "make", "cmake", "pkg-config"),
                setupScript = verifyCommands("cc", "c++", "make", "cmake", "pkg-config"),
            ),
        ),
        timeoutSeconds = HEAVY_TIMEOUT_SECONDS,
    )
    val GIT = LinuxPackageProfile(
        id = "git",
        markerName = AlpineEnvironmentPaths.GIT_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.GIT_TOOLS_REVISION,
        specs = LinuxDistribution.entries.associateWith {
            LinuxPackageSpec(
                packages = listOf("git", "git-lfs"),
                setupScript = verifyCommands("git", "git-lfs") + "\ngit lfs install --system --skip-repo",
            )
        },
    )
    val MEDIA = LinuxPackageProfile(
        id = "media",
        markerName = AlpineEnvironmentPaths.MEDIA_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.MEDIA_TOOLS_REVISION,
        specs = LinuxDistribution.entries.associateWith {
            LinuxPackageSpec(
                packages = listOf("ffmpeg", "imagemagick"),
                // ImageMagick 7 的入口是 magick，部分打包只保留兼容名 convert，任一存在即可。
                setupScript = verifyCommands("ffmpeg", "ffprobe") +
                    "\ncommand -v magick >/dev/null 2>&1 || command -v convert >/dev/null 2>&1 || " +
                    "{ echo 'missing command: magick' >&2; exit $MISSING_COMMAND_EXIT; }",
            )
        },
        timeoutSeconds = HEAVY_TIMEOUT_SECONDS,
    )
    val NETWORK = LinuxPackageProfile(
        id = "network",
        markerName = AlpineEnvironmentPaths.NETWORK_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.NETWORK_TOOLS_REVISION,
        specs = mapOf(
            LinuxDistribution.ALPINE to LinuxPackageSpec(
                packages = listOf("curl", "wget", "bind-tools", "iputils-ping", "traceroute", "netcat-openbsd", "net-tools"),
                setupScript = verifyCommands("curl", "wget", "dig", "nslookup", "ping", "traceroute", "nc", "netstat", "ifconfig"),
            ),
            LinuxDistribution.DEBIAN to LinuxPackageSpec(
                packages = listOf("curl", "wget", "bind9-dnsutils", "iputils-ping", "traceroute", "netcat-openbsd", "net-tools"),
                setupScript = verifyCommands("curl", "wget", "dig", "nslookup", "ping", "traceroute", "nc", "netstat", "ifconfig"),
            ),
        ),
    )
    val NATIVE_TOOLS = LinuxPackageProfile(
        id = "native-tools",
        markerName = AlpineEnvironmentPaths.NATIVE_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.NATIVE_TOOLS_REVISION,
        specs = LinuxDistribution.entries.associateWith {
            // Alpine 的 clang、lld 由当前默认版本（clang22、lld22）提供同名虚拟包，llvm 是默认版本的元包。
            LinuxPackageSpec(
                packages = listOf("clang", "lld", "llvm", "binutils", "file", "patchelf"),
                setupScript = verifyCommands("clang", "ld.lld", "readelf", "objdump", "nm", "file", "patchelf"),
            )
        },
        timeoutSeconds = HEAVY_TIMEOUT_SECONDS,
    )
    val ANDROID_BUILD = LinuxPackageProfile(
        id = "android-build",
        markerName = AlpineEnvironmentPaths.ANDROID_BUILD_TOOLS_MARKER,
        revision = AlpineEnvironmentPaths.ANDROID_BUILD_TOOLS_REVISION,
        // Debian 的 aapt 包同时提供原生 aapt 与 aapt2，smali/baksmali 在 libsmali-java 里。
        // Alpine 的 main/community 没有这组 Android 软件包。
        specs = mapOf(
            LinuxDistribution.DEBIAN to LinuxPackageSpec(
                packages = listOf("aapt", "apksigner", "zipalign", "apktool", "libsmali-java", "dexdump"),
                setupScript = verifyCommands("aapt", "aapt2", "apksigner", "zipalign", "apktool", "smali", "baksmali", "dexdump"),
            ),
        ),
        timeoutSeconds = HEAVY_TIMEOUT_SECONDS,
    )
    val ANDROID_SDK = LinuxPackageProfile(
        id = "android-sdk",
        markerName = AlpineEnvironmentPaths.ANDROID_SDK_MARKER,
        revision = AlpineEnvironmentPaths.ANDROID_SDK_REVISION,
        // 手机内构建 Android 工程：JDK 21 与 Android SDK 命令行工具、platform-tools、默认 platform 与 build-tools。
        // Alpine 的 musl 环境跑不了 Google 提供的 glibc 版 SDK 工具，只提供 Debian 规格。
        specs = mapOf(
            LinuxDistribution.DEBIAN to LinuxPackageSpec(
                packages = listOf("openjdk-21-jdk-headless", "curl", "unzip", "ca-certificates"),
                setupScript = androidSdkSetupScript(),
            ),
        ),
        timeoutSeconds = ANDROID_SDK_TIMEOUT_SECONDS,
    )
    val KIMI_CLI = LinuxPackageProfile(
        id = "kimi-cli",
        markerName = AlpineEnvironmentPaths.KIMI_CLI_MARKER,
        revision = AlpineEnvironmentPaths.KIMI_CLI_REVISION,
        // 用 Python 组件装好的受管 uv 安装；uv 包装脚本把工具目录设为 /opt/eta/uv-tools、命令链接到 /usr/local/bin。
        specs = LinuxDistribution.entries.associateWith {
            LinuxPackageSpec(
                setupScript = "uv tool install kimi-cli\n" + verifyCommands("kimi"),
            )
        },
        dependsOn = PYTHON,
        timeoutSeconds = HEAVY_TIMEOUT_SECONDS,
    )
    val TOOL_GROUPS: List<LinuxPackageProfile>
        get() = listOf(DEVELOPMENT, GIT, MEDIA, NETWORK, NATIVE_TOOLS, ANDROID_BUILD, ANDROID_SDK)

    const val MISSING_COMMAND_EXIT = 78
    private const val HEAVY_TIMEOUT_SECONDS = 1_800L
    // SDK 组件与 Gradle 体积大（约 350 MB），慢网下载与解压需要更长上限。
    private const val ANDROID_SDK_TIMEOUT_SECONDS = 5_400L

    private fun androidSdkSetupScript(): String = """
        set -e
        export ANDROID_HOME=/opt/android-sdk
        export ANDROID_SDK_ROOT=/opt/android-sdk
        mkdir -p "${'$'}ANDROID_HOME/cmdline-tools"
        rm -rf /tmp/eta-cmdline-tools /tmp/eta-cmdline-tools.zip
        mkdir -p /tmp/eta-cmdline-tools
        downloaded=0
        for eta_sdk_url in \
            "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip" \
            "https://mirrors.cloud.tencent.com/AndroidSDK/commandlinetools-linux-11076708_latest.zip"
        do
            echo "download: ${'$'}eta_sdk_url" >&2
            if curl -fSL --retry 3 --connect-timeout 20 -o /tmp/eta-cmdline-tools.zip "${'$'}eta_sdk_url"; then
                downloaded=1
                break
            fi
        done
        if [ "${'$'}downloaded" != 1 ]; then echo "failed to download Android command-line tools" >&2; exit 81; fi
        unzip -q -o /tmp/eta-cmdline-tools.zip -d /tmp/eta-cmdline-tools || { echo "failed to unpack Android command-line tools" >&2; exit 82; }
        rm -rf "${'$'}ANDROID_HOME/cmdline-tools/latest"
        mv /tmp/eta-cmdline-tools/cmdline-tools "${'$'}ANDROID_HOME/cmdline-tools/latest" || { echo "Android command-line tools layout is unexpected" >&2; exit 83; }
        rm -rf /tmp/eta-cmdline-tools /tmp/eta-cmdline-tools.zip
        eta_sdkmanager="${'$'}ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
        [ -x "${'$'}eta_sdkmanager" ] || { echo "missing command: sdkmanager" >&2; exit 78; }
        (yes || true) | "${'$'}eta_sdkmanager" --sdk_root="${'$'}ANDROID_HOME" --licenses >/dev/null 2>&1 || true
        "${'$'}eta_sdkmanager" --sdk_root="${'$'}ANDROID_HOME" "platform-tools" "platforms;${AndroidSdk.PLATFORM}" "build-tools;${AndroidSdk.BUILD_TOOLS}" || exit ${'$'}?
        for eta_sdk_item in platform-tools/adb platforms/${AndroidSdk.PLATFORM} build-tools/${AndroidSdk.BUILD_TOOLS}; do
            [ -e "${'$'}ANDROID_HOME/${'$'}eta_sdk_item" ] || { echo "missing Android SDK component: ${'$'}eta_sdk_item" >&2; exit 84; }
        done
        if [ ! -x ${AndroidSdk.GRADLE_BIN} ]; then
            rm -f /tmp/eta-gradle.zip
            mkdir -p /opt/gradle
            download=0
            for eta_gradle_url in \
                "https://mirrors.cloud.tencent.com/gradle/gradle-${AndroidSdk.GRADLE_VERSION}-bin.zip" \
                "https://services.gradle.org/distributions/gradle-${AndroidSdk.GRADLE_VERSION}-bin.zip"
            do
                echo "download: ${'$'}eta_gradle_url" >&2
                if curl -fSL --retry 3 --connect-timeout 20 -o /tmp/eta-gradle.zip "${'$'}eta_gradle_url"; then
                    download=1
                    break
                fi
            done
            if [ "${'$'}download" != 1 ]; then echo "failed to download Gradle ${AndroidSdk.GRADLE_VERSION}" >&2; exit 85; fi
            unzip -q -o /tmp/eta-gradle.zip -d /opt/gradle || { echo "failed to unpack Gradle" >&2; exit 86; }
            rm -f /tmp/eta-gradle.zip
        fi
        [ -x ${AndroidSdk.GRADLE_BIN} ] || { echo "missing command: gradle" >&2; exit 78; }
        ln -sf ${AndroidSdk.GRADLE_BIN} /usr/local/bin/gradle
        ls -d /usr/lib/jvm/java-21* >/dev/null 2>&1 || { echo "missing command: java-21" >&2; exit 78; }
    """.trimIndent()

    private fun verifyCommands(vararg commands: String): String =
        "for maple_command in ${commands.joinToString(" ")}; do " +
            "command -v \"${'$'}maple_command\" >/dev/null 2>&1 || " +
            "{ echo \"missing command: ${'$'}maple_command\" >&2; exit $MISSING_COMMAND_EXIT; }; done"
}

internal fun linuxPackageProfileReady(rootfs: File, profile: LinuxPackageProfile): Boolean {
    val marker = File(rootfs, profile.markerName)
    if (!marker.isFile) return false
    return marker.useLines { lines ->
        lines.any { line -> line.trim() == "profile=${profile.revision}" }
    }
}

/** 为当前选中的发行版按需安装单个工具 profile；成功后只写对应完成标记。 */
internal class LinuxPackageProfileInstaller(
    private val context: Context,
    private val distribution: LinuxDistribution,
    private val profile: LinuxPackageProfile,
) {
    private val rootfs = LinuxEnvironmentPaths.rootfsDir(context, distribution)
    private val managedToolInstaller = PinnedLinuxToolInstaller(context)

    fun isReady(): Boolean = linuxPackageProfileReady(rootfs, profile)

    suspend fun install(
        log: InstallLogSink = InstallLogSink.None,
        onProgress: suspend (PackageProfileInstallProgress) -> Unit = {},
    ): PackageProfileInstallResult {
        installMutex.lock()
        return try {
            installLocked(log, onProgress)
        } finally {
            installMutex.unlock()
        }
    }

    private suspend fun installLocked(
        log: InstallLogSink,
        onProgress: suspend (PackageProfileInstallProgress) -> Unit,
    ): PackageProfileInstallResult = withContext(Dispatchers.IO) {
        if (isReady()) return@withContext PackageProfileInstallResult.AlreadyReady
        if (!profile.supports(distribution)) return@withContext PackageProfileInstallResult.Unsupported
        onProgress(PackageProfileInstallProgress(PackageProfileInstallStage.CHECKING))
        if (!LinuxEnvironmentPaths.rootfsReady(rootfs.absolutePath) ||
            !File(rootfs, AlpineEnvironmentPaths.COMMON_TOOLS_MARKER).isFile
        ) {
            return@withContext PackageProfileInstallResult.EnvironmentNotReady
        }
        profile.dependsOn?.let { dependency ->
            if (!linuxPackageProfileReady(rootfs, dependency)) {
                return@withContext PackageProfileInstallResult.DependencyMissing(dependency.id)
            }
        }

        val spec = profile.spec(distribution)
        spec.managedTool?.let { tool ->
            val failure = managedToolInstaller.install(
                tool = tool,
                distribution = distribution,
                rootfs = rootfs,
                log = log,
            ) { downloadedBytes, totalBytes ->
                onProgress(
                    PackageProfileInstallProgress(
                        stage = PackageProfileInstallStage.DOWNLOADING,
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                    ),
                )
            }
            if (failure != null) {
                return@withContext PackageProfileInstallResult.Failed(
                    PackageProfileInstallStage.DOWNLOADING,
                    failure,
                )
            }
        }

        onProgress(PackageProfileInstallProgress(PackageProfileInstallStage.INSTALLING))
        if (spec.packages.isNotEmpty()) {
            val packageCommand = packageInstallCommand(distribution, profile)
            val installResult = InstallerShellRunner.run(
                command = packageCommand,
                timeoutSeconds = profile.timeoutSeconds,
                environment = distribution.terminalEnvironment,
                linuxRootfsPath = rootfs.absolutePath,
                log = log,
                logLabel = "${if (distribution == LinuxDistribution.DEBIAN) "eta-apt" else "eta-apk"} install ${spec.packages.joinToString(" ")}",
            )
            if (installResult.exitCode != 0) {
                val launchFailure = LinuxLaunchDiagnostics.extractFailureTag(installResult.exitCode, installResult.output)
                AndroidAgentLogger.info(
                    "Package profile action=install_packages distribution=${distribution.wireName} profile=${profile.id} " +
                        "outcome=failed exitCode=${installResult.exitCode} outputChars=${installResult.output.length}" +
                        (launchFailure?.let { " failure=$it" }.orEmpty()),
                )
                return@withContext PackageProfileInstallResult.Failed(
                    PackageProfileInstallStage.INSTALLING,
                    installResult.failure(profile.timeoutSeconds),
                )
            }
        }

        val activateCommand = buildString {
            append("set -e\n")
            spec.setupScript?.let { script -> append(script).append('\n') }
            append("cat > /").append(profile.markerName).append(" <<'ETA_PROFILE_EOF'\n")
            append("profile=").append(profile.revision).append('\n')
            append("ETA_PROFILE_EOF\n")
            append("chmod 0644 /").append(profile.markerName).append(" || exit 71")
        }
        val result = InstallerShellRunner.run(
            command = activateCommand,
            timeoutSeconds = profile.timeoutSeconds,
            environment = distribution.terminalEnvironment,
            linuxRootfsPath = rootfs.absolutePath,
            log = log,
            logLabel = spec.setupScript?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
                ?: "write /${profile.markerName}",
        )
        val launchFailure = LinuxLaunchDiagnostics.extractFailureTag(result.exitCode, result.output)
        AndroidAgentLogger.info(
            "Package profile action=activate distribution=${distribution.wireName} profile=${profile.id} " +
                "outcome=${if (result.exitCode == 0) "succeeded" else "failed"} " +
                "exitCode=${result.exitCode} outputChars=${result.output.length}" +
                (launchFailure?.let { " failure=$it" }.orEmpty()),
        )
        if (result.exitCode != 0) {
            return@withContext PackageProfileInstallResult.Failed(
                PackageProfileInstallStage.INSTALLING,
                result.failure(profile.timeoutSeconds),
            )
        }

        onProgress(PackageProfileInstallProgress(PackageProfileInstallStage.COMPLETE))
        PackageProfileInstallResult.Installed
    }

    companion object {
        private val installMutex = Mutex()

        internal fun packageInstallCommand(distribution: LinuxDistribution, profile: LinuxPackageProfile): String {
            val packages = profile.spec(distribution).packages.joinToString(" ")
            val helper = if (distribution == LinuxDistribution.DEBIAN) "/usr/local/bin/eta-apt" else "/usr/local/bin/eta-apk"
            if (distribution != LinuxDistribution.DEBIAN || profile != LinuxPackageProfiles.NODE) {
                return "$helper install $packages"
            }
            // 基础工具刚更新过索引，Node 的小型系统依赖先复用它；索引缺失或过期时仍走原镜像与修复流程。
            return """
                export LC_ALL=C DEBIAN_FRONTEND=noninteractive
                eta_node_packages_healthy() {
                  eta_node_audit=${'$'}(dpkg --audit) || return 1
                  if [ -n "${'$'}eta_node_audit" ]; then
                    printf '%s\n' "${'$'}eta_node_audit" >&2
                    return 1
                  fi
                  apt-get check
                }
                if eta_node_packages_healthy; then
                  if apt-get -o Acquire::Retries=0 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 \
                    install -y --no-install-recommends $packages; then
                    eta_node_packages_healthy || exit ${DebianEnvironmentInstaller.APT_REPAIR_FAILED_EXIT_CODE}
                    exit 0
                  fi
                fi
                exec $helper install $packages
            """.trimIndent()
        }
    }
}
