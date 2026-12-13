package ai.xiaole.app.ui.screens.terminal

import android.content.Context
import android.os.Build
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.agent.terminal.linux.AlpineEnvironmentInstaller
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
import ai.xiaole.app.agent.terminal.TerminalRuntime
import ai.xiaole.app.agent.terminal.linux.ComponentCheckState
import ai.xiaole.app.agent.terminal.linux.EnvironmentCapabilityStore
import ai.xiaole.app.agent.terminal.linux.EnvironmentDoctor
import ai.xiaole.app.agent.terminal.linux.EnvironmentSnapshot
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallCompletion
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallBusyException
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallOperation
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallProgressReporter
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallRequest
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallState
import ai.xiaole.app.agent.terminal.linux.EnvironmentInstallTask
import ai.xiaole.app.agent.terminal.linux.EnvironmentComponentAction
import ai.xiaole.app.agent.terminal.linux.EnvironmentComponentActions
import ai.xiaole.app.agent.terminal.linux.loadEnvironmentCapabilitySnapshot
import ai.xiaole.app.agent.terminal.linux.LinuxEnvironmentPaths
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfile
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfileInstaller
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfiles
import ai.xiaole.app.agent.terminal.linux.PackageProfileInstallProgress
import ai.xiaole.app.agent.terminal.linux.PackageProfileInstallResult
import ai.xiaole.app.agent.terminal.linux.PackageProfileInstallStage
import ai.xiaole.app.data.repository.LinuxEnvironmentSettingsRepository
import ai.xiaole.app.ui.state.rememberDeviceCapabilities
import ai.xiaole.app.ui.app.rememberExecutionNotificationRequest
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.navigation.AppRoute
import java.io.File
import java.util.Date
import android.text.format.DateFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    SSH,
    CHECK,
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
    val installCoordinator = remember(appContext) { TerminalRuntime.environmentInstalls(appContext) }
    val installTasks by installCoordinator.tasks.collectAsStateWithLifecycle()
    val globalActiveInstallTask = installTasks.lastOrNull { it.state in EnvironmentInstallState.activeStates }
    var resultMessage by remember { mutableStateOf<String?>(null) }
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
    val rootfsPath = remember(appContext, selectedDistribution, backend) {
        LinuxEnvironmentPaths.rootfsDir(appContext, selectedDistribution, backend).absolutePath
    }
    val capabilityStore = remember(appContext) {
        EnvironmentCapabilityStore(File(appContext.filesDir, "environment-state"))
    }
    val environmentDoctor = remember(capabilityStore) {
        EnvironmentDoctor(capabilityStore, rootAvailable = { TerminalRuntime.rootAvailable })
    }
    val componentActions = remember { EnvironmentComponentActions() }
    var capabilitySnapshot by remember(selectedDistribution, backend) { mutableStateOf<EnvironmentSnapshot?>(null) }
    LaunchedEffect(capabilityStore, selectedDistribution, backend, rootfsPath) {
        capabilitySnapshot = withContext(Dispatchers.IO) {
            loadEnvironmentCapabilitySnapshot(
                stateDirectory = File(appContext.filesDir, "environment-state"),
                distribution = selectedDistribution,
                backend = backend,
                rootfsPath = rootfsPath,
            )
        }
    }
    suspend fun runEnvironmentCheck(componentIds: Set<String>): EnvironmentSnapshot = withContext(Dispatchers.IO) {
        val key = capabilityStore.resolveKey(selectedDistribution, backend, rootfsPath)
        environmentDoctor.check(key, componentIds)
    }
    suspend fun refreshCapabilitySnapshot(componentIds: Set<String>) {
        try {
            capabilitySnapshot = runEnvironmentCheck(componentIds)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            resultMessage = context.getString(
                R.string.linux_environment_check_error,
                throwable.message.orEmpty().take(160),
            )
        }
    }
    fun capabilitySummary(snapshot: EnvironmentSnapshot?): String {
        if (snapshot == null || snapshot.components.isEmpty()) {
            val issue = snapshot?.recordIssue?.takeUnless { it == EnvironmentCapabilityStore.NOT_REGISTERED }
            return issue?.let { context.getString(R.string.linux_environment_check_record_issue, it) }
                ?: context.getString(R.string.linux_environment_check_not_run)
        }
        val componentTitles = mapOf(
            EnvironmentDoctor.BASE to R.string.linux_environment_check_base,
            EnvironmentDoctor.COMMON_TOOLS to R.string.linux_environment_check_common_tools,
            EnvironmentDoctor.PYTHON to R.string.linux_python_tools,
            EnvironmentDoctor.NODE to R.string.linux_node_tools,
            EnvironmentDoctor.SSH to R.string.linux_ssh_tools,
            EnvironmentDoctor.APK_ANALYSIS to R.string.ui_apk_analysis_95ad17,
        )
        return buildString {
            snapshot.components.forEachIndexed { index, capability ->
                if (index > 0) append("\n")
                val title = context.getString(componentTitles[capability.componentId] ?: R.string.linux_environment_check_common_tools)
                val state = context.getString(
                    when (capability.checkState) {
                        ComponentCheckState.NOT_CHECKED -> R.string.linux_environment_check_not_checked
                        ComponentCheckState.PASSED -> R.string.linux_environment_check_passed
                        ComponentCheckState.FAILED -> R.string.linux_environment_check_failed
                        ComponentCheckState.STALE -> R.string.linux_environment_check_stale
                        ComponentCheckState.UNSUPPORTED -> R.string.linux_environment_check_unsupported
                    },
                )
                append(context.getString(R.string.linux_environment_check_component, title, state))
                capability.version?.takeIf { it.isNotBlank() }?.let {
                    append(" · ").append(it)
                }
                capability.checkedAt?.let {
                    append(" · ").append(context.getString(R.string.linux_environment_check_time, DateFormat.getMediumDateFormat(context).format(Date(it)) + " " + DateFormat.getTimeFormat(context).format(Date(it))))
                }
                capability.reasonCode?.let {
                    append(" · ").append(it)
                }
                capability.checks.firstOrNull()?.summary?.takeIf { it.isNotBlank() }?.let {
                    append(" · ").append(it.replace('\n', ' ').take(180))
                }
            }
            snapshot.recordIssue?.let {
                if (isNotEmpty()) append("\n")
                append(context.getString(R.string.linux_environment_check_record_issue, it))
            }
        }
    }
    val installer = remember(appContext, selectedDistribution, backend, rootfsPath) { AlpineEnvironmentInstaller(appContext, rootfsPathOverride = rootfsPath) }
    val debianInstaller = remember(appContext, selectedDistribution, backend, rootfsPath) { DebianEnvironmentInstaller(appContext, rootfsPathOverride = rootfsPath) }
    val apkAnalysisInstaller = remember(appContext, selectedDistribution, backend, rootfsPath) {
        LinuxApkAnalysisInstaller(appContext, selectedDistribution, rootfsPathOverride = rootfsPath)
    }
    val profileInstallers = remember(appContext, selectedDistribution, backend) {
        packageProfileUis.associate { profileUi ->
            profileUi.target to LinuxPackageProfileInstaller(
                context = appContext,
                distribution = selectedDistribution,
                profile = profileUi.profile,
                rootfsPathOverride = rootfsPath,
            )
        }
    }
    var status by remember(installer) { mutableStateOf(installer.status()) }
    var debianStatus by remember(debianInstaller) { mutableStateOf(debianInstaller.status()) }
    var checkBusy by remember { mutableStateOf(false) }
    val busyTarget = if (checkBusy) InstallTarget.CHECK else globalActiveInstallTask?.request?.componentId?.toInstallTarget()
    val isBusy = checkBusy || globalActiveInstallTask != null
    var profileReady by remember(selectedDistribution, backend) {
        mutableStateOf(packageProfileUis.associate { it.target to profileInstallers.getValue(it.target).isReady() })
    }
    var apkAnalysisReady by remember(selectedDistribution, backend) {
        mutableStateOf(apkAnalysisInstaller.isReady())
    }
    val selectedBaseReady = when (selectedDistribution) {
        LinuxDistribution.ALPINE -> status.state != AlpineEnvironmentState.NOT_INSTALLED
        LinuxDistribution.DEBIAN -> debianStatus.state != DebianEnvironmentState.NOT_INSTALLED
    }
    val selectedToolsReady = when (selectedDistribution) {
        LinuxDistribution.ALPINE -> status.state == AlpineEnvironmentState.READY
        LinuxDistribution.DEBIAN -> debianStatus.state == DebianEnvironmentState.READY
    }
    val baseCheckState = capabilitySnapshot?.components?.firstOrNull { it.componentId == EnvironmentDoctor.BASE }?.checkState
    val commonToolsCheckState = capabilitySnapshot?.components?.firstOrNull { it.componentId == EnvironmentDoctor.COMMON_TOOLS }?.checkState
    val coreRuntimeChecksPassed = baseCheckState == ComponentCheckState.PASSED &&
        (!selectedToolsReady || commonToolsCheckState == ComponentCheckState.PASSED)
    val coreRuntimeCheckFailed = baseCheckState == ComponentCheckState.FAILED ||
        (selectedToolsReady && commonToolsCheckState == ComponentCheckState.FAILED)

    fun submitManagedInstall(
        target: InstallTarget,
        componentId: String,
        label: String,
        installOperation: EnvironmentInstallOperation = EnvironmentInstallOperation.INSTALL,
        operation: suspend (EnvironmentInstallRequest, EnvironmentInstallProgressReporter) -> EnvironmentInstallCompletion,
    ) {
        require(componentId.toInstallTarget() == target)
        if (globalActiveInstallTask != null || checkBusy || requiresRoot) return
        if (backend == LinuxExecutionBackend.PROOT) requestExecutionNotifications()
        val request = EnvironmentInstallRequest(
            key = capabilityStore.resolveKey(selectedDistribution, backend, rootfsPath),
            componentId = componentId,
            operation = installOperation,
        )
        resultMessage = null
        try {
            installCoordinator.submit(request, label) { frozenRequest, reporter ->
                reporter.update(EnvironmentInstallState.CHECKING, 0, null)
                val installResult = operation(frozenRequest, reporter)
                if (!installResult.success) return@submit installResult
                reporter.update(EnvironmentInstallState.VERIFYING, 0, null)
                val checkKey = if (componentId == EnvironmentDoctor.BASE) {
                    capabilityStore.resolveKey(
                        frozenRequest.key.distribution,
                        frozenRequest.key.backend,
                        frozenRequest.key.rootfsPath,
                    )
                } else {
                    frozenRequest.key
                }
                val checked = environmentDoctor.check(checkKey, setOf(componentId))
                val component = checked.components.firstOrNull { it.componentId == componentId }
                if (component?.checkState == ComponentCheckState.PASSED) {
                    installResult
                } else {
                    EnvironmentInstallCompletion(
                        success = false,
                        summary = appContext.getString(R.string.linux_environment_post_install_check_failed, label),
                        reasonCode = component?.reasonCode ?: "POST_INSTALL_CHECK_FAILED",
                    )
                }
            }
        } catch (_: EnvironmentInstallBusyException) {
            resultMessage = appContext.getString(R.string.linux_install_task_busy)
        } catch (failure: Exception) {
            resultMessage = appContext.getString(R.string.linux_install_task_submit_failed, failure.javaClass.simpleName)
        }
    }

    fun installBase() {
        if (isBusy || requiresRoot) return
        val componentId = EnvironmentDoctor.BASE
        submitManagedInstall(InstallTarget.BASE, componentId, appContext.getString(R.string.linux_environment_base_ready)) { frozenRequest, reporter ->
            when (frozenRequest.key.distribution) {
                LinuxDistribution.ALPINE -> {
                    val frozenInstaller = AlpineEnvironmentInstaller(appContext, rootfsPathOverride = frozenRequest.key.rootfsPath)
                    val result = frozenInstaller.installBase { update ->
                        reporter.update(update.stage.toInstallState(), update.downloadedBytes, update.totalBytes.takeIf { it > 0 })
                    }
                    EnvironmentInstallCompletion(
                        success = result is AlpineInstallResult.BaseInstalled || result == AlpineInstallResult.AlreadyReady,
                        summary = result.toMessage(appContext),
                        reasonCode = if (result is AlpineInstallResult.Failed) result.code ?: "BASE_INSTALL_FAILED" else null,
                    )
                }
                LinuxDistribution.DEBIAN -> {
                    val frozenInstaller = DebianEnvironmentInstaller(appContext, rootfsPathOverride = frozenRequest.key.rootfsPath)
                    val result = frozenInstaller.installBase { update ->
                        reporter.update(update.stage.toInstallState(), update.downloadedBytes, update.totalBytes.takeIf { it > 0 })
                    }
                    EnvironmentInstallCompletion(
                        success = result is DebianInstallResult.BaseInstalled || result == DebianInstallResult.AlreadyReady,
                        summary = result.toMessage(appContext),
                        reasonCode = if (result is DebianInstallResult.Failed) result.code ?: "BASE_INSTALL_FAILED" else null,
                    )
                }
            }
        }
    }

    fun installTools(installOperation: EnvironmentInstallOperation = EnvironmentInstallOperation.INSTALL) {
        if (isBusy || requiresRoot) return
        val componentId = EnvironmentDoctor.COMMON_TOOLS
        submitManagedInstall(InstallTarget.TOOLS, componentId, appContext.getString(R.string.linux_environment_tools_ready), installOperation) { frozenRequest, reporter ->
            when (frozenRequest.key.distribution) {
                LinuxDistribution.ALPINE -> {
                    val frozenInstaller = AlpineEnvironmentInstaller(appContext, rootfsPathOverride = frozenRequest.key.rootfsPath)
                    val result = frozenInstaller.installTools(operation = frozenRequest.operation) { update ->
                        reporter.update(update.stage.toInstallState(), update.downloadedBytes, update.totalBytes.takeIf { it > 0 })
                    }
                    EnvironmentInstallCompletion(
                        success = result is AlpineInstallResult.ToolsInstalled || result == AlpineInstallResult.AlreadyReady,
                        summary = result.toMessage(appContext),
                        reasonCode = if (result is AlpineInstallResult.Failed) result.code ?: "TOOLS_INSTALL_FAILED" else null,
                    )
                }
                LinuxDistribution.DEBIAN -> {
                    val frozenInstaller = DebianEnvironmentInstaller(appContext, rootfsPathOverride = frozenRequest.key.rootfsPath)
                    val result = frozenInstaller.installTools(operation = frozenRequest.operation) { update ->
                        reporter.update(update.stage.toInstallState(), update.downloadedBytes, update.totalBytes.takeIf { it > 0 })
                    }
                    EnvironmentInstallCompletion(
                        success = result is DebianInstallResult.ToolsInstalled || result == DebianInstallResult.AlreadyReady,
                        summary = result.toMessage(appContext),
                        reasonCode = if (result is DebianInstallResult.Failed) result.code ?: "TOOLS_INSTALL_FAILED" else null,
                    )
                }
            }
        }
    }

    fun checkComponent(componentId: String) {
        if (isBusy || requiresRoot) return
        checkBusy = true
        coroutineScope.launch {
            try {
                refreshCapabilitySnapshot(setOf(componentId))
            } finally {
                checkBusy = false
            }
        }
    }

    fun availableActions(componentId: String): Set<EnvironmentComponentAction> = capabilitySnapshot?.let {
        componentActions.availableActions(it, componentId, globalActiveInstallTask)
    } ?: emptySet()

    fun componentSummary(componentId: String, fallback: String): String {
        val component = capabilitySnapshot?.components?.firstOrNull { it.componentId == componentId }
        return buildString {
            append(fallback)
            component?.version?.let { append("\n").append(context.getString(R.string.environment_component_version, it)) }
            val estimate = componentActions.storageEstimate(selectedDistribution, componentId, Build.SUPPORTED_ABIS.toList())
            val available = File(rootfsPath).usableSpace.takeIf { it > 0 } ?: appContext.filesDir.usableSpace
            append("\n")
            append(if (estimate.downloadBytes > 0) context.getString(R.string.environment_component_storage, estimate.downloadBytes.toReadableSize(context), available.toReadableSize(context))
                else context.getString(R.string.environment_component_storage_unknown, available.toReadableSize(context)))
        }
    }

    val currentEnvironmentTask = installTasks.lastOrNull {
        it.request.key.distribution == selectedDistribution &&
            it.request.key.backend == backend &&
            it.request.key.rootfsPath == rootfsPath
    }
    LaunchedEffect(currentEnvironmentTask?.id, currentEnvironmentTask?.state, currentEnvironmentTask?.updatedAt) {
        val task = currentEnvironmentTask ?: return@LaunchedEffect
        if (!task.state.isTerminal) return@LaunchedEffect
        resultMessage = task.summary
        val refreshed = withContext(Dispatchers.IO) {
            Triple(
                Pair(installer.status(), debianInstaller.status()),
                packageProfileUis.associate { it.target to profileInstallers.getValue(it.target).isReady() },
                apkAnalysisInstaller.isReady(),
            )
        }
        status = refreshed.first.first
        debianStatus = refreshed.first.second
        profileReady = refreshed.second
        apkAnalysisReady = refreshed.third
        capabilitySnapshot = withContext(Dispatchers.IO) {
            loadEnvironmentCapabilitySnapshot(
                stateDirectory = File(appContext.filesDir, "environment-state"),
                distribution = selectedDistribution,
                backend = backend,
                rootfsPath = rootfsPath,
            )
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.ui_linux_tool_environment_314d22),
        onBack = onBack,
    ) {
        item(key = "status-card") {
            val version = when (selectedDistribution) {
                LinuxDistribution.ALPINE -> status.version
                LinuxDistribution.DEBIAN -> debianStatus.version
            }
            val activeProgress = when {
                checkBusy -> stringResource(R.string.linux_environment_checking)
                globalActiveInstallTask != null -> globalActiveInstallTask.progressSummary(context)
                else -> null
            }
            LinuxEnvironmentStatusCard(
                title = listOfNotNull(selectedDistribution.displayName(), version?.takeIf { it.isNotBlank() })
                    .joinToString(" "),
                mode = backend.displayName(),
                summary = when {
                    requiresRoot -> stringResource(R.string.capability_linux_root_lost)
                    isBusy -> activeProgress ?: stringResource(R.string.linux_installing)
                    coreRuntimeCheckFailed -> stringResource(R.string.linux_environment_check_failed_summary)
                    selectedToolsReady && !coreRuntimeChecksPassed -> stringResource(R.string.linux_environment_installed_unchecked)
                    selectedBaseReady && baseCheckState != ComponentCheckState.PASSED -> stringResource(R.string.linux_environment_installed_unchecked)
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
                busy = isBusy,
                message = resultMessage,
                actionText = when {
                    requiresRoot -> stringResource(R.string.capability_enhancements)
                    selectedToolsReady -> null
                    isBusy -> stringResource(R.string.linux_installing)
                    selectedBaseReady -> stringResource(R.string.linux_install_base_tools)
                    else -> stringResource(R.string.linux_install_base)
                },
                actionEnabled = !isBusy,
                onAction = {
                    if (requiresRoot) onNavigate(AppRoute.SystemHealth)
                    else if (selectedBaseReady) installTools() else installBase()
                },
            )
        }
        item(key = "environment-doctor") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = stringResource(R.string.linux_environment_check_title),
                    summary = capabilitySummary(capabilitySnapshot),
                    endActions = {
                        TextButton(
                            text = when {
                                checkBusy -> stringResource(R.string.linux_environment_checking)
                                globalActiveInstallTask != null -> stringResource(R.string.linux_install_task_cancel)
                                else -> stringResource(R.string.linux_environment_check_action)
                            },
                            enabled = !checkBusy,
                            minWidth = 0.dp,
                            minHeight = 32.dp,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            onClick = {
                                if (globalActiveInstallTask != null) {
                                    installCoordinator.cancel(globalActiveInstallTask.id)
                                } else if (!checkBusy) {
                                    checkBusy = true
                                    resultMessage = null
                                    coroutineScope.launch {
                                        try {
                                            val snapshot = runEnvironmentCheck(EnvironmentDoctor.COMPONENT_IDS)
                                            capabilitySnapshot = snapshot
                                            val failed = snapshot.components.count { it.checkState == ComponentCheckState.FAILED }
                                            resultMessage = if (failed == 0) {
                                                context.getString(R.string.linux_environment_check_complete, snapshot.components.size)
                                            } else {
                                                context.getString(R.string.linux_environment_check_failed_count, snapshot.components.size, failed)
                                            }
                                        } catch (cancellation: CancellationException) {
                                            throw cancellation
                                        } catch (throwable: Throwable) {
                                            resultMessage = context.getString(
                                                R.string.linux_environment_check_error,
                                                throwable.message.orEmpty().take(160),
                                            )
                                        } finally {
                                            checkBusy = false
                                        }
                                    }
                                }
                            },
                        )
                    },
                )
            }
        }
        if (selectedBaseReady) {
            item(key = "component-maintenance") {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    BasicComponent(
                        title = stringResource(R.string.linux_environment_check_base),
                        summary = stringResource(R.string.environment_component_license),
                        endActions = {
                            EnvironmentComponentActionButtons(availableActions(EnvironmentDoctor.BASE), !requiresRoot && !checkBusy) { action ->
                                if (action == EnvironmentComponentAction.CHECK) checkComponent(EnvironmentDoctor.BASE)
                                if (action == EnvironmentComponentAction.CANCEL) globalActiveInstallTask?.let { installCoordinator.cancel(it.id) }
                            }
                        },
                    )
                    BasicComponent(
                        title = stringResource(R.string.linux_environment_check_common_tools),
                        summary = componentSummary(EnvironmentDoctor.COMMON_TOOLS, stringResource(R.string.environment_component_actions)),
                        endActions = {
                            EnvironmentComponentActionButtons(availableActions(EnvironmentDoctor.COMMON_TOOLS), !requiresRoot && !checkBusy) { action ->
                                when (action) {
                                    EnvironmentComponentAction.CHECK -> checkComponent(EnvironmentDoctor.COMMON_TOOLS)
                                    EnvironmentComponentAction.CANCEL -> globalActiveInstallTask?.let { installCoordinator.cancel(it.id) }
                                    EnvironmentComponentAction.INSTALL -> installTools()
                                    EnvironmentComponentAction.REPAIR -> installTools(EnvironmentInstallOperation.REPAIR)
                                    EnvironmentComponentAction.UPDATE -> installTools(EnvironmentInstallOperation.UPDATE)
                                }
                            }
                        },
                    )
                }
            }
        }
        item(key = "configuration-title") {
            SmallTitle(stringResource(R.string.linux_environment_configuration))
        }
        item(key = "configuration-card") {
            LinuxEnvironmentConfiguration(
                distribution = selectedDistribution,
                backend = backend,
                rootGranted = capabilities.root.isGranted,
                enabled = !isBusy,
                onDistributionSelected = { distribution ->
                    if (!isBusy && distribution != selectedDistribution) {
                        resultMessage = null
                        coroutineScope.launch { LinuxEnvironmentSettingsRepository.select(distribution) }
                    }
                },
                onBackendSelected = { selectedBackend ->
                    if (!isBusy && selectedBackend != backend &&
                        (selectedBackend == LinuxExecutionBackend.PROOT || capabilities.root.isGranted)
                    ) {
                        resultMessage = null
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
                    packageProfileUis.forEach { profileUi ->
                        val ready = profileReady[profileUi.target] == true
                        val summaryRes = if (selectedDistribution == LinuxDistribution.DEBIAN) {
                            profileUi.debianSummaryRes
                        } else {
                            profileUi.summaryRes
                        }
                        val rowTitle = stringResource(profileUi.titleRes)
                        val rowSummary = componentSummary(profileUi.profile.id, if (busyTarget == profileUi.target) {
                            globalActiveInstallTask?.progressSummary(context) ?: stringResource(summaryRes)
                        } else if (ready) {
                            capabilitySnapshot?.components?.firstOrNull { it.componentId == profileUi.profile.id }?.let { capability ->
                                stringResource(when (capability.checkState) {
                                    ComponentCheckState.PASSED -> R.string.linux_environment_check_passed
                                    ComponentCheckState.FAILED -> R.string.linux_environment_check_failed
                                    ComponentCheckState.UNSUPPORTED -> R.string.environment_component_unsupported
                                    else -> R.string.environment_component_installed_unchecked
                                })
                            } ?: stringResource(R.string.environment_component_installed_unchecked)
                        } else {
                            stringResource(summaryRes)
                        })
                        val onPrimaryClick: (EnvironmentComponentAction) -> Unit = action@{ action ->
                            if (action == EnvironmentComponentAction.CHECK) { checkComponent(profileUi.profile.id); return@action }
                            if (action == EnvironmentComponentAction.CANCEL) { globalActiveInstallTask?.let { installCoordinator.cancel(it.id) }; return@action }
                            if (!isBusy) {
                                val profileTitle = appContext.getString(profileUi.titleRes)
                                val requestedOperation = when (action) {
                                    EnvironmentComponentAction.REPAIR -> EnvironmentInstallOperation.REPAIR
                                    EnvironmentComponentAction.UPDATE -> EnvironmentInstallOperation.UPDATE
                                    else -> EnvironmentInstallOperation.INSTALL
                                }
                                submitManagedInstall(profileUi.target, profileUi.profile.id, profileTitle, requestedOperation) { frozenRequest, reporter ->
                                    val profileInstaller = LinuxPackageProfileInstaller(
                                        context = appContext,
                                        distribution = frozenRequest.key.distribution,
                                        profile = profileUi.profile,
                                        rootfsPathOverride = frozenRequest.key.rootfsPath,
                                        environmentKey = frozenRequest.key,
                                    )
                                    val result = profileInstaller.install(operation = frozenRequest.operation) { update ->
                                        reporter.update(
                                            update.stage.toInstallState(),
                                            update.downloadedBytes,
                                            update.totalBytes.takeIf { it > 0 },
                                        )
                                    }
                                    val success = result == PackageProfileInstallResult.Installed ||
                                        result == PackageProfileInstallResult.AlreadyReady
                                    EnvironmentInstallCompletion(
                                        success = success,
                                        summary = result.toMessage(appContext, profileTitle),
                                        reasonCode = if (success) null else when (result) {
                                            PackageProfileInstallResult.EnvironmentNotReady -> "BASE_NOT_READY"
                                            is PackageProfileInstallResult.DependencyMissing -> "DEPENDENCY_MISSING"
                                            is PackageProfileInstallResult.Failed -> "PROFILE_INSTALL_FAILED"
                                            PackageProfileInstallResult.AlreadyReady,
                                            PackageProfileInstallResult.Installed -> "PROFILE_INSTALL_FAILED"
                                        },
                                    )
                                }
                            }
                        }
                        BasicComponent(
                            title = rowTitle,
                            summary = rowSummary,
                            endActions = {
                                EnvironmentComponentActionButtons(availableActions(profileUi.profile.id), !requiresRoot && !checkBusy, onPrimaryClick)
                            },
                        )
                    }

                    val apkSummary = componentSummary(EnvironmentDoctor.APK_ANALYSIS, if (busyTarget == InstallTarget.APK_ANALYSIS) {
                        globalActiveInstallTask?.progressSummary(context) ?: context.getString(R.string.linux_apk_tools_summary)
                    } else if (apkAnalysisReady) {
                        context.getString(R.string.environment_component_installed_unchecked)
                    } else {
                        context.getString(R.string.linux_apk_tools_summary)
                    })
                    val onApkInstall: (EnvironmentComponentAction) -> Unit = action@{ action ->
                        if (action == EnvironmentComponentAction.CHECK) { checkComponent(EnvironmentDoctor.APK_ANALYSIS); return@action }
                        if (action == EnvironmentComponentAction.CANCEL) { globalActiveInstallTask?.let { installCoordinator.cancel(it.id) }; return@action }
                        if (!isBusy) {
                            submitManagedInstall(
                                InstallTarget.APK_ANALYSIS,
                                EnvironmentDoctor.APK_ANALYSIS,
                                appContext.getString(R.string.ui_apk_analysis_95ad17),
                                when (action) {
                                    EnvironmentComponentAction.REPAIR -> EnvironmentInstallOperation.REPAIR
                                    EnvironmentComponentAction.UPDATE -> EnvironmentInstallOperation.UPDATE
                                    else -> EnvironmentInstallOperation.INSTALL
                                },
                            ) { frozenRequest, reporter ->
                                val frozenApkInstaller = LinuxApkAnalysisInstaller(
                                    context = appContext,
                                    distribution = frozenRequest.key.distribution,
                                    rootfsPathOverride = frozenRequest.key.rootfsPath,
                                    environmentKey = frozenRequest.key,
                                )
                                val result = frozenApkInstaller.install(operation = frozenRequest.operation) { update ->
                                    reporter.update(
                                        update.stage.toInstallState(),
                                        update.downloadedBytes,
                                        update.totalBytes.takeIf { it > 0 },
                                    )
                                }
                                val success = result == ApkAnalysisInstallResult.Installed ||
                                    result == ApkAnalysisInstallResult.AlreadyReady
                                EnvironmentInstallCompletion(
                                    success = success,
                                    summary = result.toMessage(appContext),
                                    reasonCode = if (success) null else if (result is ApkAnalysisInstallResult.Failed) {
                                        "APK_ANALYSIS_INSTALL_FAILED"
                                    } else {
                                        "BASE_NOT_READY"
                                    },
                                )
                            }
                        }
                    }
                    BasicComponent(
                        title = stringResource(R.string.ui_apk_analysis_95ad17),
                        summary = apkSummary,
                        endActions = {
                            EnvironmentComponentActionButtons(availableActions(EnvironmentDoctor.APK_ANALYSIS), !requiresRoot && !checkBusy, onApkInstall)
                        },
                    )
                }
            }
        }
    }
}

