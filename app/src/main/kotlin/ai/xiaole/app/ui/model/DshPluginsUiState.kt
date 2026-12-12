package ai.xiaole.app.ui.model

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ai.xiaole.app.R
import androidx.compose.runtime.Immutable

@Immutable
data class DshPluginsUiState(
    val currentProfile: String = "web",
    val hostStatus: DshHostStatus = DshHostStatus.Unknown,
    val plugins: List<DshPluginItemUi> = emptyList(),
    val isLoadingHost: Boolean = false,
    val isLoadingPlugins: Boolean = false,
    val isInstalling: Boolean = false,
    val busyPluginPackage: String? = null,
    val dshProcess: DshProcessUi? = null,
    val installSource: DshInstallSourceUi? = null,
    val confirmInstall: DshConfirmInstallUi? = null,
    val confirmUninstall: DshPluginItemUi? = null,
    val pluginDetail: DshPluginItemUi? = null,
    val error: DshErrorUi? = null,
)

@Immutable
sealed interface DshHostStatus {
    data object Unknown : DshHostStatus
    data object NotReady : DshHostStatus
    data class EnvironmentNotReady(val message: String) : DshHostStatus
    data class DependencyMissing(val profiles: List<String>) : DshHostStatus
    data object Preparing : DshHostStatus
    data class Ready(
        val linuxDistribution: String,
        val executionBoundary: String,
        val nodeVersion: String?,
        val dshVersion: String?,
        val pnpmVersion: String?,
    ) : DshHostStatus
    data class Failed(val profile: String, val stage: String, val error: String) : DshHostStatus
}

@Immutable
data class DshPluginItemUi(
    val packageName: String,
    val name: String,
    val version: String,
    val description: String,
    val source: DshPluginSource,
    val enabled: Boolean,
    val hasBundle: Boolean,
    val hasClient: Boolean,
    val nodeEngine: String?,
    val bundleFiles: List<String>,
    val clientPlatform: String?,
    val clientEntry: String?,
    val clientInjects: List<String>,
    val marketVersion: String? = null,
    val marketRepository: String? = null,
    val marketStars: Long = 0,
    val marketForks: Long = 0,
    val marketFeatures: List<String> = emptyList(),
    val marketVerification: String? = null,
    val updateAvailable: Boolean = false,
)

@Immutable
sealed interface DshPluginSource {
    data class Npm(val packageName: String) : DshPluginSource
    data class GitHub(val repo: String, val ref: String?) : DshPluginSource
    data class Git(val url: String, val ref: String?) : DshPluginSource
    data class Local(val path: String) : DshPluginSource
}

@Immutable
data class DshProcessUi(
    val profile: String,
    val isAlive: Boolean,
    val startedAt: Long,
)

@Immutable
data class DshInstallSourceUi(
    val type: DshInstallType,
    val source: String,
    val manifest: DshManifestPreviewUi?,
)

@Immutable
enum class DshInstallType {
    NPM, GITHUB, GIT, LOCAL
}

@Immutable
data class DshManifestPreviewUi(
    val name: String,
    val version: String,
    val description: String,
    val hasBundle: Boolean,
    val hasClient: Boolean,
)

@Immutable
data class DshConfirmInstallUi(
    val source: String,
    val manifest: DshManifestPreviewUi?,
)

@Immutable
data class DshErrorUi(
    val id: Long,
    val title: String,
    val message: String,
    val code: DshErrorCode?,
)

@Immutable
enum class DshErrorCode {
    INVALID_PACKAGE,
    MISSING_FIELD,
    MISSING_DSH_DECLARATION,
    INVALID_DSH_DECLARATION,
    ENTRY_NOT_FOUND,
    UNSAFE_PATH,
    UNSUPPORTED_NODE_ENGINE,
    INSTALL_FAILED,
    RUNTIME_ERROR,
}

@Composable
internal fun DshPluginItemUi.localizedPluginType(): String = when {
    hasBundle && hasClient -> stringResource(R.string.dsh_plugin_type_both)
    hasBundle -> stringResource(R.string.dsh_plugin_type_bundle)
    hasClient -> stringResource(R.string.dsh_plugin_type_client)
    else -> stringResource(R.string.dsh_plugin_type_unknown)
}

@Composable
internal fun DshPluginSource.localizedDisplayText(): String = when (this) {
    is DshPluginSource.Npm -> stringResource(R.string.dsh_source_npm, packageName)
    is DshPluginSource.GitHub -> stringResource(R.string.dsh_source_github, repo, ref?.let { "@$it" } ?: "")
    is DshPluginSource.Git -> stringResource(R.string.dsh_source_git, url, ref?.let { "@$it" } ?: "")
    is DshPluginSource.Local -> stringResource(R.string.dsh_source_local, path.substringAfterLast('/'))
}
