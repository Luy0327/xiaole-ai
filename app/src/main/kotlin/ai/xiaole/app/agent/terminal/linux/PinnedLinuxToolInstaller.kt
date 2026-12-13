package ai.xiaole.app.agent.terminal.linux

import android.content.Context
import android.os.Build
import ai.xiaole.app.core.AndroidAgentLogger
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.TerminalEnvironment
import ai.xiaole.app.agent.terminal.shellQuote
import ai.xiaole.app.agent.terminal.terminalEnvironment

internal enum class ManagedLinuxTool {
    UV,
    NODE,
}

internal class PinnedLinuxToolInstaller(
    private val context: Context,
) {
    private val downloader = VerifiedArtifactDownloader()

    suspend fun install(
        tool: ManagedLinuxTool,
        distribution: LinuxDistribution,
        rootfs: File,
        environmentKey: EnvironmentKey? = null,
        operation: EnvironmentInstallOperation = EnvironmentInstallOperation.INSTALL,
        onActivating: suspend () -> Unit = {},
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Boolean {
        val artifact = PinnedLinuxToolArtifacts.artifactFor(
            tool = tool,
            distribution = distribution,
            abis = Build.SUPPORTED_ABIS.toList(),
        ) ?: return false
        val archive = File(context.cacheDir, "linux-installer/profiles/${artifact.fileName}.download")
        return try {
            onProgress(0, artifact.sizeBytes)
            if (!downloader.download(artifact, archive, onProgress)) return false
            coroutineContext.ensureActive()
            val key = environmentKey ?: EnvironmentCapabilityStore(
                File(context.filesDir, "environment-state"),
            ).resolveKey(distribution, LinuxEnvironmentPaths.backendOf(rootfs.absolutePath), rootfs.absolutePath)
            activate(tool, artifact, archive, rootfs, key, operation, onActivating)
        } catch (_: java.io.IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } finally {
            archive.delete()
        }
    }

    private suspend fun activate(
        tool: ManagedLinuxTool,
        artifact: VerifiedArtifact,
        archive: File,
        rootfs: File,
        key: EnvironmentKey,
        operation: EnvironmentInstallOperation,
        onActivating: suspend () -> Unit,
    ): Boolean {
        val name = tool.name.lowercase()
        val versionDir = managedVersionDirectory(name, artifact.version, operation)
        val hostVersionDir = File(rootfs, versionDir.removePrefix("/"))
        val targetPrepared = when (key.backend) {
            LinuxExecutionBackend.PROOT -> prepareRootlessVersion(tool, artifact, archive, hostVersionDir, rootfs)
            LinuxExecutionBackend.CHROOT -> prepareRootVersion(tool, artifact, archive, hostVersionDir, rootfs)
        }
        if (!targetPrepared) return false

        onActivating()
        coroutineContext.ensureActive()
        val activation = ManagedComponentActivation.forContext(context)
        val result = activation.activate(key, name, versionDir) { candidate ->
            verifyVersion(tool, artifact, candidate, key)
        }
        AndroidAgentLogger.info(
            "Managed Linux tool action=activate tool=$name version=${artifact.version} " +
                "outcome=${if (result.success) "succeeded" else "failed"} reason=${result.reasonCode ?: "none"}",
        )
        return result.success
    }

    private suspend fun prepareRootlessVersion(
        tool: ManagedLinuxTool,
        artifact: VerifiedArtifact,
        archive: File,
        target: File,
        rootfs: File,
    ): Boolean {
        if (target.isDirectory) return true
        val parent = target.parentFile ?: return false
        if (!parent.mkdirs() && !parent.isDirectory) return false
        val staging = File(parent, "${target.name}.installing")
        return try {
            if (staging.exists() && !staging.deleteRecursively()) return false
            RootlessLinuxInstaller.extract(archive, staging, xz = tool == ManagedLinuxTool.NODE, stripComponents = 1)
            coroutineContext.ensureActive()
            if (tool == ManagedLinuxTool.NODE) {
                File(staging, "lib/node_modules/npm/npmrc").appendText("\nprefix=/usr/local\n")
            }
            if (target.exists() || !staging.renameTo(target)) return false
            true
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private suspend fun prepareRootVersion(
        tool: ManagedLinuxTool,
        artifact: VerifiedArtifact,
        archive: File,
        target: File,
        rootfs: File,
    ): Boolean {
        if (target.isDirectory) return true
        val staging = File(target.parentFile, "${target.name}.installing")
        val command = """
            ${AndroidBusyBox.discoveryScript()}
            [ -n "${'$'}xiaole_busybox" ] || exit 127
            xiaole_archive=${shellQuote(archive.absolutePath)}
            xiaole_staging=${shellQuote(staging.absolutePath)}
            xiaole_target=${shellQuote(target.absolutePath)}
            "${'$'}xiaole_busybox" mkdir -p ${shellQuote(target.parentFile!!.absolutePath)} || exit 66
            if "${'$'}xiaole_busybox" [ -d "${'$'}xiaole_target" ]; then exit 0; fi
            "${'$'}xiaole_busybox" rm -rf "${'$'}xiaole_staging"
            "${'$'}xiaole_busybox" mkdir -p "${'$'}xiaole_staging" || exit 66
            if [ "${tool.name}" = "NODE" ]; then
              "${'$'}xiaole_busybox" tar -xJf "${'$'}xiaole_archive" -C "${'$'}xiaole_staging" --strip-components=1 || exit 67
            else
              "${'$'}xiaole_busybox" tar -xzf "${'$'}xiaole_archive" -C "${'$'}xiaole_staging" --strip-components=1 || exit 67
            fi
            if [ "${tool.name}" = "NODE" ]; then
              printf '\nprefix=/usr/local\n' >> "${'$'}xiaole_staging/lib/node_modules/npm/npmrc" || exit 68
            fi
            "${'$'}xiaole_busybox" mv "${'$'}xiaole_staging" "${'$'}xiaole_target" || exit 69
        """.trimIndent()
        val result = InstallerShellRunner.run(
            command = command,
            timeoutSeconds = 180,
            environment = TerminalEnvironment.ANDROID,
            identity = "root",
        )
        return result.exitCode == 0 && target.isDirectory
    }

    private suspend fun verifyVersion(
        tool: ManagedLinuxTool,
        artifact: VerifiedArtifact,
        guestPath: String,
        key: EnvironmentKey,
    ): Boolean {
        val command = managedToolVerificationCommand(tool, guestPath)
        val result = InstallerShellRunner.run(
            command = command,
            timeoutSeconds = 15,
            environment = key.distribution.terminalEnvironment,
            linuxRootfsPath = key.rootfsPath,
            identity = if (key.backend == LinuxExecutionBackend.PROOT) "user" else "root",
        )
        if (result.exitCode != 0) return false
        val output = result.output
        return when (tool) {
            ManagedLinuxTool.UV -> output.contains(artifact.version)
            ManagedLinuxTool.NODE -> output.lineSequence().firstOrNull()?.trim()?.trimStart('v') == artifact.version
        }
    }

}

internal fun managedToolVerificationCommand(tool: ManagedLinuxTool, guestPath: String): String = when (tool) {
    ManagedLinuxTool.UV -> "test -x ${shellQuote("$guestPath/uv")} && ${shellQuote("$guestPath/uv")} --version"
    ManagedLinuxTool.NODE -> "export PATH=${shellQuote("$guestPath/bin")}:\"${'$'}PATH\"; test -x ${shellQuote("$guestPath/bin/node")} && ${shellQuote("$guestPath/bin/node")} --version && ${shellQuote("$guestPath/bin/npm")} --version && ${shellQuote("$guestPath/bin/npx")} --version"
}

internal object PinnedLinuxToolArtifacts {
    private const val UV_VERSION = "0.12.7"
    internal const val NODE_VERSION = "26.8.1"
    private const val GITHUB_PROXY_PREFIX = "https://gh-proxy.com/"

    fun artifactFor(
        tool: ManagedLinuxTool,
        distribution: LinuxDistribution,
        abis: List<String>,
    ): VerifiedArtifact? = when (tool) {
        ManagedLinuxTool.UV -> uvArtifact(distribution, abis)
        ManagedLinuxTool.NODE -> nodeArtifact(distribution, abis)
    }

    private fun uvArtifact(
        distribution: LinuxDistribution,
        abis: List<String>,
    ): VerifiedArtifact? {
        val libc = if (distribution == LinuxDistribution.ALPINE) "musl" else "gnu"
        return abis.firstNotNullOfOrNull { abi ->
            when (abi) {
                "arm64-v8a" -> uvArtifact(
                    architecture = "aarch64",
                    libc = libc,
                    sha256 = if (libc == "musl") {
                        "6dcf60e3c085de88ace3671b949ca99f0652be561ff5627f0d21394140f041db"
                    } else {
                        "66393193038dd7eb108abd7a218d9cec04ac70ab98242b0720fa94de19223b7c"
                    },
                    sizeBytes = if (libc == "musl") 20_492_921L else 18_594_128L,
                )
                "x86_64" -> uvArtifact(
                    architecture = "x86_64",
                    libc = libc,
                    sha256 = if (libc == "musl") {
                        "3d64d44ed67da7908dc7f5c4d64ebb44bad326fa17f8a0a52fc9a7793017bbe1"
                    } else {
                        "788f18abea7c5f55d6216e4f5613fd89d4d59b631efeec117b2b07fe72f1da21"
                    },
                    sizeBytes = if (libc == "musl") 22_282_878L else 19_419_908L,
                )
                else -> null
            }
        }
    }

    private fun uvArtifact(
        architecture: String,
        libc: String,
        sha256: String,
        sizeBytes: Long,
    ): VerifiedArtifact {
        val fileName = "uv-$architecture-unknown-linux-$libc.tar.gz"
        val officialUrl = "https://github.com/astral-sh/uv/releases/download/$UV_VERSION/$fileName"
        return VerifiedArtifact(
            id = "uv-$architecture-$libc",
            version = UV_VERSION,
            fileName = fileName,
            url = officialUrl,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            preferredUrls = listOf(GITHUB_PROXY_PREFIX + officialUrl),
        )
    }

    private fun nodeArtifact(
        distribution: LinuxDistribution,
        abis: List<String>,
    ): VerifiedArtifact? {
        if (distribution != LinuxDistribution.DEBIAN) return null
        return abis.firstNotNullOfOrNull { abi ->
            when (abi) {
                "arm64-v8a" -> nodeArtifact(
                    architecture = "arm64",
                    sha256 = "23c1b4d19e2f12a7d06fe8aa3d6e0e4923cf77a47e13c5ccdf32fadaa33960f2",
                    sizeBytes = 32_709_132L,
                )
                "x86_64" -> nodeArtifact(
                    architecture = "x64",
                    sha256 = "3e301118d7df53d563b7e96c1617545f26e2f76f9724be668d6cab65c15dda5d",
                    sizeBytes = 33_703_524L,
                )
                else -> null
            }
        }
    }

    private fun nodeArtifact(
        architecture: String,
        sha256: String,
        sizeBytes: Long,
    ): VerifiedArtifact {
        val fileName = "node-v$NODE_VERSION-linux-$architecture.tar.xz"
        return VerifiedArtifact(
            id = "node-$architecture",
            version = NODE_VERSION,
            fileName = fileName,
            url = "https://nodejs.org/download/release/v$NODE_VERSION/$fileName",
            sha256 = sha256,
            sizeBytes = sizeBytes,
            preferredUrls = listOf("https://cdn.npmmirror.com/binaries/node/v$NODE_VERSION/$fileName"),
        )
    }
}