private fun String.toInstallTarget(): InstallTarget? = when (this) {
    EnvironmentDoctor.BASE -> InstallTarget.BASE
    EnvironmentDoctor.COMMON_TOOLS -> InstallTarget.TOOLS
    EnvironmentDoctor.APK_ANALYSIS -> InstallTarget.APK_ANALYSIS
    EnvironmentDoctor.PYTHON -> InstallTarget.PYTHON
    EnvironmentDoctor.NODE -> InstallTarget.NODE
    EnvironmentDoctor.SSH -> InstallTarget.SSH
    else -> null
}

private fun EnvironmentInstallTask.progressSummary(context: Context): String {
    val bytes = progressBytes
    val total = totalBytes ?: 0L
    return when (request.componentId) {
        EnvironmentDoctor.BASE, EnvironmentDoctor.COMMON_TOOLS -> when (request.key.distribution) {
            LinuxDistribution.ALPINE -> AlpineInstallProgress(state.toAlpineInstallStage(), bytes, total).summary(context)
            LinuxDistribution.DEBIAN -> DebianInstallProgress(state.toDebianInstallStage(), bytes, total).summary(context)
        }
        EnvironmentDoctor.PYTHON, EnvironmentDoctor.NODE, EnvironmentDoctor.SSH ->
            PackageProfileInstallProgress(state.toProfileInstallStage(), bytes, total)
                .summary(context, label)
        EnvironmentDoctor.APK_ANALYSIS -> ApkAnalysisInstallProgress(
            stage = state.toApkInstallStage(),
            downloadedBytes = bytes,
            totalBytes = total,
        ).summary(context)
        else -> context.getString(R.string.linux_installing)
    }
}

