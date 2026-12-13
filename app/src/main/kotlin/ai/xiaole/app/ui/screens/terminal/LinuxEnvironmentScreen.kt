package ai.xiaole.app.ui.screens.terminal

import android.content.Context
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.agent.terminal.linux.AlpineEnvironmentInstaller
import ai.xiaole.app.agent.terminal.linux.AndroidToolchainInstaller
import ai.xiaole.app.agent.terminal.linux.AndroidToolchainComponent
import ai.xiaole.app.agent.terminal.linux.AlpineEnvironmentState
import ai.xiaole.app.agent.terminal.linux.AlpineInstallProgress
import ai.xiaole.app.agent.terminal.linux.AlpineInstallResult
import ai.xiaole.app.agent.terminal.linux.AlpineInstallStage
import ai.xiaole.app.agent.terminal.linux.ApkAnalysisInstallProgress
import ai.xiaole.app.agent.terminal.linux.ApkAnalysisInstallResult
import ai.xiaole.app.agent.terminal.linux.ApkAnalysisInstallStage
import ai.xiaole.app.agent.terminal.linux.DebianEnvironmentInstaller
import ai.xiaole.app.agent.terminal.linux.DebianEnvironmentState
import ai.xiaole.app.agent.terminal.linux.DebianInstallProgress
import ai.xiaole.app.agent.terminal.linux.DebianInstallResult
import ai.xiaole.app.agent.terminal.linux.DebianInstallStage
import ai.xiaole.app.agent.terminal.linux.LinuxApkAnalysisInstaller
import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfile
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfileInstaller
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfiles
import ai.xiaole.app.agent.terminal.linux.PackageProfileInstallProgress
import ai.xiaole.app.agent.terminal.linux.PackageProfileInstallResult
import ai.xiaole.app.agent.terminal.linux.PackageProfileInstallStage
import ai.xiaole.app.data.repository.LinuxEnvironmentSettingsRepository
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallCoordinator
import ai.xiaole.app.agent.terminal.linux.EnvironmentCapabilityStore
import ai.xiaole.app.agent.terminal.linux.EnvironmentDoctor
import ai.xiaole.app.agent.terminal.linux.EnvironmentNetworkDoctor
import ai.xiaole.app.agent.terminal.linux.LinuxEnvironmentPaths
import ai.xiaole.app.agent.terminal.linux.CapabilityCheck
import kotlinx.coroutines.withTimeout
import androidx.compose.runtime.produceState
import ai.xiaole.app.ui.state.rememberDeviceCapabilities
import ai.xiaole.app.ui.app.rememberExecutionNotificationRequest
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.navigation.AppRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference

private enum class InstallTarget {
    BASE,
    TOOLS,
    APK_ANALYSIS,
    PYTHON,
    NODE,
    SSH, NATIVE_DEPENDENCIES, CHECK, NETWORK, ANDROID_BUILD, ANDROID_NATIVE,
}

private data class PackageProfileUi(
    val target: InstallTarget,
    val profile: LinuxPackageProfile,
    @param:StringRes val titleRes: Int,
    @param:StringRes val summaryRes: Int,
    @param:StringRes val readyRes: Int,
    @param:StringRes val debianSummaryRes: Int = summaryRes,
    @param:StringRes val debianReadyRes: Int = readyRes,
)

private val packageProfileUis = listOf(
    PackageProfileUi(InstallTarget.NATIVE_DEPENDENCIES, LinuxPackageProfiles.NATIVE_DEPENDENCIES,
        R.string.env_native, R.string.env_native_info, R.string.env_native_info),
    PackageProfileUi(
        target = InstallTarget.PYTHON,
        profile = LinuxPackageProfiles.PYTHON,
        titleRes = R.string.linux_python_tools,
        summaryRes = R.string.linux_python_tools_summary,
        readyRes = R.string.linux_python_tools_ready,
        debianSummaryRes = R.string.linux_python_tools_summary_debian,
        debianReadyRes = R.string.linux_python_tools_ready_debian,
    ),
    PackageProfileUi(
        target = InstallTarget.NODE,
        profile = LinuxPackageProfiles.NODE,
        titleRes = R.string.linux_node_tools,
        summaryRes = R.string.linux_node_tools_summary,
        readyRes = R.string.linux_node_tools_ready,
    ),
    PackageProfileUi(
        target = InstallTarget.SSH,
        profile = LinuxPackageProfiles.SSH,
        titleRes = R.string.linux_ssh_tools,
        summaryRes = R.string.linux_ssh_tools_summary,
        readyRes = R.string.linux_ssh_tools_ready,
    ),
)

