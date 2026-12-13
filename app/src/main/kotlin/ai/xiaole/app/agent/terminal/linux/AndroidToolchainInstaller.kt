package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.TerminalEnvironment
import ai.xiaole.app.agent.terminal.TerminalRuntime
import ai.xiaole.app.agent.terminal.shellQuote
import ai.xiaole.app.agent.terminal.terminalEnvironment
import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class AndroidToolchainProgress(
    val stage: String,
    val artifact: String = "",
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
)

/** The coordinator owns the job. The selected root and backend stay fixed for the whole install. */
internal class AndroidToolchainInstaller(private val context: Context, private val store: EnvironmentCapabilityStore) {
    private val root = store.root

    suspend fun install(
        component: AndroidToolchainComponent,
        licenseAccepted: Boolean,
        onProgress: (AndroidToolchainProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val native = component == AndroidToolchainComponent.NATIVE
        val blocker = blocker(store, component, licenseAccepted, Build.SUPPORTED_ABIS.first(),
            Os.sysconf(OsConstants._SC_PAGESIZE), context.cacheDir.usableSpace)
        check(blocker == null) { blocker.orEmpty() }
        check(store.backend != LinuxExecutionBackend.CHROOT || TerminalRuntime.rootAvailable) { "ROOT_REQUIRED" }
        val cache = AlpineEnvironmentPaths.artifactDir(context)
        val downloader = VerifiedArtifactDownloader()
        val files = AndroidToolchainManifest.artifacts(component).associate { artifact ->
            val file = File(cache, artifact.fileName)
            onProgress(AndroidToolchainProgress("DOWNLOAD", artifact.id, 0, artifact.sizeBytes))
            check(downloader.download(artifact, file) { done, total ->
                onProgress(AndroidToolchainProgress("DOWNLOAD", artifact.id, done, total))
            }) { "DOWNLOAD_FAILED_${artifact.id.uppercase().replace('-', '_')}" }
            artifact.id to file
        }
        val version = AndroidToolchainManifest.bundleId + "-" + UUID.randomUUID()
        val staging = Files.createTempDirectory(context.cacheDir.toPath(), "android-sdk-").toFile()
        try {
            onProgress(AndroidToolchainProgress("EXTRACT"))
            stageSdk(files, staging)
            for (name in listOf("xiaole-android.py", "gradle.init.gradle")) {
                context.assets.open("android-toolchain/$name").use { input ->
                    File(staging, name).outputStream().use { input.copyTo(it) }
                }
            }
            check(File(staging, "xiaole-android.py").setExecutable(true, false))
            val acceptedAt = System.currentTimeMillis()
            for (id in if (native) listOf("android_build", "android_native") else listOf("android_build")) {
                File(staging, "$id.ready").writeText(
                    "bundle=${AndroidToolchainManifest.bundleId}\nbackend=${store.backend.wireName}\nlicenseAcceptedAt=$acceptedAt\n",
                )
            }
            onProgress(AndroidToolchainProgress("DEPENDENCIES"))
            val packages = "openjdk-25-jdk-headless python3" + if (native) " cmake ninja-build make" else ""
            guest("/usr/local/bin/xiaole-apt install $packages", 1200, "DEPENDENCIES_FAILED")
            ensureActive()
            placeVersion(staging, version)
            onProgress(AndroidToolchainProgress("VERIFY"))
            guest(activation(version, native), 180, "ACTIVATION_FAILED")
        } finally {
            if (staging.exists()) Files.walk(staging.toPath()).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private suspend fun guest(command: String, timeout: Long, failure: String) {
        val result = InstallerShellRunner.run(command, timeout, store.distribution.terminalEnvironment, root.absolutePath)
        check(result.exitCode == 0) { "${failure}_${result.exitCode}" }
    }

    private suspend fun placeVersion(staging: File, version: String) {
        val versions = File(root, "opt/xiaole/android/versions")
        val target = File(versions, version)
        if (store.backend == LinuxExecutionBackend.PROOT) {
            check(versions.canonicalFile == versions.absoluteFile) { "INVALID_TOOLCHAIN_PATH" }
            Files.createDirectories(versions.toPath())
            Files.move(staging.toPath(), target.toPath(), ATOMIC_MOVE)
        } else {
            check(TerminalRuntime.rootAvailable) { "ROOT_REQUIRED" }
            val result = InstallerShellRunner.run(
                "mkdir -p ${shellQuote(versions.path)} && mv ${shellQuote(staging.path)} ${shellQuote(target.path)}",
                120, TerminalEnvironment.ANDROID, identity = "root",
            )
            check(result.exitCode == 0) { "STAGING_FAILED" }
        }
    }

    companion object {
        fun requiredBytes(component: AndroidToolchainComponent): Long =
            if (component == AndroidToolchainComponent.NATIVE) 5L shl 30 else 2L shl 30

        fun blocker(store: EnvironmentCapabilityStore, component: AndroidToolchainComponent, licenseAccepted: Boolean,
                    abi: String, pageSize: Long, space: Long): String? = when {
            !licenseAccepted -> "LICENSE_REQUIRED"
            !AndroidToolchainManifest.supports(component, store.distribution, abi, pageSize) -> "UNSUPPORTED_HOST"
            !AlpineEnvironmentPaths.commonToolsReady(store.root.path) -> "TOOLS_REQUIRED"
            component == AndroidToolchainComponent.NATIVE && store.read("android_native").state == "ABSENT" &&
                store.read("android_build").state != "PASSED" -> "BUILD_REQUIRED"
            component == AndroidToolchainComponent.BUILD && store.read("android_native").state != "ABSENT" -> "REPAIR_NATIVE_INSTEAD"
            space < requiredBytes(component) -> "SPACE_REQUIRED"
            else -> null
        }

        // Only the current link is switched. Component records and tools move together.
        fun activation(version: String, native: Boolean, home: String = "/opt/xiaole/android", bin: String = "/usr/local/bin"): String {
            require(version.matches(Regex("[a-zA-Z0-9_-][a-zA-Z0-9_.-]*")))
            return """
                set -eu
                cd ${shellQuote(home)}
                ${shellQuote("./versions/$version/xiaole-android.py")} doctor ${if (native) "--native" else ""}
                mkdir -p ${shellQuote(bin)}
                command_path=${shellQuote("$bin/xiaole-android")}
                target=${shellQuote("$home/current/xiaole-android.py")}
                if [ -L "${'$'}command_path" ]; then
                    [ "${'$'}(readlink "${'$'}command_path")" = "${'$'}target" ] || exit 72
                else
                    ln -sT "${'$'}target" "${'$'}command_path"
                fi
                ln -sT versions/$version .next-$version
                mv -Tf .next-$version current
            """.trimIndent()
        }

        suspend fun stageSdk(files: Map<String, File>, staging: File) {
            val sdk = File(staging, "sdk")
            suspend fun unpack(id: String, destination: File, size: Long, prefix: String, links: Boolean = false,
                               include: (String) -> Boolean = { true }) {
                AndroidToolchainArchive.extract(files.getValue(id), destination, size, allowLinks = links) { name ->
                    if (!name.startsWith(prefix)) null else name.removePrefix(prefix).takeIf { it.isNotEmpty() && include(it) }
                }
            }
            unpack("platform", File(sdk, "platforms/android-${AndroidToolchainManifest.sdkApi}"), 128L shl 20, "android-36/")
            unpack("cmdline-tools", File(sdk, "cmdline-tools/24.0"), 192L shl 20, "cmdline-tools/")
            val tools = File(sdk, "build-tools/${AndroidToolchainManifest.buildToolsVersion}")
            val javaFiles = setOf("d8", "apksigner", "lib/d8.jar", "lib/apksigner.jar", "source.properties", "NOTICE.txt", "core-lambda-stubs.jar")
            unpack("build-tools", tools, 32L shl 20, "android-37.0/", include = javaFiles::contains)
            val arm = File(staging, "arm64")
            val binaries = setOf("aapt", "aapt2", "aidl", "dexdump", "split-select", "zipalign")
            unpack("build-tools-arm64", arm, 24L shl 20, "build-tools/", include = binaries::contains)
            for (name in binaries) Files.move(File(arm, name).toPath(), File(tools, name).toPath())
            Files.delete(arm.toPath())
            if ("ndk" in files) {
                val ndk = File(sdk, "ndk/${AndroidToolchainManifest.ndkVersion}")
                unpack("ndk", ndk, 2304L shl 20, "android-ndk-r31-beta1/", true)
                // AGP 9.5.2 looks for strip under this host tag even on Linux ARM64.
                val hosts = File(ndk, "toolchains/llvm/prebuilt").toPath()
                val strip = hosts.resolve("linux-arm64/bin/llvm-strip")
                check(Files.isExecutable(strip)) { "STRIP_UNAVAILABLE" }
                val alias = Files.createDirectories(hosts.resolve("linux-x86_64/bin"))
                Files.createSymbolicLink(alias.resolve("llvm-strip"), alias.relativize(strip))
            }
        }
    }
}