private fun EnvironmentInstallState.toAlpineInstallStage(): AlpineInstallStage = when (this) {
    EnvironmentInstallState.DOWNLOADING -> AlpineInstallStage.DOWNLOADING
    EnvironmentInstallState.EXTRACTING -> AlpineInstallStage.EXTRACTING
    EnvironmentInstallState.CONFIGURING, EnvironmentInstallState.ACTIVATING -> AlpineInstallStage.INSTALLING_TOOLS
    EnvironmentInstallState.VERIFYING, EnvironmentInstallState.SUCCEEDED -> AlpineInstallStage.COMPLETE
    else -> AlpineInstallStage.CHECKING
}

private fun EnvironmentInstallState.toDebianInstallStage(): DebianInstallStage = when (this) {
    EnvironmentInstallState.DOWNLOADING -> DebianInstallStage.DOWNLOADING
    EnvironmentInstallState.EXTRACTING -> DebianInstallStage.EXTRACTING
    EnvironmentInstallState.CONFIGURING, EnvironmentInstallState.ACTIVATING -> DebianInstallStage.INSTALLING_TOOLS
    EnvironmentInstallState.VERIFYING, EnvironmentInstallState.SUCCEEDED -> DebianInstallStage.COMPLETE
    else -> DebianInstallStage.CHECKING
}

