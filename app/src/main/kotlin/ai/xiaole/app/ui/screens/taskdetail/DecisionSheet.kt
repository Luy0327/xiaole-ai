package ai.xiaole.app.ui.screens.taskdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.design.LumenDialogActions
import ai.xiaole.app.ui.components.SettingsTextField
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.components.decision.DecisionOnRejectUi
import ai.xiaole.app.ui.components.decision.DecisionResolutionUi
import ai.xiaole.app.ui.components.decision.DecisionRiskLevelUi
import ai.xiaole.app.ui.components.decision.DecisionUiState
import ai.xiaole.app.ui.components.decision.toRiskLevelKey
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 决策面板（改造方案 §2.2）：在当前页底部弹出，同一 Decision 的权威呈现。
 * 只显示 Runtime 已提供的字段；缺失的风险/备选/证据不推测，也不提供批量允许或长期自动规则。
 */
@Composable
internal fun DecisionSheet(
    decision: DecisionUiState,
    onAllow: () -> Unit,
    /** 参数为可选拒绝理由（已去首尾空格，空则为 null）。 */
    onReject: (String?) -> Unit,
    onDismiss: () -> Unit,
    position: Int = 1,
    total: Int = 1,
) {
    var confirmAllow by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var confirmReject by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var rejectReason by androidx.compose.runtime.saveable.rememberSaveable(decision.decisionId) {
        androidx.compose.runtime.mutableStateOf("")
    }
    val riskText = when (decision.riskLevel) {
        DecisionRiskLevelUi.LOW -> stringResource(R.string.ui2_decision_risk_low)
        DecisionRiskLevelUi.MEDIUM -> stringResource(R.string.ui2_decision_risk_medium)
        DecisionRiskLevelUi.HIGH -> stringResource(R.string.ui2_decision_risk_high)
        null -> stringResource(R.string.ui2_decision_risk_unavailable)
    }
    val rejectLabel = stringResource(decision.onReject.rejectLabelRes())
    val resolutionText = when (decision.resolution) {
        DecisionResolutionUi.ALLOWED -> stringResource(R.string.ui2_decision_resolved_allowed)
        DecisionResolutionUi.SKIPPED -> stringResource(R.string.ui2_decision_resolved_skipped)
        DecisionResolutionUi.ENDED_RUN -> stringResource(R.string.ui2_decision_resolved_ended)
        null -> null
    }

    GlassBottomSheet(
        show = true,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.ui2_decision_detail_title),
        onDismissRequest = onDismiss,
    ) { _ ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        if (total > 1) {
            run {
                Text(
                    text = stringResource(R.string.ui2_decision_queue_position, position, total),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        run {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(decision.actionDescription, style = MiuixTheme.textStyles.title1)
                    Text(
                        text = decision.impactScope
                            ?: stringResource(R.string.ui2_decision_impact_unavailable),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        run {
            SmallTitle(stringResource(R.string.ui2_decision_risk))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        decision.riskLevel?.let { level ->
                            ai.xiaole.app.ui.components.StatusSpecIndicator(
                                spec = ai.xiaole.app.ui.components.StatusMatrix.of(
                                    level.toRiskLevelKey(),
                                ),
                                size = 18.dp,
                            )
                        }
                        Text(text = riskText, style = MiuixTheme.textStyles.body1)
                    }
                    Text(
                        text = when (decision.reversible) {
                            true -> stringResource(R.string.ui2_decision_reversible)
                            false -> stringResource(R.string.ui2_decision_irreversible)
                            null -> stringResource(R.string.ui2_decision_reversibility_unavailable)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    decision.compensationAdvice?.let {
                        Text(it, style = MiuixTheme.textStyles.footnote1)
                    }
                    if (decision.involvesPayment) {
                        Text(
                            text = stringResource(R.string.ui2_decision_payment_notice),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        run {
            SmallTitle(stringResource(R.string.ui2_decision_rationale_alternatives))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = decision.policyEvaluation
                            ?: stringResource(R.string.ui2_decision_policy_unavailable),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = decision.recommendedOption
                            ?: stringResource(R.string.ui2_decision_no_recommendation),
                        style = MiuixTheme.textStyles.body1,
                    )
                    Text(
                        text = decision.evidenceReference
                            ?: stringResource(R.string.ui2_decision_evidence_unavailable),
                        style = MiuixTheme.textStyles.footnote1,
                    )
                }
            }
        }
        run {
            val alternatives = decision.alternatives
                .ifEmpty { listOf(stringResource(R.string.ui2_decision_no_alternatives)) }
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    alternatives.forEach { Text(it, style = MiuixTheme.textStyles.body1) }
                }
            }
        }
        run {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (decision.resolution == null) {
                        Text(stringResource(R.string.ui2_decision_waiting))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = stringResource(R.string.ui2_decision_allow_once),
                                onClick = { confirmAllow = true },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = rejectLabel,
                                onClick = { confirmReject = true },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = stringResource(R.string.ui2_decision_single_grant_only),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    } else {
                        Text(
                            text = resolutionText.orEmpty(),
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        }
    }

    if (confirmAllow) {
        GlassDialog(
            show = true,
            title = stringResource(R.string.ui2_decision_allow_confirm_title),
            summary = stringResource(R.string.ui2_decision_allow_confirm_message),
            backdrop = currentGlassOverlayBackdrop(),
            onDismissRequest = { confirmAllow = false },
        ) {
            LumenDialogActions(
                confirmText = stringResource(R.string.ui2_decision_allow_once),
                onCancel = { confirmAllow = false },
                onConfirm = {
                    confirmAllow = false
                    onAllow()
                },
            )
        }
    }
    if (confirmReject) {
        GlassDialog(
            show = true,
            title = rejectLabel,
            summary = when (decision.onReject) {
                DecisionOnRejectUi.END_RUN -> stringResource(R.string.ui2_decision_reject_end_message)
                DecisionOnRejectUi.SKIP_ACTION -> stringResource(R.string.ui2_decision_reject_skip_message)
            },
            backdrop = currentGlassOverlayBackdrop(),
            onDismissRequest = { confirmReject = false },
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsTextField(
                    label = stringResource(R.string.ui2_decision_reject_reason_hint),
                    value = rejectReason,
                    singleLine = false,
                    onChange = { rejectReason = it },
                )
                LumenDialogActions(
                    confirmText = rejectLabel,
                    destructive = decision.onReject == DecisionOnRejectUi.END_RUN,
                    onCancel = { confirmReject = false },
                    onConfirm = {
                        confirmReject = false
                        onReject(rejectReason.trim().takeIf { it.isNotEmpty() })
                    },
                )
            }
        }
    }
}

private fun DecisionOnRejectUi.rejectLabelRes(): Int = when (this) {
    DecisionOnRejectUi.END_RUN -> R.string.ui2_decision_reject_end_run
    DecisionOnRejectUi.SKIP_ACTION -> R.string.ui2_decision_reject_skip
}
