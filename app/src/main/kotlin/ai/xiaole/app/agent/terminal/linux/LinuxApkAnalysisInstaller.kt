package ai.xiaole.app.agent.terminal.linux

import android.content.Context
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.TerminalEnvironment
import ai.xiaole.app.agent.terminal.shellQuote
import ai.xiaole.app.agent.terminal.terminalEnvironment

internal enum class ApkAnalysisInstallStage {
    CHECKING,
    DOWNLOADING,
    PREPARING,
    INSTALLING_JAVA,
    ACTIVATING,
    VERIFYING,
    COMPLETE,
}

internal data class ApkAnalysisInstallProgress(
    val stage: ApkAnalysisInstallStage,
    val artifactName: String? = null,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
)

internal sealed interface ApkAnalysisInstallResult {
    data object AlreadyReady : ApkAnalysisInstallResult
    data object EnvironmentNotReady : ApkAnalysisInstallResult
    data class InsufficientSpace(val requiredBytes: Long, val availableBytes: Long) : ApkAnalysisInstallResult
    data object Installed : ApkAnalysisInstallResult
    data class Failed(val stage: ApkAnalysisInstallStage) : ApkAnalysisInstallResult
}

internal fun linuxApkAnalysisReady(rootfs: File): Boolean {
    val marker = File(rootfs, AlpineEnvironmentPaths.APK_ANALYSIS_MARKER)
    if (!marker.isFile) return false
    return marker.useLines { lines ->
        lines.any { line -> line.trim() == "profile=${AlpineEnvironmentPaths.APK_ANALYSIS_REVISION}" }
    }
}

internal fun linuxApkJavaInstallCommand(distribution: LinuxDistribution): String =
    linuxComponentPackageInstallCommand(distribution, listOf(when (distribution) {
        LinuxDistribution.ALPINE -> "openjdk25-jdk"
        LinuxDistribution.DEBIAN -> "openjdk-25-jdk-headless"
    }))