private fun EnvironmentInstallState.toProfileInstallStage(): PackageProfileInstallStage = when (this) {
    EnvironmentInstallState.DOWNLOADING -> PackageProfileInstallStage.DOWNLOADING
    EnvironmentInstallState.CONFIGURING -> PackageProfileInstallStage.INSTALLING
    EnvironmentInstallState.ACTIVATING -> PackageProfileInstallStage.ACTIVATING
    EnvironmentInstallState.VERIFYING, EnvironmentInstallState.SUCCEEDED -> PackageProfileInstallStage.COMPLETE
    else -> PackageProfileInstallStage.CHECKING
}

private fun EnvironmentInstallState.toApkInstallStage(): ApkAnalysisInstallStage = when (this) {
    EnvironmentInstallState.DOWNLOADING -> ApkAnalysisInstallStage.DOWNLOADING
    EnvironmentInstallState.EXTRACTING -> ApkAnalysisInstallStage.PREPARING
    EnvironmentInstallState.CONFIGURING -> ApkAnalysisInstallStage.INSTALLING_JAVA
    EnvironmentInstallState.ACTIVATING -> ApkAnalysisInstallStage.ACTIVATING
    EnvironmentInstallState.VERIFYING, EnvironmentInstallState.SUCCEEDED -> ApkAnalysisInstallStage.VERIFYING
    else -> ApkAnalysisInstallStage.CHECKING
}

