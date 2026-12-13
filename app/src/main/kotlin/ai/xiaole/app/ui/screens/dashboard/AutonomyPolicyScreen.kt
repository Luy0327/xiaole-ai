package ai.xiaole.app.ui.screens.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.autonomy.AutonomyDomain
import ai.xiaole.app.autonomy.AutonomyMode
import ai.xiaole.app.autonomy.AutonomyPolicy
import ai.xiaole.app.autonomy.AutonomyRule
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
import ai.xiaole.app.ui.components.rememberDraftTextFieldState
import java.text.DateFormat
import java.util.Date
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * P63 自主与授权：四个可委托域开关 + 联网/支付两个只读域。
 * 派生模式标签只对四个可委托域求值；快捷操作作用于策略，不是决策批量允许。
 */
@Composable
internal fun AutonomyPolicyScreen(
    policy: AutonomyPolicy,
    onSetRule: (AutonomyDomain, AutonomyRule) -> Unit,
    onSetAllDelegable: (AutonomyRule) -> Unit,
    onRestoreDefaults: () -> Unit,
    onSetScope: (AutonomyDomain, String) -> Unit,
    onSetExpiry: (AutonomyDomain, Long) -> Unit,
    onRevokeException: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
) {
    var showAutoAllDialog by remember { mutableStateOf(false) }
    var scopeEditDomain by remember { mutableStateOf<AutonomyDomain?>(null) }

    ScaffoldPage(
        title = stringResource(R.string.ui2_autonomy_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "autonomy-mode") {
            LumenPageSection(modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8)) {
                BasicText(
                    text = autonomyModeLabel(policy),
                    style = LumenType.Title2.copy(color = Lumen.colors.label1),
                )
                BasicText(
                    text = stringResource(R.string.ui2_autonomy_explanation),
                    modifier = Modifier.padding(top = LumenSpace.X4),
                    style = LumenType.Footnote.copy(color = Lumen.colors.label2),
                )
            }
        }
        item(key = "autonomy-delegable-title") {
            LumenSectionLabel(stringResource(R.string.ui2_autonomy_delegable))
        }
        item(key = "autonomy-delegable") {
            LumenPageSection(
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X4),
                contentPadding = LumenSpace.X8,
            ) {
                AutonomyPolicy.delegableDomains.forEach { domain ->
                    val auto = policy.ruleFor(domain) == AutonomyRule.AUTO
                    LumenSettingRow(
                        title = stringResource(domain.titleRes()),
                        summary = stringResource(domain.summaryRes()),
                        trailing = {
                            LumenSwitch(
                                checked = auto,
                                onCheckedChange = { enabled ->
                                    onSetRule(domain, if (enabled) AutonomyRule.AUTO else AutonomyRule.CONFIRM)
                                },
                            )
                        },
                    )
                    LumenSettingRow(
                        title = stringResource(R.string.ui2_autonomy_scope_edit),
                        summary = autonomyScopeSummary(policy, domain, now),
                        onClick = { scopeEditDomain = domain },
                        trailing = { NavigationChevron() },
                    )
                }
            }
        }
        item(key = "autonomy-readonly-title") {
            LumenSectionLabel(stringResource(R.string.ui2_autonomy_readonly))
        }
        item(key = "autonomy-readonly") {
            LumenPageSection(
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X4),
                contentPadding = LumenSpace.X8,
            ) {
                LumenSettingRow(
                    title = stringResource(R.string.ui2_autonomy_domain_network),
                    summary = stringResource(R.string.ui2_autonomy_domain_network_summary),
                    enabled = false,
                )
                LumenSettingRow(
                    title = stringResource(R.string.ui2_autonomy_domain_payments),
                    summary = stringResource(R.string.ui2_autonomy_domain_payments_summary),
                    enabled = false,
                )
            }
        }
        item(key = "autonomy-shortcuts") {
            LumenPageSection(
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
                contentPadding = LumenSpace.X8,
            ) {
                TextButton(
                    text = stringResource(R.string.ui2_autonomy_set_all_auto),
                    onClick = { showAutoAllDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = stringResource(R.string.ui2_autonomy_set_all_confirm),
                    onClick = { onSetAllDelegable(AutonomyRule.CONFIRM) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = LumenSpace.X8),
                )
                TextButton(
                    text = stringResource(R.string.ui2_autonomy_restore_defaults),
                    onClick = onRestoreDefaults,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item(key = "autonomy-exceptions-title") {
            LumenSectionLabel(stringResource(R.string.ui2_autonomy_exceptions))
        }
        if (policy.exceptions.isEmpty()) {
            item(key = "autonomy-exceptions-empty") {
                BasicText(
                    text = stringResource(R.string.ui2_autonomy_exceptions_empty),
                    modifier = Modifier.padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X8),
                    style = LumenType.Footnote.copy(color = Lumen.colors.label2),
                )
            }
        }
        policy.exceptions.forEach { exception ->
            item(key = "autonomy-exception-${exception.id}") {
                LumenPageSection(
                    modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X4),
                    contentPadding = LumenSpace.X8,
                ) {
                    LumenSettingRow(
                        title = exception.label.ifBlank { exception.id },
                        summary = listOf(stringResource(exception.domain.titleRes()), exception.scope)
                            .filter(String::isNotBlank)
                            .joinToString(" · "),
                        trailing = {
                            TextButton(
                                text = stringResource(R.string.ui2_autonomy_exception_revoke),
                                onClick = { onRevokeException(exception.id) },
                            )
                        },
                    )
                }
            }
        }
    }

    if (showAutoAllDialog) {
        GlassDialog(
            show = true,
            title = stringResource(R.string.ui2_autonomy_auto_all_title),
            summary = stringResource(R.string.ui2_autonomy_auto_all_message),
            backdrop = currentGlassOverlayBackdrop(),
            onDismissRequest = { showAutoAllDialog = false },
        ) {
            LumenDialogActions(
                confirmText = stringResource(R.string.ui2_capability_confirm),
                onCancel = { showAutoAllDialog = false },
                onConfirm = {
                    onSetAllDelegable(AutonomyRule.AUTO)
                    showAutoAllDialog = false
                },
            )
        }
    }
    scopeEditDomain?.let { domain ->
        AutonomyScopeEditorDialog(
            domain = domain,
            initialScope = policy.scopes[domain].orEmpty(),
            initialExpiry = policy.expiry[domain] ?: 0L,
            now = now,
            onDismiss = { scopeEditDomain = null },
            onSave = { scope, expiry ->
                onSetScope(domain, scope)
                onSetExpiry(domain, expiry)
                scopeEditDomain = null
            },
        )
    }
}

