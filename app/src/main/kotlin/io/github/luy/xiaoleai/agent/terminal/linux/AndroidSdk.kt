package io.github.luy.xiaoleai.agent.terminal.linux

import io.github.luy.xiaoleai.agent.terminal.shellQuote
import java.io.File

/**
 * 手机内 Android 项目构建链的固定布局。
 *
 * 工具链装在 Linux rootfs 内（[ROOT]），与宿主 Android 环境无关：JDK 21、Android SDK 命令行工具、
 * platform-tools、一个默认 platform 与 build-tools。命令统一通过 `/workspace` 或 PRoot/chroot 已挂载的
 * 共享存储路径访问项目。纯 JVM 对象，便于单元测试。
 */
internal object AndroidSdk {
    const val ROOT = "/opt/android-sdk"
    const val LINUX_WORKSPACE = "/workspace"
    const val CMDLINE_TOOLS = "cmdline-tools/latest"
    const val PLATFORM = "android-36"
    const val BUILD_TOOLS = "36.0.0"
    const val GRADLE_VERSION = "8.14.3"
    const val GRADLE_BIN = "/opt/gradle/gradle-$GRADLE_VERSION/bin/gradle"
    const val ANDROID_HOME_EXPORT = "ANDROID_HOME=$ROOT ANDROID_SDK_ROOT=$ROOT"
    const val PATH_EXPORT = "$ROOT/cmdline-tools/latest/bin:$ROOT/platform-tools"

    /** rootfs 内必须存在的组件，按安装后相对 `/opt/android-sdk` 的路径列出。 */
    val REQUIRED_COMPONENTS = listOf(
        "$CMDLINE_TOOLS/bin/sdkmanager",
        "platform-tools/adb",
        "platforms/$PLATFORM",
        "build-tools/$BUILD_TOOLS",
    )

    private val TASK_PATTERN = Regex("[A-Za-z0-9_:.-]+")
    private const val MAX_ARG_CHARS = 512

    fun rootDir(rootfs: File): File = File(rootfs, "opt/android-sdk")

    fun missingComponents(rootfs: File): List<String> {
        val sdk = rootDir(rootfs)
        return REQUIRED_COMPONENTS.filter { !File(sdk, it).exists() }
    }

    fun installed(rootfs: File): Boolean = missingComponents(rootfs).isEmpty()

    /** rootfs 里至少有一个可用的 JDK 21 安装（Debian 的 openjdk-21-jdk-headless）。 */
    fun javaPresent(rootfs: File): Boolean =
        File(rootfs, "usr/lib/jvm").listFiles()?.any { directory ->
            directory.isDirectory && directory.name.startsWith("java-21") && File(directory, "bin/java").isFile
        } == true

    /** rootfs 里随工具链安装的 Gradle；项目缺 gradlew 时用它构建。 */
    fun gradlePresent(rootfs: File): Boolean = File(rootfs, GRADLE_BIN.removePrefix("/")).isFile

    fun installedPlatforms(rootfs: File): List<String> = installedComponentNames(rootfs, "platforms")

    fun installedBuildTools(rootfs: File): List<String> = installedComponentNames(rootfs, "build-tools")

    private fun installedComponentNames(rootfs: File, kind: String): List<String> =
        File(rootfs, "opt/android-sdk/$kind").listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()

    /**
     * 把 Android 侧项目路径换算成 Linux 内可见路径。
     * [linuxHostWorkspace] 是 Linux `/workspace` 对应的宿主目录；共享存储只有已挂载时才能使用。
     * 不在工作区或已挂载共享存储内时返回 null。
     */
    fun linuxProjectPath(
        androidPath: String,
        linuxHostWorkspace: String,
        publicStorageMounted: Boolean,
    ): String? {
        val path = androidPath.trim().trimEnd('/').ifEmpty { "/" }
        val workspace = linuxHostWorkspace.trim().trimEnd('/')
        if (path == workspace || path.startsWith("$workspace/")) {
            return LINUX_WORKSPACE + path.removePrefix(workspace)
        }
        val shared = when {
            path == "/sdcard" || path.startsWith("/sdcard/") ->
                "/storage/emulated/0" + path.removePrefix("/sdcard")
            else -> path
        }
        if (publicStorageMounted && (shared == "/storage/emulated/0" || shared.startsWith("/storage/emulated/0/"))) {
            return shared
        }
        return null
    }