private fun AlpineInstallStage.toInstallState(): EnvironmentInstallState = when (this) {
    AlpineInstallStage.CHECKING -> EnvironmentInstallState.CHECKING
    AlpineInstallStage.DOWNLOADING -> EnvironmentInstallState.DOWNLOADING
    AlpineInstallStage.EXTRACTING -> EnvironmentInstallState.EXTRACTING
    AlpineInstallStage.INSTALLING_TOOLS -> EnvironmentInstallState.CONFIGURING
    AlpineInstallStage.COMPLETE -> EnvironmentInstallState.VERIFYING
}

private fun DebianInstallStage.toInstallState(): EnvironmentInstallState = when (this) {
    DebianInstallStage.CHECKING -> EnvironmentInstallState.CHECKING
    DebianInstallStage.DOWNLOADING -> EnvironmentInstallState.DOWNLOADING
    DebianInstallStage.EXTRACTING -> EnvironmentInstallState.EXTRACTING
    DebianInstallStage.INSTALLING_TOOLS -> EnvironmentInstallState.CONFIGURING
    DebianInstallStage.COMPLETE -> EnvironmentInstallState.VERIFYING
}

private fun PackageProfileInstallStage.toInstallState(): EnvironmentInstallState = when (this) {
    PackageProfileInstallStage.CHECKING -> EnvironmentInstallState.CHECKING
    PackageProfileInstallStage.DOWNLOADING -> EnvironmentInstallState.DOWNLOADING
    PackageProfileInstallStage.INSTALLING -> EnvironmentInstallState.CONFIGURING
    PackageProfileInstallStage.ACTIVATING -> EnvironmentInstallState.ACTIVATING
    PackageProfileInstallStage.COMPLETE -> EnvironmentInstallState.VERIFYING
}

private fun ApkAnalysisInstallStage.toInstallState(): EnvironmentInstallState = when (this) {
    ApkAnalysisInstallStage.CHECKING -> EnvironmentInstallState.CHECKING
    ApkAnalysisInstallStage.DOWNLOADING -> EnvironmentInstallState.DOWNLOADING
    ApkAnalysisInstallStage.PREPARING -> EnvironmentInstallState.EXTRACTING
    ApkAnalysisInstallStage.INSTALLING_JAVA -> EnvironmentInstallState.CONFIGURING
    ApkAnalysisInstallStage.ACTIVATING -> EnvironmentInstallState.ACTIVATING
    ApkAnalysisInstallStage.VERIFYING, ApkAnalysisInstallStage.COMPLETE -> EnvironmentInstallState.VERIFYING
}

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
        PackageProfileInstallStage.ACTIVATING -> context.getString(R.string.linux_apk_stage_activating)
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
