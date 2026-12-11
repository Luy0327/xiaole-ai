package ai.xiaole.app.agent.plugin.dsh

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal class DshPluginProfileManifestEditor {
    fun setBundleEnabled(profileDirectory: File, packageName: String, enabled: Boolean): Boolean {
        require(packageName.isNotBlank()) { "package name must not be blank" }
        val profile = profileDirectory.canonicalFile
        require(profile.isDirectory && !Files.isSymbolicLink(profile.toPath())) {
            "DSH profile directory is not available"
        }
        val manifestFile = File(profile, "package.json")
        require(manifestFile.isFile && !Files.isSymbolicLink(manifestFile.toPath())) {
            "DSH profile package.json is not available"
        }
        val manifest = JSONObject(manifestFile.readText(StandardCharsets.UTF_8))
        val dsh = manifest.optJSONObject("dsh") ?: JSONObject().also { manifest.put("dsh", it) }
        val profileConfig = dsh.optJSONObject("profile")
            ?: JSONObject().also { dsh.put("profile", it) }
        val bundles = profileConfig.optJSONArray("bundles")
            ?: JSONArray().also { profileConfig.put("bundles", it) }
        val current = buildList {
            for (index in 0 until bundles.length()) {
                val name = bundles.optString(index).trim()
                if (name.isNotEmpty()) add(name)
            }
        }
        val next = if (enabled) {
            if (packageName in current) current else current + packageName
        } else {
            current.filterNot { it == packageName }
        }
        if (next == current) return false
        val replacement = JSONArray()
        next.forEach(replacement::put)
        profileConfig.put("bundles", replacement)
        writeAtomically(manifestFile, manifest.toString())
        return true
    }

    private fun writeAtomically(target: File, content: String) {
        val temporary = File(target.parentFile, ".${target.name}.${UUID.randomUUID()}.tmp")
        try {
            temporary.writeText(content, StandardCharsets.UTF_8)
            if (!temporary.renameTo(target)) throw IllegalStateException("Cannot update DSH profile manifest")
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }
}