    /** Gradle 任务名只允许字母、数字和 `_:.-`，其余视为无效参数。 */
    fun gradleTask(value: String): String? = value.trim().takeIf { it.isNotEmpty() && TASK_PATTERN.matches(it) }

    private val SDK_PACKAGE_PATTERN = Regex("[A-Za-z0-9_.-]+(;[A-Za-z0-9_.-]+)*")
    private const val MAX_SDK_PACKAGES = 8

    /** sdkmanager 包名，如 `platforms;android-37.2`、`build-tools;37.0.0`；含空白或其他字符时视为无效。 */
    fun sdkPackages(value: String): List<String>? {
        val tokens = value.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || tokens.size > MAX_SDK_PACKAGES) return null
        if (tokens.any { it.length > 128 || !SDK_PACKAGE_PATTERN.matches(it) }) return null
        return tokens
    }

    /** 在 rootfs 内通过 sdkmanager 安装额外 SDK 组件（platform / build-tools 等）。 */
    fun sdkInstallCommand(packages: List<String>): String {
        val command = "export $ANDROID_HOME_EXPORT; " +
            "$ROOT/$CMDLINE_TOOLS/bin/sdkmanager --sdk_root=$ROOT " +
            packages.joinToString(" ") { shellQuote(it) }
        return command
    }

    /** 额外 Gradle 参数按空白切分，每个参数有长度上限；出现空白以外的控制字符时视为无效。 */
    fun gradleArgs(value: String): List<String>? {
        if (value.isBlank()) return emptyList()
        val tokens = value.trim().split(Regex("\\s+"))
        if (tokens.any { it.length > MAX_ARG_CHARS || it.any { char -> char.isISOControl() } }) return null
        return tokens
    }

    /** 在 Linux 内执行 Gradle 的完整命令：固定 SDK 环境变量、选择 JDK 21 与 `/workspace` 下的项目目录。 */
    fun buildCommand(
        linuxProjectPath: String,
        task: String,
        extraArgs: List<String>,
        useWrapper: Boolean = true,
    ): String {
        val arguments = (listOf("--no-daemon", task) + extraArgs).joinToString(" ") { shellQuote(it) }
        val gradle = if (useWrapper) "sh ./gradlew" else shellQuote(GRADLE_BIN)
        return listOf(
            "cd ${shellQuote(linuxProjectPath)} || exit 1",
            "export $ANDROID_HOME_EXPORT",
            "export PATH=${shellQuote(PATH_EXPORT)}:${'$'}PATH",
            // 其他工具可能装了更新的 JDK，构建固定挑 JDK 21，避免旧版 Gradle 不支持更高版本。
            "eta_java_home=${'$'}(ls -d /usr/lib/jvm/java-21* 2>/dev/null | head -n 1)",
            "if [ -n \"${'$'}eta_java_home\" ] && [ -x \"${'$'}eta_java_home/bin/java\" ]; " +
                "then export JAVA_HOME=\"${'$'}eta_java_home\"; else unset JAVA_HOME; fi",
            "$gradle $arguments",
        ).joinToString("; ")
    }

    data class Apk(val path: String, val bytes: Long, val modifiedAt: Long)

    /**
     * 列出项目构建出的 APK：只检查项目根与一级子模块的 `build/outputs/apk`，跳过隐藏目录与中间产物。
     * 结果按修改时间从新到旧排序。
     */
    fun findApks(projectDir: File): List<Apk> {
        val modules = buildList {
            add(projectDir)
            projectDir.listFiles()?.forEach { candidate ->
                if (candidate.isDirectory && !candidate.name.startsWith(".") && candidate.name != "build") {
                    add(candidate)
                }
            }
        }
        val apks = mutableListOf<Apk>()
        modules.forEach { module ->
            val outputs = File(module, "build/outputs/apk")
            if (!outputs.isDirectory) return@forEach
            outputs.walkTopDown().forEach { file ->
                if (file.isFile && file.extension == "apk") {
                    apks += Apk(file.absolutePath, file.length(), file.lastModified())
                }
            }
        }
        return apks.sortedByDescending { it.modifiedAt }
    }
}
