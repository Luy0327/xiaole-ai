package ai.xiaole.app.ui.screens.dashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.ui.design.LumenDialogActions
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * P41 能力详情：能力开关唯一主入口。
 * 启用/撤销只写既有工具开关（Grant 事实源），不创建第二套授权。
 */
@Composable
internal fun CapabilityDetailScreen(
    card: CapabilityCardUi,
    grants: CapabilityGrantStore,
    onBack: () -> Unit,
    runtimeCapabilities: AgentToolCapabilities,
    modifier: Modifier = Modifier,
    activeTaskCount: Int = 0,
    returnToWaitingTask: (() -> Unit)? = null,
) {
    var showEnableDialog by remember { mutableStateOf(false) }
    var showRevokeDialog by remember { mutableStateOf(false) }
    var grantRevision by remember(card.id) { mutableIntStateOf(0) }
    val toolIds = remember(card.id) { card.tools.map { it.id } }
    val enabledTools = remember(card.id, grants, grantRevision) {
        toolIds.filter { grants.isEnabled(it) }.toSet()
    }
    val allEnabled = enabledTools.containsAll(toolIds)

    ScaffoldPage(
        title = stringResource(R.string.ui2_capability_detail_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "capability-detail-header") {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = card.title, style = MiuixTheme.textStyles.title1)
                    Text(
                        text = capabilityDetailStatus(card, enabledTools),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        item(key = "capability-detail-what") {
            SmallTitle(stringResource(R.string.ui2_capability_what_it_does))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    card.tools.forEach { tool ->
                        Text(text = tool.title, style = MiuixTheme.textStyles.body1)
                        Text(
                            text = tool.summary,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
        item(key = "capability-detail-permissions") {
            SmallTitle(stringResource(R.string.ui2_capability_permissions))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (card.requiresRoot) {
                        Text(
                            text = stringResource(R.string.ui2_capability_root_required),
                            style = MiuixTheme.textStyles.body1,
                        )
                    }
                    Text(
                        text = stringResource(R.string.ui2_capability_permission_system),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        item(key = "capability-detail-risk") {
            SmallTitle(stringResource(R.string.ui2_capability_risks))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(
                    text = stringResource(
                        if (card.advanced) R.string.ui2_capability_risk_advanced else R.string.ui2_capability_risk_common,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        item(key = "capability-detail-tools") {
            SmallTitle(stringResource(R.string.ui2_capability_tools))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                Column {
                    card.tools.forEach { tool ->
                        SwitchPreference(
                            checked = tool.id in enabledTools,
                            onCheckedChange = { enabled ->
                                grants.setEnabled(listOf(tool.id), enabled)
                                grantRevision++
                            },
                            title = tool.title,
                            summary = tool.summary + " · " + stringResource(
                                toolAvailabilityLabel(toolAvailability(tool.id, runtimeCapabilities)),
                            ),
                        )
                    }
                }
            }
        }
        item(key = "capability-detail-usage") {
            SmallTitle(stringResource(R.string.ui2_capability_usage))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(
                    text = stringResource(R.string.ui2_capability_usage_empty),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        item(key = "capability-detail-toggle") {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                TextButton(
                    text = stringResource(
                        if (allEnabled) R.string.ui2_capability_revoke else R.string.ui2_capability_enable,
                    ),
                    onClick = {
                        if (allEnabled) showRevokeDialog = true else showEnableDialog = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                )
            }
        }
    }

    if (showEnableDialog) {
        GlassDialog(
            show = true,
            title = stringResource(R.string.ui2_capability_enable_title),
            summary = stringResource(R.string.ui2_capability_enable_message),
            backdrop = currentGlassOverlayBackdrop(),
            onDismissRequest = { showEnableDialog = false },
        ) {
            LumenDialogActions(
                confirmText = stringResource(R.string.ui2_capability_confirm),
                onCancel = { showEnableDialog = false },
                onConfirm = {
                    grants.setEnabled(toolIds, enabled = true)
                    grantRevision++
                    showEnableDialog = false
                    // “启用后返回任务继续”仅当入口来自等待中的任务时提供。
                    returnToWaitingTask?.invoke()
                },
            )
        }
    }
    if (showRevokeDialog) {
        GlassDialog(
            show = true,
            title = stringResource(R.string.ui2_capability_revoke),
            summary = if (activeTaskCount > 0) {
                stringResource(R.string.ui2_capability_revoke_message, activeTaskCount)
            } else {
                stringResource(R.string.ui2_capability_revoke_message_none)
            },
            backdrop = currentGlassOverlayBackdrop(),
            onDismissRequest = { showRevokeDialog = false },
        ) {
            LumenDialogActions(
                confirmText = stringResource(R.string.ui2_capability_confirm),
                destructive = true,
                onCancel = { showRevokeDialog = false },
                onConfirm = {
                    grants.setEnabled(toolIds, enabled = false)
                    grantRevision++
                    showRevokeDialog = false
                },
            )
        }
    }
}

private fun toolAvailabilityLabel(availability: CapabilityAvailability): Int = when (availability) {
    CapabilityAvailability.AVAILABLE -> R.string.ui2_capability_available
    CapabilityAvailability.ROOT_REQUIRED -> R.string.ui2_capability_root_required
    CapabilityAvailability.ROOT_OPTIONAL -> R.string.ui2_capability_root_optional
    CapabilityAvailability.ACCESSIBILITY_REQUIRED -> R.string.ui2_capability_accessibility_required
    CapabilityAvailability.NOTIFICATION_ACCESS_REQUIRED -> R.string.ui2_capability_notification_access_required
    CapabilityAvailability.USAGE_ACCESS_REQUIRED -> R.string.ui2_capability_usage_access_required
    CapabilityAvailability.LOCATION_PERMISSION_REQUIRED -> R.string.ui2_capability_location_permission_required
    CapabilityAvailability.CALENDAR_PERMISSION_REQUIRED -> R.string.ui2_capability_calendar_permission_required
    CapabilityAvailability.DEVICE_UNSUPPORTED -> R.string.ui2_capability_device_unsupported
    CapabilityAvailability.LSPOSED_REQUIRED -> R.string.ui2_capability_lsposed_required
    CapabilityAvailability.NEEDS_CHECK -> R.string.ui2_capability_needs_check
}

@Composable
private fun capabilityDetailStatus(card: CapabilityCardUi, enabledTools: Set<String>): String {
    val status = when {
        enabledTools.isEmpty() -> stringResource(R.string.ui2_capability_disabled_status)
        enabledTools.containsAll(card.tools.map { it.id }) -> stringResource(R.string.ui2_capability_enabled_status)
        else -> stringResource(R.string.ui2_capability_partial_status)
    }
    val parts = buildList {
        add(status)
        if (card.advanced) add(stringResource(R.string.ui2_capability_advanced_badge))
        if (card.requiresRoot) add(stringResource(R.string.ui2_capability_root_required))
    }
    return parts.joinToString(" · ")
}