/** 为当前 Linux 发行版安装 Java 分析工具；APK 资源回编译仍需 ARM64 AAPT2 支持。 */
internal class LinuxApkAnalysisInstaller(
    private val context: Context,
    private val distribution: LinuxDistribution,
    private val artifactDownloader: VerifiedArtifactDownloader = VerifiedArtifactDownloader(),
    rootfsPathOverride: String? = null,
    private val environmentKey: EnvironmentKey? = null,
) {
    private val rootfs = rootfsPathOverride?.let(::File) ?: LinuxEnvironmentPaths.rootfsDir(context, distribution)

    fun isReady(): Boolean = linuxApkAnalysisReady(rootfs)

    suspend fun install(
        operation: EnvironmentInstallOperation = EnvironmentInstallOperation.INSTALL,
        onProgress: suspend (ApkAnalysisInstallProgress) -> Unit = {},
    ): ApkAnalysisInstallResult {
        installMutex.lock()
        return try {
            installLocked(operation, onProgress)
        } finally {
            installMutex.unlock()
        }
    }

    private suspend fun installLocked(
        operation: EnvironmentInstallOperation,
        onProgress: suspend (ApkAnalysisInstallProgress) -> Unit,
    ): ApkAnalysisInstallResult = withContext(Dispatchers.IO) {
        if (operation == EnvironmentInstallOperation.INSTALL && isReady()) return@withContext ApkAnalysisInstallResult.AlreadyReady
        onProgress(ApkAnalysisInstallProgress(ApkAnalysisInstallStage.CHECKING))
        if (!LinuxEnvironmentPaths.rootfsReady(rootfs.absolutePath) ||
            !File(rootfs, AlpineEnvironmentPaths.COMMON_TOOLS_MARKER).isFile
        ) {
            return@withContext ApkAnalysisInstallResult.EnvironmentNotReady
        }
        val availableBytes = rootfs.parentFile?.usableSpace ?: context.filesDir.usableSpace
        if (availableBytes < MIN_AVAILABLE_BYTES) {
            return@withContext ApkAnalysisInstallResult.InsufficientSpace(
                requiredBytes = MIN_AVAILABLE_BYTES,
                availableBytes = availableBytes,
            )
        }

        val downloadedArtifacts = linkedMapOf<VerifiedArtifact, File>()
        for (artifact in ARTIFACTS) {
            coroutineContext.ensureActive()
            val target = File(AlpineEnvironmentPaths.artifactDir(context), artifact.fileName)
            onProgress(
                ApkAnalysisInstallProgress(
                    stage = ApkAnalysisInstallStage.DOWNLOADING,
                    artifactName = artifact.id,
                    totalBytes = artifact.sizeBytes,
                ),
            )
            val downloaded = artifactDownloader.download(artifact, target) { downloadedBytes, totalBytes ->
                onProgress(
                    ApkAnalysisInstallProgress(
                        stage = ApkAnalysisInstallStage.DOWNLOADING,
                        artifactName = artifact.id,
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                    ),
                )
            }
            if (!downloaded) {
                return@withContext ApkAnalysisInstallResult.Failed(ApkAnalysisInstallStage.DOWNLOADING)
            }
            downloadedArtifacts[artifact] = target
        }

        coroutineContext.ensureActive()
        onProgress(ApkAnalysisInstallProgress(ApkAnalysisInstallStage.PREPARING))
        val staging = AlpineEnvironmentPaths.profileStagingDir(context, PROFILE_ID)
        if (!prepareStaging(staging, downloadedArtifacts)) {
            return@withContext ApkAnalysisInstallResult.Failed(ApkAnalysisInstallStage.PREPARING)
        }

        coroutineContext.ensureActive()
        onProgress(ApkAnalysisInstallProgress(ApkAnalysisInstallStage.INSTALLING_JAVA))
        if (!installJava(rootfs)) {
            return@withContext ApkAnalysisInstallResult.Failed(ApkAnalysisInstallStage.INSTALLING_JAVA)
        }

        coroutineContext.ensureActive()
        onProgress(ApkAnalysisInstallProgress(ApkAnalysisInstallStage.ACTIVATING))
        val key = environmentKey ?: EnvironmentCapabilityStore(
            File(context.filesDir, "environment-state"),
        ).resolveKey(distribution, LinuxEnvironmentPaths.backendOf(rootfs.absolutePath), rootfs.absolutePath)
        val versionDir = managedVersionDirectory("apk-analysis", PROFILE_VERSION, operation)
        if (!prepareVersionDirectory(rootfs, staging, versionDir)) {
            return@withContext ApkAnalysisInstallResult.Failed(ApkAnalysisInstallStage.ACTIVATING)
        }
        val activation = ManagedComponentActivation.forContext(context)
        val activated = activation.activate(key, "apk-analysis", versionDir) { candidate -> verifyVersion(candidate, key) }
        if (!activated.success) {
            return@withContext ApkAnalysisInstallResult.Failed(ApkAnalysisInstallStage.ACTIVATING)
        }

        coroutineContext.ensureActive()
        onProgress(ApkAnalysisInstallProgress(ApkAnalysisInstallStage.VERIFYING))
        if (!verifyAndMark(rootfs)) {
            activation.rollbackActiveVersion(key, "apk-analysis", "APK_ANALYSIS_POST_ACTIVATION_FAILED")
            return@withContext ApkAnalysisInstallResult.Failed(ApkAnalysisInstallStage.VERIFYING)
        }

        cleanupAfterSuccess(downloadedArtifacts.values)
        onProgress(ApkAnalysisInstallProgress(ApkAnalysisInstallStage.COMPLETE))
        ApkAnalysisInstallResult.Installed
    }

    private fun prepareStaging(
        staging: File,
        artifacts: Map<VerifiedArtifact, File>,
    ): Boolean = try {
        staging.deleteRecursively()
        check(staging.mkdirs())
        val jadxArchive = artifacts.getValue(JADX_ARTIFACT)
        check(extractJadx(jadxArchive, staging))
        val libraryDir = File(staging, "lib").apply { check(mkdirs()) }
        artifacts.getValue(APKTOOL_ARTIFACT).copyTo(File(libraryDir, "apktool.jar"), overwrite = true)
        artifacts.getValue(SMALI_ARTIFACT).copyTo(File(libraryDir, "smali.jar"), overwrite = true)
        artifacts.getValue(BAKSMALI_ARTIFACT).copyTo(File(libraryDir, "baksmali.jar"), overwrite = true)
        val binDir = File(staging, "bin").apply { check(mkdirs()) }
        File(binDir, "java").writeText(JAVA_WRAPPER)
        File(binDir, "apktool").writeText(APKTOOL_WRAPPER)
        File(binDir, "smali").writeText(javaJarWrapper("smali.jar"))
        File(binDir, "baksmali").writeText(javaJarWrapper("baksmali.jar"))
        true
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Throwable) {
        AndroidAgentLogger.warn(
            "APK analysis profile action=prepare outcome=failed errorType=${throwable.safeLogType()}",
        )
        staging.deleteRecursively()
        false
    }

    private fun extractJadx(archive: File, staging: File): Boolean {
        val targets = mapOf(
            "bin/jadx" to File(staging, "jadx/bin/jadx"),
            "lib/jadx-$JADX_VERSION-all.jar" to File(staging, "jadx/lib/jadx-$JADX_VERSION-all.jar"),
            "LICENSE" to File(staging, "licenses/jadx-LICENSE"),
        )
        val extracted = mutableSetOf<String>()
        var extractedBytes = 0L
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val target = targets[entry.name]
                if (target != null) {
                    check(!entry.isDirectory && extracted.add(entry.name))
                    target.parentFile?.mkdirs()
                    target.outputStream().buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            extractedBytes += count.toLong()
                            check(extractedBytes <= MAX_JADX_EXTRACTED_BYTES)
                            output.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        return extracted == targets.keys
    }

    private suspend fun installJava(rootfs: File): Boolean {
        val result = InstallerShellRunner.run(
            command = linuxApkJavaInstallCommand(distribution),
            timeoutSeconds = 900,
            environment = distribution.terminalEnvironment,
            linuxRootfsPath = rootfs.absolutePath,
        )
        AndroidAgentLogger.info(
            "APK analysis profile action=install_java " +
                "outcome=${if (result.exitCode == 0) "succeeded" else "failed"} " +
                "exitCode=${result.exitCode} outputChars=${result.output.length}",
        )
        return result.exitCode == 0
    }

    private suspend fun prepareVersionDirectory(rootfs: File, staging: File, guestVersionDir: String): Boolean {
        val hostVersionDir = File(rootfs, guestVersionDir.removePrefix("/"))
        if (hostVersionDir.isDirectory) {
            staging.deleteRecursively()
            return true
        }
        val parent = hostVersionDir.parentFile ?: return false
        if (LinuxEnvironmentPaths.backendOf(rootfs.absolutePath) == LinuxExecutionBackend.PROOT) {
            if (!parent.mkdirs() && !parent.isDirectory) return false
            if (hostVersionDir.exists()) return false
            val installing = File(parent, "${hostVersionDir.name}.installing")
            return try {
                if (installing.exists() && !installing.deleteRecursively()) return false
                staging.copyRecursively(installing, overwrite = false)
                val executables = listOf("jadx/bin/jadx", "bin/java", "bin/apktool", "bin/smali", "bin/baksmali")
                if (!executables.all { File(installing, it).setExecutable(true, false) }) return false
                coroutineContext.ensureActive()
                if (hostVersionDir.exists() || !installing.renameTo(hostVersionDir)) return false
                staging.deleteRecursively()
                true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: java.io.IOException) {
                false
            } finally {
                if (installing.exists()) installing.deleteRecursively()
            }
        }

        val installing = File(parent, "${hostVersionDir.name}.installing")
        val command = """
            ${AndroidBusyBox.discoveryScript()}
            [ -n "${'$'}xiaole_busybox" ] || exit 127
            xiaole_installing=${shellQuote(installing.absolutePath)}
            xiaole_target=${shellQuote(hostVersionDir.absolutePath)}
            "${'$'}xiaole_busybox" mkdir -p ${shellQuote(parent.absolutePath)} || exit 70
            if "${'$'}xiaole_busybox" [ -d "${'$'}xiaole_target" ]; then exit 0; fi
            "${'$'}xiaole_busybox" [ ! -e "${'$'}xiaole_target" ] || exit 71
            "${'$'}xiaole_busybox" rm -rf "${'$'}xiaole_installing"
            "${'$'}xiaole_busybox" mv ${shellQuote(staging.absolutePath)} "${'$'}xiaole_installing" || exit 72
            "${'$'}xiaole_busybox" chmod 0755 \
              "${'$'}xiaole_installing/jadx/bin/jadx" \
              "${'$'}xiaole_installing/bin/java" \
              "${'$'}xiaole_installing/bin/apktool" \
              "${'$'}xiaole_installing/bin/smali" \
              "${'$'}xiaole_installing/bin/baksmali" || exit 73
            "${'$'}xiaole_busybox" mv "${'$'}xiaole_installing" "${'$'}xiaole_target" || exit 74
        """.trimIndent()
        val result = InstallerShellRunner.run(command, 120, TerminalEnvironment.ANDROID, identity = "root")
        return result.exitCode == 0
    }

    private suspend fun verifyVersion(guestVersionDir: String, key: EnvironmentKey): Boolean {
        val quoted = shellQuote(guestVersionDir)
        val command = """
            test -x $quoted/jadx/bin/jadx || exit 81
            PATH=$quoted/bin:"${'$'}PATH" $quoted/jadx/bin/jadx --version >/dev/null 2>&1 || exit 82
            $quoted/bin/java -jar $quoted/lib/apktool.jar --version >/dev/null 2>&1 || exit 83
            $quoted/bin/java -jar $quoted/lib/smali.jar --version >/dev/null 2>&1 || exit 84
            $quoted/bin/java -jar $quoted/lib/baksmali.jar --version >/dev/null 2>&1 || exit 85
        """.trimIndent()
        val result = InstallerShellRunner.run(
            command = command,
            timeoutSeconds = 60,
            environment = distribution.terminalEnvironment,
            linuxRootfsPath = key.rootfsPath,
            identity = if (key.backend == LinuxExecutionBackend.PROOT) "user" else "root",
        )
        return result.exitCode == 0
    }

    private suspend fun verifyAndMark(rootfs: File): Boolean {
        val command = """
            java -version >/dev/null 2>&1 || exit 81
            jadx --version >/dev/null 2>&1 || exit 82
            apktool --version >/dev/null 2>&1 || exit 83
            smali --version >/dev/null 2>&1 || exit 84
            baksmali --version >/dev/null 2>&1 || exit 85
            cat > /${AlpineEnvironmentPaths.APK_ANALYSIS_MARKER}.installing <<'XIAOLE_APK_ANALYSIS_EOF'
            profile=${AlpineEnvironmentPaths.APK_ANALYSIS_REVISION}
            jadx=$JADX_VERSION
            apktool=$APKTOOL_VERSION
            smali=$SMALI_VERSION
            XIAOLE_APK_ANALYSIS_EOF
            chmod 0644 /${AlpineEnvironmentPaths.APK_ANALYSIS_MARKER}.installing || exit 86
            mv -f /${AlpineEnvironmentPaths.APK_ANALYSIS_MARKER}.installing /${AlpineEnvironmentPaths.APK_ANALYSIS_MARKER} || exit 87
        """.trimIndent()
        val result = InstallerShellRunner.run(
            command = command,
            timeoutSeconds = 90,
            environment = distribution.terminalEnvironment,
            linuxRootfsPath = rootfs.absolutePath,
        )
        AndroidAgentLogger.info(
            "APK analysis profile action=verify " +
                "outcome=${if (result.exitCode == 0) "succeeded" else "failed"} " +
                "exitCode=${result.exitCode} outputChars=${result.output.length}",
        )
        return result.exitCode == 0
    }

    private fun cleanupAfterSuccess(artifacts: Collection<File>) {
        artifacts.forEach(File::delete)
    }

    companion object {
        private const val PROFILE_ID = "apk-analysis"
        private const val JADX_VERSION = "1.5.6"
        private const val APKTOOL_VERSION = "3.0.3"
        private const val SMALI_VERSION = "3.0.10"
        private const val PROFILE_VERSION = "$JADX_VERSION-$APKTOOL_VERSION-$SMALI_VERSION"
        private const val MAX_JADX_EXTRACTED_BYTES = 128L * 1024L * 1024L
        internal const val MIN_AVAILABLE_BYTES = 768L * 1024L * 1024L

        private val installMutex = Mutex()
        private val GITHUB_PROXY_PREFIXES = listOf(
            "https://gh-proxy.com/",
        )

        internal val JADX_ARTIFACT = githubReleaseArtifact(
            id = "jadx",
            version = JADX_VERSION,
            fileName = "jadx-$JADX_VERSION.zip",
            repository = "skylot/jadx",
            tag = "v$JADX_VERSION",
            sha256 = "545ea2be9c242511bc145755cf4bda2485ade42966e096f8b4d3da2a230e8974",
            sizeBytes = 72_646_741L,
        )
        internal val APKTOOL_ARTIFACT = githubReleaseArtifact(
            id = "apktool",
            version = APKTOOL_VERSION,
            fileName = "apktool_$APKTOOL_VERSION.jar",
            repository = "iBotPeaches/Apktool",
            tag = "v$APKTOOL_VERSION",
            sha256 = "dbf930b076c6b9be08d57c449cacefc3bdd6b71ebd59b3066fc0e1f5b14f9423",
            sizeBytes = 15_478_013L,
        )
        internal val SMALI_ARTIFACT = githubReleaseArtifact(
            id = "smali",
            version = SMALI_VERSION,
            fileName = "smali-$SMALI_VERSION-fat-release.jar",
            repository = "baksmali/smali",
            tag = SMALI_VERSION,
            sha256 = "32fa0e88a6c397b3922201adf5f3e534fbaed5a663c71d0c558c3ddce0af844a",
            sizeBytes = 5_384_623L,
        )
        internal val BAKSMALI_ARTIFACT = githubReleaseArtifact(
            id = "baksmali",
            version = SMALI_VERSION,
            fileName = "baksmali-$SMALI_VERSION-fat-release.jar",
            repository = "baksmali/smali",
            tag = SMALI_VERSION,
            sha256 = "37ae4a41a8886e15c20b8362fa4250f96bbdb55e1a608199ad8b5dff068b588f",
            sizeBytes = 4_447_943L,
        )
        internal val ARTIFACTS = listOf(
            JADX_ARTIFACT,
            APKTOOL_ARTIFACT,
            SMALI_ARTIFACT,
            BAKSMALI_ARTIFACT,
        )

        private fun githubReleaseArtifact(
            id: String,
            version: String,
            fileName: String,
            repository: String,
            tag: String,
            sha256: String,
            sizeBytes: Long,
        ): VerifiedArtifact {
            val officialUrl = "https://github.com/$repository/releases/download/$tag/$fileName"
            return VerifiedArtifact(
                id = id,
                version = version,
                fileName = fileName,
                url = officialUrl,
                sha256 = sha256,
                sizeBytes = sizeBytes,
                preferredUrls = GITHUB_PROXY_PREFIXES.map { prefix -> prefix + officialUrl },
            )
        }

        private val RESOLVE_WRAPPER_HOME = """
            xiaole_apk_script=${'$'}(readlink -f -- "${'$'}0") || exit 86
            xiaole_apk_home=${'$'}(CDPATH= cd -- "${'$'}(dirname -- "${'$'}xiaole_apk_script")/.." && pwd -P) || exit 86
        """.trimIndent()

        internal val APKTOOL_WRAPPER = """
            #!/bin/sh
            case "${'$'}{1:-}" in
              b|build)
                echo "APKTOOL_BUILD_UNAVAILABLE: Xiaole APK 分析档案暂不包含 ARM64 AAPT2，仅支持解码与检查。" >&2
                exit 64
                ;;
            esac
            $RESOLVE_WRAPPER_HOME
            exec java -jar "${'$'}xiaole_apk_home/lib/apktool.jar" "${'$'}@"
        """.trimIndent() + "\n"

        internal val JAVA_WRAPPER = """
            #!/bin/sh
            exec /usr/bin/java "${'$'}@"
        """.trimIndent() + "\n"

        private fun javaJarWrapper(fileName: String): String =
            "#!/bin/sh\n$RESOLVE_WRAPPER_HOME\nexec java -jar \"${'$'}xiaole_apk_home/lib/$fileName\" \"${'$'}@\"\n"
    }
}