@Composable
private fun AutonomyScopeEditorDialog(
    domain: AutonomyDomain,
    initialScope: String,
    initialExpiry: Long,
    now: Long,
    onDismiss: () -> Unit,
    onSave: (String, Long) -> Unit,
) {
    var scope by remember(domain) { mutableStateOf(initialScope) }
    var expiry by remember(domain) { mutableStateOf(initialExpiry) }
    val scopeState = rememberDraftTextFieldState(scope) { scope = it }
    GlassDialog(
        show = true,
        title = stringResource(domain.titleRes()),
        backdrop = currentGlassOverlayBackdrop(),
        onDismissRequest = onDismiss,
    ) {
        TextField(
            state = scopeState,
            label = stringResource(R.string.ui2_autonomy_scope_hint),
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        )
        Text(
            text = stringResource(R.string.ui2_autonomy_expiry),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ExpiryOption(0L, R.string.ui2_autonomy_expiry_never, expiry) { expiry = 0L }
            ExpiryOption(now + DAY_MILLIS, R.string.ui2_autonomy_expiry_day, expiry) { expiry = now + DAY_MILLIS }
            ExpiryOption(now + 7 * DAY_MILLIS, R.string.ui2_autonomy_expiry_week, expiry) { expiry = now + 7 * DAY_MILLIS }
            ExpiryOption(now + 30 * DAY_MILLIS, R.string.ui2_autonomy_expiry_month, expiry) { expiry = now + 30 * DAY_MILLIS }
        }
        LumenDialogActions(
            confirmText = stringResource(R.string.ui2_autonomy_save),
            onCancel = onDismiss,
            onConfirm = { onSave(scope.trim(), expiry) },
        )
    }
}

@Composable
private fun ExpiryOption(value: Long, labelRes: Int, selected: Long, onSelect: () -> Unit) {
    TextButton(
        text = stringResource(labelRes),
        onClick = onSelect,
        colors = if (value == selected || (value != 0L && selected != 0L && kotlin.math.abs(value - selected) < DAY_MILLIS)) {
            top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.primary)
        } else {
            top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColors()
        },
    )
}

@Composable
private fun autonomyModeLabel(policy: AutonomyPolicy): String = when (policy.derivedMode()) {
    AutonomyMode.ALWAYS_CONFIRM -> stringResource(R.string.ui2_autonomy_mode_confirm)
    AutonomyMode.PARTIAL_AUTO -> {
        val names = policy.automaticDomains().map { stringResource(it.titleRes()) }
        stringResource(R.string.ui2_autonomy_mode_partial, names.joinToString("、"))
    }
    AutonomyMode.ALL_DELEGABLE_AUTO -> stringResource(R.string.ui2_autonomy_mode_all)
}

@Composable
private fun autonomyScopeSummary(policy: AutonomyPolicy, domain: AutonomyDomain, now: Long): String {
    val scope = policy.scopes[domain]?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.ui2_autonomy_scope_hint)
    val expiry = policy.expiry[domain]
    return if (expiry != null && expiry > now) {
        val formatted = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(expiry))
        "$scope · ${stringResource(R.string.ui2_autonomy_expiry_value, formatted)}"
    } else {
        scope
    }
}

private const val DAY_MILLIS = 24L * 60 * 60 * 1000

private fun AutonomyDomain.titleRes(): Int = when (this) {
    AutonomyDomain.LOCAL_FILES -> R.string.ui2_autonomy_domain_files
    AutonomyDomain.SYSTEM_SETTINGS -> R.string.ui2_autonomy_domain_settings
    AutonomyDomain.EXTERNAL_ACTIONS -> R.string.ui2_autonomy_domain_external
    AutonomyDomain.BACKGROUND_CONTROL -> R.string.ui2_autonomy_domain_background
    AutonomyDomain.NETWORK -> R.string.ui2_autonomy_domain_network
    AutonomyDomain.PAYMENTS -> R.string.ui2_autonomy_domain_payments
}

private fun AutonomyDomain.summaryRes(): Int = when (this) {
    AutonomyDomain.LOCAL_FILES -> R.string.ui2_autonomy_domain_files_summary
    AutonomyDomain.SYSTEM_SETTINGS -> R.string.ui2_autonomy_domain_settings_summary
    AutonomyDomain.EXTERNAL_ACTIONS -> R.string.ui2_autonomy_domain_external_summary
    AutonomyDomain.BACKGROUND_CONTROL -> R.string.ui2_autonomy_domain_background_summary
    AutonomyDomain.NETWORK -> R.string.ui2_autonomy_domain_network_summary
    AutonomyDomain.PAYMENTS -> R.string.ui2_autonomy_domain_payments_summary
}

@Composable
private fun NavigationChevron() {
    BasicText(
        text = "›",
        style = LumenType.Title1.copy(color = Lumen.colors.label3),
    )
}
