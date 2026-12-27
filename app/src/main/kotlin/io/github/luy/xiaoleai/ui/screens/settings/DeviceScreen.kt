package io.github.luy.xiaoleai.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.DeviceCapability
import io.github.luy.xiaoleai.data.model.DeviceRole
import io.github.luy.xiaoleai.data.repository.DeviceRegistryRepository
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.CommunityHubTopBarEntry
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DateFormat
import java.util.Date

@Composable
internal fun DeviceScreen(
    onBack: () -> Unit,
    onOpenCommunityHub: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
) {
    val state by DeviceRegistryRepository.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    var pairing by remember { mutableStateOf<DevicePairAction?>(null) }
    var pairingForMigration by remember { mutableStateOf(false) }
    var showMigration by rememberSaveable { mutableStateOf(false) }
    var migrationStep by rememberSaveable { mutableIntStateOf(0) }
    var migrationDeviceId by rememberSaveable { mutableStateOf<String?>(null) }
    val safeMigrationStep = migrationStepIndex(
        requested = migrationStep,
        deviceId = migrationDeviceId,
        devices = state?.pairedDevices.orEmpty(),
    )

    ScaffoldPage(
        title = stringResource(R.string.maple_device_route_title),
        onBack = onBack,
        actions = {
            CommunityHubTopBarEntry(onClick = onOpenCommunityHub)
        },
        overlay = {
            DevicePairingDialog(
                action = pairing,
                onDismiss = {
                    pairing = null
                    pairingForMigration = false
                },
                onPaired = { device ->
                    pairing = null
                    if (device.role == DeviceRole.LINK) {
                        migrationDeviceId = device.id
                        if (pairingForMigration) {
                            migrationStep = MigrationStep.IMPORT.ordinal
                            showMigration = true
                        }
                    }
                    pairingForMigration = false
                    Toast.makeText(context, resources.getString(R.string.maple_device_pair_success, device.name), Toast.LENGTH_SHORT).show()
                },
            )
            DeviceMigrationDialog(
                show = showMigration,
                step = safeMigrationStep,
                hasPairedDevice = state?.pairedDevices.orEmpty().any {
                    it.id == migrationDeviceId && it.role == DeviceRole.LINK && !it.revoked
                },
                onDismiss = { showMigration = false },
                onOpenBackup = onOpenBackup,
                onGenerateInvite = {
                    showMigration = false
                    pairingForMigration = true
                    pairing = DevicePairAction.INVITE
                },
                onCompleteStep = { migrationStep = (safeMigrationStep + 1).coerceAtMost(MigrationStep.VERIFY.ordinal) },
            )
        },
    ) {
        val current = state
        if (current == null) {
            item(key = "device_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_task_loading))
            }
        } else {
            settingsGroup(key = "device_self", titleRes = R.string.maple_device_self_title) {
                BasicComponent(
                    title = current.selfName,
                    summary = stringResource(R.string.maple_device_role_summary, stringResource(R.string.maple_device_role_primary)),
                )
                MapleArrowPreference(
                    title = stringResource(R.string.maple_device_migration_title),
                    summary = stringResource(R.string.maple_device_migration_summary, safeMigrationStep + 1, 5),
                    onClick = { showMigration = true },
                )
            }
            settingsGroup(key = "device_pair", titleRes = R.string.maple_device_pair_title) {
                MapleArrowPreference(
                    title = stringResource(R.string.maple_device_pair_scan),
                    icon = Icons.Rounded.QrCodeScanner,
                    onClick = { pairing = DevicePairAction.SCAN },
                )
                MapleArrowPreference(
                    title = stringResource(R.string.maple_device_pair_invite_button),
                    summary = stringResource(R.string.maple_device_pair_invite_hint),
                    icon = Icons.Rounded.QrCode,
                    onClick = { pairing = DevicePairAction.INVITE },
                )
                MapleInlineButton(
                    text = stringResource(R.string.maple_device_pair_offline),
                    onClick = { pairing = DevicePairAction.OFFLINE },
                    modifier = Modifier.padding(horizontal = MapleDimens.CardContentPadding),
                )
            }
            if (current.pairedDevices.isEmpty()) {
                item(key = "device_empty") {
                    ListEmptyState(
                        title = stringResource(R.string.maple_device_empty_title),
                        summary = stringResource(R.string.maple_device_empty_summary),
                    )
                }
            } else {
                settingsGroup(key = "device_paired", titleRes = R.string.maple_device_paired_title) {
                    current.pairedDevices.forEach { device ->
                        BasicComponent(
                            title = device.name,
                            summary = buildList {
                                add(
                                    if (device.revoked) {
                                        stringResource(R.string.maple_device_role_revoked)
                                    } else {
                                        stringResource(R.string.maple_device_role_summary, roleLabel(device.role))
                                    },
                                )
                                add(
                                    device.lastSeenAtMs?.let { seen ->
                                        stringResource(
                                            R.string.maple_device_last_seen,
                                            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(seen)),
                                        )
                                    } ?: stringResource(R.string.maple_device_never_seen),
                                )
                            }.joinToString(" · "),
                        )
                        DeviceCapability.entries.forEach { capability ->
                            SwitchPreference(
                                title = capabilityLabel(capability),
                                checked = device.allows(capability),
                                enabled = !device.revoked,
                                onCheckedChange = { checked ->
                                    DeviceRegistryRepository.setCapability(device.id, capability, checked)
                                },
                            )
                        }
                        if (!device.revoked) {
                            MapleArrowPreference(
                                title = stringResource(R.string.maple_device_revoke),
                                onClick = { DeviceRegistryRepository.revoke(device.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun roleLabel(role: DeviceRole): String = when (role) {
    DeviceRole.PRIMARY -> stringResource(R.string.maple_device_role_primary)
    DeviceRole.LINK -> stringResource(R.string.maple_device_role_link)
    DeviceRole.DESKTOP -> stringResource(R.string.maple_device_role_desktop)
}

@Composable
private fun capabilityLabel(capability: DeviceCapability): String = when (capability) {
    DeviceCapability.FILES -> stringResource(R.string.maple_device_cap_files)
    DeviceCapability.SHARE -> stringResource(R.string.maple_device_cap_share)
    DeviceCapability.NOTIFICATIONS -> stringResource(R.string.maple_device_cap_notifications)
    DeviceCapability.APP_CONTROL -> stringResource(R.string.maple_device_cap_app_control)
}

@Composable
private fun DeviceMigrationDialog(
    show: Boolean,
    step: Int,
    hasPairedDevice: Boolean,
    onDismiss: () -> Unit,
    onOpenBackup: () -> Unit,
    onGenerateInvite: () -> Unit,
    onCompleteStep: () -> Unit,
) {
    val stepTitles = listOf(
        R.string.maple_device_migration_step_export,
        R.string.maple_device_migration_step_install,
        R.string.maple_device_migration_step_pair,
        R.string.maple_device_migration_step_import,
        R.string.maple_device_migration_step_verify,
    )
    val activeStep = step.coerceIn(0, stepTitles.lastIndex)
    GlassDialog(
        show = show,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.maple_device_migration_title),
        summary = stringResource(R.string.maple_device_migration_progress, activeStep + 1, stepTitles.size),
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            stepTitles.forEachIndexed { index, titleRes ->
                Text(
                    text = stringResource(
                        R.string.maple_device_migration_step_label,
                        index + 1,
                        stringResource(titleRes),
                    ),
                    style = if (index == activeStep) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.footnote2,
                    color = if (index <= step) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    modifier = Modifier.padding(bottom = MapleDimens.IconEndPadding),
                )
            }
            Text(
                text = stringResource(
                    when (activeStep) {
                        0 -> R.string.maple_device_migration_export_body
                        1 -> R.string.maple_device_migration_install_body
                        2 -> R.string.maple_device_migration_pair_body
                        3 -> R.string.maple_device_migration_import_body
                        else -> R.string.maple_device_migration_verify_body
                    },
                ),
                style = MiuixTheme.textStyles.body1,
            )
            when (activeStep) {
                0, 3 -> MapleInlineButton(
                    text = stringResource(R.string.maple_device_migration_open_backup),
                    onClick = onOpenBackup,
                    primary = true,
                    modifier = Modifier.padding(top = MapleDimens.PageTopSpacing),
                )
                2 -> MapleInlineButton(
                    text = stringResource(R.string.maple_device_pair_invite_button),
                    onClick = onGenerateInvite,
                    primary = true,
                    modifier = Modifier.padding(top = MapleDimens.PageTopSpacing),
                )
                4 -> MapleInlineError(
                    message = if (hasPairedDevice) null else {
                        stringResource(R.string.maple_device_migration_verify_waiting)
                    },
                    modifier = Modifier.padding(top = MapleDimens.PageTopSpacing),
                )
                else -> Unit
            }
            DialogActions(
                confirmText = if (activeStep == stepTitles.lastIndex) {
                    stringResource(R.string.maple_device_migration_done)
                } else {
                    stringResource(R.string.maple_device_migration_complete_step)
                },
                cancelText = stringResource(R.string.maple_device_pair_close),
                confirmEnabled = when (activeStep) {
                    2 -> hasPairedDevice
                    4 -> hasPairedDevice
                    else -> true
                },
                onConfirm = {
                    if (activeStep == stepTitles.lastIndex) onDismiss() else onCompleteStep()
                },
                onCancel = onDismiss,
            )
        }
    }
}
