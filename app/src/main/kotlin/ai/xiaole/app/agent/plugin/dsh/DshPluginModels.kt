package ai.xiaole.app.agent.plugin.dsh

import java.io.File

internal enum class DshPluginManifestErrorCode {
    INVALID_PACKAGE,
    MISSING_FIELD,
    MISSING_DSH_DECLARATION,
    INVALID_DSH_DECLARATION,
    ENTRY_NOT_FOUND,
    UNSAFE_PATH,
    UNSUPPORTED_NODE_ENGINE,
}

internal class DshPluginManifestException(
    val code: DshPluginManifestErrorCode,
    override val message: String,
) : IllegalArgumentException(message)

internal data class DshPluginBundleDeclaration(
    val patchFiles: List<String>,
)

internal data class DshPluginClientDeclaration(
    val platform: String,
    val inject: List<String>,
    val entry: String,
)

internal data class DshPluginManifest(
    val packageRoot: File,
    val name: String,
    val version: String,
    val description: String,
    val main: String?,
    val nodeRequirement: String?,
    val bundle: DshPluginBundleDeclaration?,
    val client: DshPluginClientDeclaration?,
)
