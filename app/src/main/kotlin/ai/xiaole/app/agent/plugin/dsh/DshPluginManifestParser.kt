package ai.xiaole.app.agent.plugin.dsh

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject

internal class DshPluginManifestParser(
    private val supportedNodeMajor: Int,
) {
    fun parse(packageRoot: File): DshPluginManifest {
        val root = canonicalRoot(packageRoot)
        val packageJson = File(root, "package.json")
        val json = readJson(packageJson)
        val name = requiredString(json, "name")
        val version = requiredString(json, "version")
        val dsh = json.optJSONObject("dsh") ?: fail(
            DshPluginManifestErrorCode.MISSING_DSH_DECLARATION,
            "package.json does not declare a DSH plugin",
        )
        val bundle = dsh.optJSONObject("bundle")?.let { parseBundle(root, it) }
        val client = dsh.optJSONObject("client")?.let { parseClient(root, json, it) }
        if (bundle == null && client == null) {
            fail(
                DshPluginManifestErrorCode.INVALID_DSH_DECLARATION,
                "dsh must declare bundle or client",
            )
        }

        val main = json.optString("main").trim().takeIf { it.isNotEmpty() }
        if (bundle != null) {
            val mainPath = main ?: fail(
                DshPluginManifestErrorCode.MISSING_FIELD,
                "bundle plugin must declare main",
            )
            resolveEntry(root, mainPath)
        } else if (main != null) {
            resolveEntry(root, main)
        }

        val nodeRequirement = json.optJSONObject("engines")
            ?.optString("node")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (nodeRequirement != null && !supportsNode(nodeRequirement)) {
            fail(
                DshPluginManifestErrorCode.UNSUPPORTED_NODE_ENGINE,
                "Node engine requirement is not supported by Node $supportedNodeMajor: $nodeRequirement",
            )
        }

        return DshPluginManifest(
            packageRoot = root,
            name = name,
            version = version,
            description = json.optString("description").trim(),
            main = main,
            nodeRequirement = nodeRequirement,
            bundle = bundle,
            client = client,
        )
    }

    private fun canonicalRoot(packageRoot: File): File {
        val root = runCatching { packageRoot.canonicalFile }.getOrElse {
            fail(DshPluginManifestErrorCode.INVALID_PACKAGE, "Cannot resolve package root")
        }
        if (!root.isDirectory) {
            fail(DshPluginManifestErrorCode.INVALID_PACKAGE, "Package root must be a real directory")
        }
        return root
    }

    private fun readJson(packageJson: File): JSONObject {
        if (!packageJson.isFile || Files.isSymbolicLink(packageJson.toPath())) {
            fail(DshPluginManifestErrorCode.INVALID_PACKAGE, "package.json is missing")
        }
        val content = runCatching { packageJson.readText(StandardCharsets.UTF_8) }.getOrElse {
            fail(DshPluginManifestErrorCode.INVALID_PACKAGE, "package.json cannot be read")
        }
        return runCatching { JSONObject(content) }.getOrElse {
            fail(DshPluginManifestErrorCode.INVALID_PACKAGE, "package.json is not valid JSON")
        }
    }

    private fun parseBundle(root: File, bundle: JSONObject): DshPluginBundleDeclaration {
        val rawPatch = bundle.opt("patch") ?: fail(
            DshPluginManifestErrorCode.MISSING_FIELD,
            "dsh.bundle.patch is required",
        )
        val patches = when (rawPatch) {
            is String -> listOf(rawPatch)
            is JSONArray -> buildList {
                for (index in 0 until rawPatch.length()) {
                    val value = rawPatch.optString(index).trim()
                    if (value.isEmpty()) {
                        fail(
                            DshPluginManifestErrorCode.INVALID_DSH_DECLARATION,
                            "dsh.bundle.patch contains an empty path",
                        )
                    }
                    add(value)
                }
            }
            else -> fail(
                DshPluginManifestErrorCode.INVALID_DSH_DECLARATION,
                "dsh.bundle.patch must be a string or an array",
            )
        }
        if (patches.isEmpty()) {
            fail(
                DshPluginManifestErrorCode.INVALID_DSH_DECLARATION,
                "dsh.bundle.patch must not be empty",
            )
        }
        return DshPluginBundleDeclaration(patches.map { resolveEntry(root, it) })
    }

    private fun parseClient(
        root: File,
        packageJson: JSONObject,
        client: JSONObject,
    ): DshPluginClientDeclaration {
        val platform = client.optString("platform").trim()
        if (platform != "web") {
            fail(
                DshPluginManifestErrorCode.INVALID_DSH_DECLARATION,
                "dsh.client.platform must be web",
            )
        }
        val inject = parseStringArray(client.opt("inject"), "dsh.client.inject")
        val exports = packageJson.optJSONObject("exports") ?: fail(
            DshPluginManifestErrorCode.ENTRY_NOT_FOUND,
            "client plugin must export ./client",
        )
        val rawEntry = exports.opt("./client") ?: fail(
            DshPluginManifestErrorCode.ENTRY_NOT_FOUND,
            "client plugin must export ./client",
        )
        val entry = when (rawEntry) {
            is String -> rawEntry
            is JSONObject -> listOf("default", "import", "require")
                .firstNotNullOfOrNull { key -> rawEntry.optString(key).trim().takeIf(String::isNotEmpty) }
                ?: fail(
                    DshPluginManifestErrorCode.ENTRY_NOT_FOUND,
                    "exports./client has no supported entry",
                )
            else -> fail(
                DshPluginManifestErrorCode.INVALID_DSH_DECLARATION,
                "exports./client must be a string or condition map",
            )
        }
        return DshPluginClientDeclaration(
            platform = platform,
            inject = inject,
            entry = resolveEntry(root, entry),
        )
    }

    private fun parseStringArray(raw: Any?, field: String): List<String> {
        if (raw == null || raw == JSONObject.NULL) return emptyList()
        val values = raw as? JSONArray ?: fail(
            DshPluginManifestErrorCode.INVALID_DSH_DECLARATION,
            "$field must be an array",
        )
        return buildList {
            for (index in 0 until values.length()) {
                val value = values.optString(index).trim()
                if (value.isEmpty()) {
                    fail(
                        DshPluginManifestErrorCode.INVALID_DSH_DECLARATION,
                        "$field contains an empty value",
                    )
                }
                add(value)
            }
        }
    }

    private fun resolveEntry(root: File, rawPath: String): String {
        var path = rawPath.trim()
        while (path.startsWith("./")) path = path.removePrefix("./")
        if (
            path.isEmpty() || path.startsWith('/') || path.startsWith('\\') ||
            path.contains('\\') || path.contains('\u0000') || path.any(Char::isISOControl)
        ) {
            fail(DshPluginManifestErrorCode.UNSAFE_PATH, "Unsafe package path: $rawPath")
        }
        val segments = path.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
            fail(DshPluginManifestErrorCode.UNSAFE_PATH, "Unsafe package path: $rawPath")
        }
        val target = runCatching { File(root, path).canonicalFile }.getOrElse {
            fail(DshPluginManifestErrorCode.UNSAFE_PATH, "Unsafe package path: $rawPath")
        }
        if (!target.toPath().startsWith(root.toPath()) || target == root) {
            fail(DshPluginManifestErrorCode.UNSAFE_PATH, "Unsafe package path: $rawPath")
        }
        if (!target.isFile || hasSymbolicLinkComponent(root, target)) {
            fail(DshPluginManifestErrorCode.ENTRY_NOT_FOUND, "Package entry not found: $rawPath")
        }
        return root.toPath().relativize(target.toPath()).toString().replace(File.separatorChar, '/')
    }

    private fun hasSymbolicLinkComponent(root: File, target: File): Boolean {
        var current = root
        val relative = root.toPath().relativize(target.toPath())
        for (segment in relative) {
            current = File(current, segment.toString())
            if (Files.isSymbolicLink(current.toPath())) return true
        }
        return false
    }

    private fun supportsNode(requirement: String): Boolean {
        return requirement.split("||").any { alternative ->
            alternative.trim().split(Regex("\\s+")).filter(String::isNotEmpty).all(::supportsNodeToken)
        }
    }

    private fun supportsNodeToken(token: String): Boolean {
        val match = NODE_RANGE.matchEntire(token) ?: return false
        val operator = match.groupValues[1]
        val major = match.groupValues[2].toIntOrNull() ?: return false
        return when (operator) {
            ">=" -> supportedNodeMajor >= major
            ">" -> supportedNodeMajor > major
            "<=" -> supportedNodeMajor <= major
            "<" -> supportedNodeMajor < major
            "^", "~", "=", "" -> supportedNodeMajor == major
            else -> false
        }
    }

    private fun requiredString(json: JSONObject, key: String): String {
        val value = json.optString(key).trim()
        if (value.isEmpty()) {
            fail(DshPluginManifestErrorCode.MISSING_FIELD, "$key is required")
        }
        return value
    }

    private fun fail(code: DshPluginManifestErrorCode, message: String): Nothing =
        throw DshPluginManifestException(code, message)

    private companion object {
        val NODE_RANGE = Regex("^(>=|<=|>|<|\\^|~|=)?(\\d+)(?:\\.\\d+)?(?:\\.\\d+)?$")
    }
}