@Composable
internal fun LinuxEnvironmentScreen(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val appContext = context.applicationContext
    val capabilities = rememberDeviceCapabilities()
    val requestExecutionNotifications = rememberExecutionNotificationRequest()
    val coroutineScope = rememberCoroutineScope()
    val selectionFlow = remember(appContext) {
        LinuxEnvironmentSettingsRepository.selectedFlow(appContext)
    }
    val selectedDistribution by selectionFlow.collectAsStateWithLifecycle(initialValue = LinuxEnvironmentSettingsRepository.current(appContext),
    )
    val backendFlow = remember(appContext, selectedDistribution, capabilities.root.isGranted) {
        LinuxEnvironmentSettingsRepository.backendFlow(appContext, selectedDistribution)
    }
    val backend by backendFlow.collectAsStateWithLifecycle(initialValue = LinuxEnvironmentSettingsRepository.backend(appContext, selectedDistribution),
    )
    val requiresRoot = backend == LinuxExecutionBackend.CHROOT && !capabilities.root.isGranted
    val coordinator = remember(appContext) { EnvironmentInstallCoordinator.get(appContext) }
    val task by coordinator.task.collectAsStateWithLifecycle()
    val store = remember(selectedDistribution, backend) {
        EnvironmentCapabilityStore(LinuxEnvironmentPaths.rootfsDir(appContext, selectedDistribution, backend), selectedDistribution)
    }
    val root = store.root
    var pendingAndroid by remember(store) { mutableStateOf<AndroidToolchainComponent?>(null) }
    val busyTarget = task?.takeIf { it.running }?.let { InstallTarget.valueOf(it.component) }
    val activeProgress = task?.detail?.takeIf(String::isNotBlank)
    val resultMessage = task?.takeIf { !it.running && it.root == root.absolutePath }?.let {
        listOf(it.stage, it.detail).filter(String::isNotBlank).joinToString(" · ")
    }
    val checks by produceState(emptyList<CapabilityCheck>(), store, task?.running) {
        value = kotlinx.coroutines.withContext(Dispatchers.IO) { store.installed() }
    }
    val installer = remember(backend) { AlpineEnvironmentInstaller(appContext,
        fixedRootfs = LinuxEnvironmentPaths.rootfsDir(appContext, LinuxDistribution.ALPINE, backend)) }
    val debianInstaller = remember(backend) { DebianEnvironmentInstaller(appContext,
        fixedRootfs = LinuxEnvironmentPaths.rootfsDir(appContext, LinuxDistribution.DEBIAN, backend)) }
    val status = remember(installer, task?.running) { installer.status() }
    val debianStatus = remember(debianInstaller, task?.running) { debianInstaller.status() }
    val profiles = packageProfileUis.filter { selectedDistribution in it.profile.specs }
    val apkAnalysisReady = checks.any { it.id == "apk_analysis" }
    val selectedBaseReady = when (selectedDistribution) {
        LinuxDistribution.ALPINE -> status.state != AlpineEnvironmentState.NOT_INSTALLED
        LinuxDistribution.DEBIAN -> debianStatus.state != DebianEnvironmentState.NOT_INSTALLED
    }
    val selectedToolsReady = when (selectedDistribution) {
        LinuxDistribution.ALPINE -> status.state == AlpineEnvironmentState.READY
        LinuxDistribution.DEBIAN -> debianStatus.state == DebianEnvironmentState.READY
    }

    fun submit(target: InstallTarget, repair: Boolean = false, accepted: Boolean = false) {
        if (busyTarget != null || requiresRoot) return
        requestExecutionNotifications()
        val distribution = store.distribution
        coordinator.submit(root.absolutePath, target.name) { progress ->
            val doctor = EnvironmentDoctor(store)
            val id = when (target) {
                InstallTarget.TOOLS -> "common_tools"
                else -> target.name.lowercase()
            }
            when (target) {
                InstallTarget.NETWORK -> EnvironmentNetworkDoctor.diagnose(store)
                InstallTarget.ANDROID_BUILD, InstallTarget.ANDROID_NATIVE -> {
                    val component = if (target == InstallTarget.ANDROID_NATIVE) AndroidToolchainComponent.NATIVE else AndroidToolchainComponent.BUILD
                    AndroidToolchainInstaller(appContext, store).install(component, accepted) { update ->
                        val size = if (update.totalBytes > 0) " ${update.downloadedBytes.toReadableSize(appContext)} / ${update.totalBytes.toReadableSize(appContext)}" else ""
                        progress("${update.stage} ${update.artifact}$size")
                    }
                    val installed = if (component == AndroidToolchainComponent.NATIVE) listOf("android_build", "android_native") else listOf("android_build")
                    installed.joinToString { name ->
                        store.record(name, true, "doctor")
                        check(store.read(name).state == "PASSED") { "INVALID_INSTALL_RECORD" }
                        "$name · OK"
                    }
                }
                InstallTarget.CHECK -> withTimeout(240_000) {
                    val results = store.installed().map { progress(it.id); doctor.check(it.id) }
                    results.joinToString("\n") { "${it.id} · ${it.state} ${it.summary}" }
                }
                else -> {
                    val message = when (target) {
                        InstallTarget.BASE, InstallTarget.TOOLS -> if (distribution == LinuxDistribution.ALPINE) {
                            val notify: suspend (AlpineInstallProgress) -> Unit = { progress(it.summary(appContext)) }
                            val result = if (target == InstallTarget.BASE) installer.installBase(notify) else installer.installTools(notify)
                            progress(result.toMessage(appContext))
                            check(result is AlpineInstallResult.BaseInstalled || result is AlpineInstallResult.ToolsInstalled || result == AlpineInstallResult.AlreadyReady) { "INSTALL_FAILED" }
                            result.toMessage(appContext)
                        } else {
                            val notify: suspend (DebianInstallProgress) -> Unit = { progress(it.summary(appContext)) }
                            val result = if (target == InstallTarget.BASE) debianInstaller.installBase(notify) else debianInstaller.installTools(notify)
                            progress(result.toMessage(appContext))
                            check(result is DebianInstallResult.BaseInstalled || result is DebianInstallResult.ToolsInstalled || result == DebianInstallResult.AlreadyReady) { "INSTALL_FAILED" }
                            result.toMessage(appContext)
                        }
                        InstallTarget.APK_ANALYSIS -> {
                            val result = LinuxApkAnalysisInstaller(appContext, distribution, rootfs = root, repair = repair)
                                .install { progress(it.summary(appContext)) }
                            progress(result.toMessage(appContext))
                            check(result == ApkAnalysisInstallResult.Installed || result == ApkAnalysisInstallResult.AlreadyReady) { "INSTALL_FAILED" }
                            result.toMessage(appContext)
                        }
                        else -> {
                            val ui = profiles.single { it.target == target }
                            val title = appContext.getString(ui.titleRes)
                            val result = LinuxPackageProfileInstaller(appContext, distribution, ui.profile, root, repair)
                                .install { progress(it.summary(appContext, title)) }
                            progress(result.toMessage(appContext, title))
                            check(result == PackageProfileInstallResult.Installed || result == PackageProfileInstallResult.AlreadyReady) { "INSTALL_FAILED" }
                            result.toMessage(appContext, title)
                        }
                    }
                    val check = doctor.check(id)
                    progress("$message · ${check.summary}")
                    check(check.state == "PASSED") { "VERIFY_FAILED" }
                    "$message · ${check.summary}"
                }
            }
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.ui_linux_tool_environment_314d22),
        onBack = onBack,
        overlay = {
            AndroidToolchainConsent(pendingAndroid, busyTarget == null && !requiresRoot,
                onDismiss = { pendingAndroid = null },
                onAccept = { component ->
                    pendingAndroid = null
                    submit(if (component == AndroidToolchainComponent.NATIVE) InstallTarget.ANDROID_NATIVE else InstallTarget.ANDROID_BUILD, accepted = true)
                },
            )
        },
    ) {
        item(key = "status-card") {
            val version = when (selectedDistribution) {
                LinuxDistribution.ALPINE -> status.version
                LinuxDistribution.DEBIAN -> debianStatus.version
            }
            LinuxEnvironmentStatusCard(
                title = listOfNotNull(selectedDistribution.displayName(), version?.takeIf { it.isNotBlank() })
                    .joinToString(" "),
                mode = backend.displayName(),
                summary = when {
                    requiresRoot -> stringResource(R.string.capability_linux_root_lost)
                    busyTarget != null -> activeProgress ?: stringResource(R.string.linux_installing)
                    selectedToolsReady -> stringResource(R.string.linux_environment_tools_ready)
                    selectedBaseReady -> stringResource(R.string.linux_environment_base_ready)
                    else -> stringResource(R.string.linux_not_installed) + "\n" + stringResource(
                        when {
                            backend == LinuxExecutionBackend.PROOT -> R.string.capability_linux_proot_requirements
                            selectedDistribution == LinuxDistribution.ALPINE -> R.string.linux_requirements
                            else -> R.string.linux_debian_requirements
                        },
                    )
                },
                busy = busyTarget != null,
                message = resultMessage,
                actionText = when {
                    requiresRoot -> stringResource(R.string.capability_enhancements)
                    busyTarget != null -> stringResource(R.string.env_cancel)
                    selectedToolsReady -> stringResource(R.string.env_check)
                    selectedBaseReady -> stringResource(R.string.linux_install_base_tools)
                    else -> stringResource(R.string.linux_install_base)
                },
                actionEnabled = true,
                onAction = {
                    if (busyTarget != null) task?.let { coordinator.cancel(it.id) }
                    else if (requiresRoot) onNavigate(AppRoute.SystemHealth)
                    else submit(if (selectedToolsReady) InstallTarget.CHECK else if (selectedBaseReady) InstallTarget.TOOLS else InstallTarget.BASE)
                },
            )
        }
        item(key = "configuration-title") {
            SmallTitle(stringResource(R.string.linux_environment_configuration))
        }
        item(key = "configuration-card") {
            LinuxEnvironmentConfiguration(
                distribution = selectedDistribution,
                backend = backend,
                rootGranted = capabilities.root.isGranted,
                enabled = busyTarget == null,
                onDistributionSelected = { distribution ->
                    if (busyTarget == null && distribution != selectedDistribution) {
                        coroutineScope.launch { LinuxEnvironmentSettingsRepository.select(distribution) }
                    }
                },
                onBackendSelected = { selectedBackend ->
                    if (busyTarget == null && selectedBackend != backend &&
                        (selectedBackend == LinuxExecutionBackend.PROOT || capabilities.root.isGranted)
                    ) {
                        coroutineScope.launch {
                            LinuxEnvironmentSettingsRepository.selectBackend(selectedDistribution, selectedBackend)
                        }
                    }
                },
            )
        }
        item(key = "files-title") {
            SmallTitle(stringResource(R.string.linux_environment_files))
        }
        item(key = "files-card") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = stringResource(R.string.capability_workspace),
                    summary = stringResource(R.string.capability_workspace_summary),
                    onClick = { onNavigate(AppRoute.Workspace) },
                )
                if (selectedBaseReady) {
                    ArrowPreference(
                        title = stringResource(R.string.shared_folders_entry_title),
                        summary = stringResource(R.string.linux_environment_shared_folders_summary),
                        onClick = { onNavigate(AppRoute.SharedFolders) },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.linux_files_entry_title),
                        summary = stringResource(R.string.linux_files_entry_summary),
                        onClick = { onNavigate(AppRoute.LinuxFiles(selectedDistribution.wireName)) },
                    )
                }
            }
        }

        if (selectedToolsReady) {
            item(key = "optional-tools-title") {
                SmallTitle(stringResource(R.string.ui_optional_tools_3097d6), modifier = Modifier.animateItem())
            }
            item(key = "optional-tools-card") {
                Card(
                    modifier = Modifier
                        .animateItem()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(title = stringResource(R.string.env_network),
                        summary = stringResource(R.string.env_space, appContext.filesDir.usableSpace.toReadableSize(appContext)),
                        enabled = !requiresRoot && busyTarget == null, onClick = { submit(InstallTarget.NETWORK) })
                    AndroidToolchainSection(selectedDistribution, checks, !requiresRoot && busyTarget == null) { pendingAndroid = it }
                    profiles.forEach { profileUi ->
                        val checked = checks.firstOrNull { it.id == profileUi.profile.id }
                        val ready = checked != null
                        val summaryRes = if (selectedDistribution == LinuxDistribution.DEBIAN) {
                            profileUi.debianSummaryRes
                        } else {
                            profileUi.summaryRes
                        }
                        val readyRes = if (selectedDistribution == LinuxDistribution.DEBIAN) {
                            profileUi.debianReadyRes
                        } else {
                            profileUi.readyRes
                        }
                        val rowTitle = stringResource(profileUi.titleRes)
                        val rowSummary = if (busyTarget == profileUi.target) {
                            activeProgress ?: stringResource(summaryRes)
                        } else if (ready) {
                            stringResource(readyRes) + checked?.display().orEmpty()
                        } else {
                            stringResource(summaryRes)
                        }
                        val primaryText = when {
                            ready -> stringResource(R.string.env_repair)
                            busyTarget == profileUi.target -> stringResource(R.string.linux_installing)
                            else -> stringResource(R.string.linux_install)
                        }
                        val primaryEnabled = !requiresRoot && busyTarget == null
                        val onPrimaryClick = { submit(profileUi.target, ready) }
                        BasicComponent(
                            title = rowTitle,
                            summary = rowSummary,
                            endActions = {
                                TextButton(
                                    text = primaryText,
                                    enabled = primaryEnabled,
                                    minWidth = 0.dp,
                                    minHeight = 32.dp,
                                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    onClick = onPrimaryClick,
                                )
                            },
                        )
                    }

                    val apkSummary = if (apkAnalysisReady) {
                        context.getString(R.string.linux_apk_tools_ready) + checks.firstOrNull { it.id == "apk_analysis" }?.display().orEmpty()
                    } else {
                        context.getString(R.string.linux_apk_tools_summary)
                    }
                    val apkButtonText = when {
                        apkAnalysisReady -> context.getString(R.string.env_repair)
                        busyTarget == InstallTarget.APK_ANALYSIS -> context.getString(R.string.linux_installing)
                        else -> context.getString(R.string.linux_install)
                    }
                    val apkEnabled = busyTarget == null && !requiresRoot
                    val onApkInstall = { submit(InstallTarget.APK_ANALYSIS, apkAnalysisReady) }
                    BasicComponent(
                        title = stringResource(R.string.ui_apk_analysis_95ad17),
                        summary = apkSummary,
                        endActions = {
                            TextButton(
                                text = apkButtonText,
                                enabled = apkEnabled,
                                minWidth = 0.dp,
                                minHeight = 32.dp,
                                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                onClick = onApkInstall,
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun CapabilityCheck.display(): String = "\n$state · $summary" +
    if (time == 0L) "" else " · " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(time))

private fun Long.toReadableSize(context: Context): String = Formatter.formatShortFileSize(context, this)

private fun AlpineInstallProgress.summary(context: Context): String {
    val stageName = stage.displayName(context)
    if (stage != AlpineInstallStage.DOWNLOADING || totalBytes <= 0L) {
        return stageName
    }
    val percent = (downloadedBytes * 100L / totalBytes).coerceIn(0L, 100L)
    return context.getString(R.string.linux_progress_percent, stageName, percent)
}

private fun DebianInstallProgress.summary(context: Context): String {
    val stageName = stage.displayName(context)
    if (stage != DebianInstallStage.DOWNLOADING || totalBytes <= 0L) return stageName
    val percent = (downloadedBytes * 100L / totalBytes).coerceIn(0L, 100L)
    return context.getString(R.string.linux_progress_percent, stageName, percent)
}

private fun PackageProfileInstallProgress.summary(context: Context, profileTitle: String): String =
    when (stage) {
        PackageProfileInstallStage.CHECKING -> context.getString(R.string.linux_profile_stage_checking)
        PackageProfileInstallStage.DOWNLOADING -> if (totalBytes > 0L) {
            context.getString(
                R.string.linux_profile_stage_downloading_percent,
                profileTitle,
                (downloadedBytes * 100L / totalBytes).coerceIn(0L, 100L),
            )
        } else {
            context.getString(R.string.linux_profile_stage_downloading, profileTitle)
        }
        PackageProfileInstallStage.INSTALLING ->
            context.getString(R.string.linux_profile_stage_installing, profileTitle)
        PackageProfileInstallStage.COMPLETE -> context.getString(R.string.linux_profile_stage_complete)
    }

private fun ApkAnalysisInstallProgress.summary(context: Context): String {
    val stageName = stage.displayName(context)
    if (stage != ApkAnalysisInstallStage.DOWNLOADING || totalBytes <= 0L) {
        return stageName
    }
    val percent = (downloadedBytes * 100L / totalBytes).coerceIn(0L, 100L)
    val name = when (artifactName) {
        "jadx" -> "JADX"
        "apktool" -> "Apktool"
        "smali" -> "smali"
        "baksmali" -> "baksmali"
        else -> context.getString(R.string.linux_tool)
    }
    return context.getString(R.string.linux_tool_progress_percent, stageName, name, percent)
}

private fun AlpineInstallResult.toMessage(context: Context): String = when (this) {
    AlpineInstallResult.AlreadyReady -> context.getString(R.string.linux_already_ready)
    is AlpineInstallResult.BaseInstalled -> context.getString(R.string.linux_base_install_complete, version)
    is AlpineInstallResult.ToolsInstalled -> context.getString(R.string.linux_install_complete, version)
    AlpineInstallResult.BaseNotInstalled -> context.getString(R.string.linux_base_required)
    is AlpineInstallResult.UnsupportedAbi -> context.getString(R.string.linux_unsupported_abi, abi)
    AlpineInstallResult.RootUnavailable -> context.getString(R.string.linux_root_unavailable)
    AlpineInstallResult.BusyBoxUnavailable -> context.getString(R.string.linux_busybox_unavailable)
    AlpineInstallResult.EnvironmentUnavailable -> context.getString(R.string.linux_environment_unavailable)
    is AlpineInstallResult.Failed -> message ?: context.getString(R.string.linux_stage_failed, stage.displayName(context))
}

private fun DebianInstallResult.toMessage(context: Context): String = when (this) {
    DebianInstallResult.AlreadyReady -> context.getString(R.string.linux_debian_already_ready)
    is DebianInstallResult.BaseInstalled -> context.getString(R.string.linux_debian_base_install_complete, version)
    is DebianInstallResult.ToolsInstalled -> context.getString(R.string.linux_debian_install_complete, version)
    DebianInstallResult.BaseNotInstalled -> context.getString(R.string.linux_base_required)
    is DebianInstallResult.UnsupportedAbi -> context.getString(R.string.linux_unsupported_abi, abi)
    DebianInstallResult.RootUnavailable -> context.getString(R.string.linux_root_unavailable)
    DebianInstallResult.BusyBoxUnavailable -> context.getString(R.string.linux_busybox_unavailable)
    DebianInstallResult.EnvironmentUnavailable -> context.getString(R.string.linux_environment_unavailable)
    is DebianInstallResult.Failed -> message ?: context.getString(R.string.linux_stage_failed, stage.displayName(context))
}

private fun PackageProfileInstallResult.toMessage(
    context: Context,
    profileTitle: String,
): String = when (this) {
    PackageProfileInstallResult.AlreadyReady ->
        context.getString(R.string.linux_profile_already_ready, profileTitle)
    PackageProfileInstallResult.EnvironmentNotReady -> context.getString(R.string.linux_base_required)
    is PackageProfileInstallResult.DependencyMissing -> {
        val dependencyTitle = packageProfileUis
            .firstOrNull { it.profile.id == profileId }
            ?.let { context.getString(it.titleRes) }
            ?: profileId
        context.getString(R.string.linux_profile_dependency_missing, dependencyTitle)
    }
    PackageProfileInstallResult.Installed ->
        context.getString(R.string.linux_profile_installed, profileTitle)
    is PackageProfileInstallResult.Failed -> context.getString(
        R.string.linux_profile_stage_failed,
        PackageProfileInstallProgress(stage).summary(context, profileTitle),
    )
}

private fun ApkAnalysisInstallResult.toMessage(context: Context): String = when (this) {
    ApkAnalysisInstallResult.AlreadyReady -> context.getString(R.string.linux_apk_analysis_ready)
    ApkAnalysisInstallResult.EnvironmentNotReady -> context.getString(R.string.linux_base_required)
    is ApkAnalysisInstallResult.InsufficientSpace ->
        context.getString(
            R.string.linux_insufficient_space,
            requiredBytes.toReadableSize(context),
            availableBytes.toReadableSize(context),
        )
    ApkAnalysisInstallResult.Installed -> context.getString(R.string.linux_apk_analysis_installed)
    is ApkAnalysisInstallResult.Failed -> context.getString(R.string.linux_apk_stage_failed, stage.displayName(context))
}

private fun AlpineInstallStage.displayName(context: Context): String = context.getString(
    when (this) {
        AlpineInstallStage.CHECKING -> R.string.linux_stage_checking
        AlpineInstallStage.DOWNLOADING -> R.string.linux_stage_downloading
        AlpineInstallStage.EXTRACTING -> R.string.linux_stage_extracting
        AlpineInstallStage.INSTALLING_TOOLS -> R.string.linux_stage_installing_tools
        AlpineInstallStage.COMPLETE -> R.string.linux_stage_complete
    },
)

private fun DebianInstallStage.displayName(context: Context): String = context.getString(
    when (this) {
        DebianInstallStage.CHECKING -> R.string.linux_stage_checking
        DebianInstallStage.DOWNLOADING -> R.string.linux_stage_downloading
        DebianInstallStage.EXTRACTING -> R.string.linux_stage_extracting
        DebianInstallStage.INSTALLING_TOOLS -> R.string.linux_stage_installing_tools
        DebianInstallStage.COMPLETE -> R.string.linux_stage_complete
    },
)

private fun ApkAnalysisInstallStage.displayName(context: Context): String = context.getString(
    when (this) {
        ApkAnalysisInstallStage.CHECKING -> R.string.linux_apk_stage_checking
        ApkAnalysisInstallStage.DOWNLOADING -> R.string.linux_apk_stage_downloading
        ApkAnalysisInstallStage.PREPARING -> R.string.linux_apk_stage_preparing
        ApkAnalysisInstallStage.INSTALLING_JAVA -> R.string.linux_apk_stage_installing_java
        ApkAnalysisInstallStage.ACTIVATING -> R.string.linux_apk_stage_activating
        ApkAnalysisInstallStage.VERIFYING -> R.string.linux_apk_stage_verifying
        ApkAnalysisInstallStage.COMPLETE -> R.string.linux_apk_stage_complete
    },
)
