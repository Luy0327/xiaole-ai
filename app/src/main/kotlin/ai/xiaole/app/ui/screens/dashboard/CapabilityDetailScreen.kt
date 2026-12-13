package ai.xiaole.app.ui.screens.dashboard

import androidx.compose.foundation.layout.Arrangement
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
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenPageSection
import ai.xiaole.app.ui.design.LumenSectionLabel
import ai.xiaole.app.ui.design.LumenSettingRow
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenSwitch
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog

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
            LumenPageSection(
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            ) {
                Text(text = card.title, style = LumenType.Title1, color = Lumen.colors.label1)
                Text(
                    text = capabilityDetailStatus(card, enabledTools),
                    style = LumenType.Footnote,
                    color = Lumen.colors.label2,
                )
            }
        }
        item(key = "capability-detail-what") {
            LumenSectionLabel(stringResource(R.string.ui2_capability_what_it_does))
            LumenPageSection(
                modifier = Modifier
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X8),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(LumenSpace.X12)) {
                    card.tools.forEach { tool ->
                        Text(text = tool.title, style = LumenType.Body1, color = Lumen.colors.label1)
                        Text(
                            text = tool.summary,
                            style = LumenType.Footnote,
                            color = Lumen.colors.label2,
                        )
                    }
                }
            }
        }
        item(key = "capability-detail-permissions") {
            LumenSectionLabel(stringResource(R.string.ui2_capability_permissions))
            LumenPageSection(
                modifier = Modifier
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X8),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(LumenSpace.X8)) {
                    if (card.requiresRoot) {
                        Text(
                            text = stringResource(R.string.ui2_capability_root_required),
                            style = LumenType.Body1,
                            color = Lumen.colors.label1,
                        )
                    }
                    Text(
                        text = stringResource(R.string.ui2_capability_permission_system),
                        style = LumenType.Footnote,
                        color = Lumen.colors.label2,
                    )
                }
            }
        }
        item(key = "capability-detail-risk") {
            LumenSectionLabel(stringResource(R.string.ui2_capability_risks))
            LumenPageSection(
                modifier = Modifier
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X8),
            ) {
                Text(
                    text = stringResource(
                        if (card.advanced) R.string.ui2_capability_risk_advanced else R.string.ui2_capability_risk_common,
                    ),
                    style = LumenType.Footnote,
                    color = Lumen.colors.label2,
                )
            }
        }
        item(key = "capability-detail-tools") {
            LumenSectionLabel(stringResource(R.string.ui2_capability_tools))
            LumenPageSection(
                modifier = Modifier
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X8),
                contentPadding = 0.dp,
            ) {
                Column {
                    card.tools.forEach { tool ->
                        LumenSettingRow(
                            title = tool.title,
                            summary = tool.summary + " · " + stringResource(
                                toolAvailabilityLabel(toolAvailability(tool.id, runtimeCapabilities)),
                            ),
                            trailing = {
                                LumenSwitch(
                                    checked = tool.id in enabledTools,
                                    onCheckedChange = { enabled ->
                                        grants.setEnabled(listOf(tool.id), enabled)
                                        grantRevision++
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }
        item(key = "capability-detail-usage") {
            LumenSectionLabel(stringResource(R.string.ui2_capability_usage))
            LumenPageSection(
                modifier = Modifier
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X8),
            ) {
                Text(
                    text = stringResource(R.string.ui2_capability_usage_empty),
                    style = LumenType.Footnote,
                    color = Lumen.colors.label2,
                )
            }
        }
        item(key = "capability-detail-toggle") {
            LumenPageSection(
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
                contentPadding = 0.dp,
            ) {
                TextButton(
                    text = stringResource(
                        if (allEnabled) R.string.ui2_capability_revoke else R.string.ui2_capability_enable,
                    ),
                    onClick = {
                        if (allEnabled) showRevokeDialog = true else showEnableDialog = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(LumenSpace.X8),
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
