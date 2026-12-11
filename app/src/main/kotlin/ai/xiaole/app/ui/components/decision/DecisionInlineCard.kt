package ai.xiaole.app.ui.components.decision

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.SettingsTextField
import ai.xiaole.app.ui.design.Lumen
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Stateless Decision renderer shared by P21/P30/P32. */
@Composable
internal fun DecisionInlineCard(
    decision: DecisionUiState,
    onAllow: () -> Unit,
    onReject: () -> Unit,
    onShowRationaleAndAlternatives: () -> Unit,
    onModifyInstruction: () -> Unit,
    modifier: Modifier = Modifier,
    /** 非 null 时在按钮上方显示”可选拒绝理由”输入框；状态由调用方持有，卡片本身保持无状态。 */
    rejectReason: String? = null,
    onRejectReasonChange: ((String) -> Unit)? = null,
) {
    val lumenIdentity = Lumen.identity
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(decision.actionDescription, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            decision.impactScope?.let { Text("${stringResource(R.string.ui2_decision_impact_scope)}: $it") }
            decision.riskLevel?.let { level ->
                val spec = ai.xiaole.app.ui.components.StatusMatrix.of(level.toRiskLevelKey())
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ai.xiaole.app.ui.components.StatusSpecIndicator(spec = spec, size = 16.dp)
                    Text(stringResource(spec.labelRes))
                }
            }
            decision.reversible?.let { reversible ->
                Text(
                    if (reversible) stringResource(R.string.ui2_decision_reversible)
                    else stringResource(R.string.ui2_decision_irreversible),
                )
            }
            decision.compensationAdvice?.let {
                Text("${stringResource(R.string.ui2_decision_compensation)}: $it")
            }
            if (decision.resolution == null) {
                Text(stringResource(R.string.ui2_decision_waiting))
                if (onRejectReasonChange != null) {
                    SettingsTextField(
                        label = stringResource(R.string.ui2_decision_reject_reason_hint),
                        value = rejectReason.orEmpty(),
                        singleLine = false,
                        onChange = onRejectReasonChange,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = stringResource(R.string.ui2_decision_allow_once),
                        onClick = onAllow,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(decision.onReject.rejectLabel().stringId()),
                        onClick = onReject,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        stringResource(R.string.ui2_decision_rationale_alternatives),
                        color = lumenIdentity.solid,
                        modifier = Modifier.weight(1f).then(Modifier).clickableRole(onShowRationaleAndAlternatives),
                    )
                    Text(
                        stringResource(R.string.ui2_decision_modify_instruction),
                        color = lumenIdentity.solid,
                        modifier = Modifier.weight(1f).then(Modifier).clickableRole(onModifyInstruction),
                    )
                }
            } else {
                Text(stringResource(decision.resolution.stringId()))
            }
            Spacer(Modifier.height(1.dp))
        }
    }
}

private fun DecisionRejectLabel.stringId(): Int = when (this) {
    DecisionRejectLabel.END_RUN -> R.string.ui2_decision_reject_end_run
    DecisionRejectLabel.SKIP_ACTION -> R.string.ui2_decision_reject_skip
}

private fun DecisionResolutionUi.stringId(): Int = when (this) {
    DecisionResolutionUi.ALLOWED -> R.string.ui2_decision_resolved_allowed
    DecisionResolutionUi.SKIPPED -> R.string.ui2_decision_resolved_skipped
    DecisionResolutionUi.ENDED_RUN -> R.string.ui2_decision_resolved_ended
}

private fun Modifier.clickableRole(onClick: () -> Unit): Modifier = clickable(onClick = onClick)
