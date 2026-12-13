package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.attribute.BasicFileAttributes
import java.util.Properties

internal data class CapabilityCheck(val id: String, val state: String, val summary: String = "", val time: Long = 0)

internal fun File.writeProperties(values: Properties) {
    val folder = requireNotNull(parentFile)
    require(folder.mkdirs() || folder.isDirectory)
    val temp = File.createTempFile("env-", ".tmp", folder)
    try {
        temp.outputStream().use { values.store(it, null); it.fd.sync() }
        Files.move(temp.toPath(), toPath(), ATOMIC_MOVE)
    } finally { temp.delete() }
}

internal class EnvironmentCapabilityStore(val root: File, val distribution: LinuxDistribution) {
    val backend = LinuxEnvironmentPaths.backendOf(root.absolutePath)
    private val folder = File(root.parentFile, "environment-state/${distribution.wireName}-${backend.wireName}")
    private fun marker(id: String): File = File(root, when (id) {
        "base" -> LinuxEnvironmentPaths.READY_MARKER
        "common_tools" -> AlpineEnvironmentPaths.COMMON_TOOLS_MARKER
        "apk_analysis" -> AlpineEnvironmentPaths.APK_ANALYSIS_MARKER
        "android_build", "android_native" -> "opt/xiaole/android/current/$id.ready"
        else -> LinuxPackageProfiles.ALL.single { it.id == id }.markerName
    })

    private fun identity(file: File): String {
        val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, java.nio.file.LinkOption.NOFOLLOW_LINKS)
        require(attrs.isRegularFile)
        return "${attrs.fileKey()}:${attrs.lastModifiedTime()}:${attrs.size()}"
    }

    private fun fingerprint(id: String): String {
        val rev = when (id) {
            "common_tools" -> AlpineEnvironmentPaths.TOOLSET_REVISION
            "apk_analysis" -> AlpineEnvironmentPaths.APK_ANALYSIS_REVISION
            else -> LinuxPackageProfiles.ALL.find { it.id == id }?.revision ?: 1
        }
        return "${root.absolutePath}:${identity(marker("base"))}:${identity(marker(id))}:$rev"
    }

    fun read(id: String): CapabilityCheck {
        if (!marker("base").isFile || !marker(id).isFile) return CapabilityCheck(id, "ABSENT")
        if (id == "android_build" || id == "android_native") {
            val valid = runCatching {
                val file = marker(id)
                require(file.length() in 1..4096 && !Files.isSymbolicLink(file.toPath()))
                val props = Properties().apply { file.inputStream().use { load(it) } }
                distribution == LinuxDistribution.DEBIAN && props["backend"] == backend.wireName &&
                    props["bundle"] == AndroidToolchainManifest.bundleId
            }.getOrDefault(false)
            if (!valid) return CapabilityCheck(id, "STALE")
        }
        val record = File(folder, id)
        if (!record.isFile) return CapabilityCheck(id, "NOT_CHECKED")
        return runCatching {
            val props = Properties().apply { record.inputStream().use { load(it) } }
            if (props["identity"] != fingerprint(id)) CapabilityCheck(id, "STALE")
            else CapabilityCheck(id, if (props["passed"] == "true") "PASSED" else "FAILED",
                props.getProperty("summary"), props.getProperty("time").toLong())
        }.getOrElse { CapabilityCheck(id, "NOT_CHECKED", "RECORD_INVALID") }
    }

    fun record(id: String, passed: Boolean, summary: String) {
        val identity = fingerprint(id)
        File(folder, id).writeProperties(Properties().apply {
            setProperty("identity", identity)
            setProperty("passed", passed.toString())
            setProperty("summary", summary.take(180))
            setProperty("time", System.currentTimeMillis().toString())
        })
    }

    fun installed() = (listOf("base", "common_tools", "apk_analysis", "android_build", "android_native") +
        LinuxPackageProfiles.ALL.map { it.id }).map(::read).filter { it.state != "ABSENT" }
}
