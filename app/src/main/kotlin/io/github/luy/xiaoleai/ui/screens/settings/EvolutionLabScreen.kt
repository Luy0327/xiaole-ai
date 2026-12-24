package io.github.luy.xiaoleai.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.evolution.MemoryRankingPolicy
import io.github.luy.xiaoleai.data.repository.EvolutionLabRepository
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MaplePrimaryButton
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 进化实验室：运行记忆召回排序的隔离对照实验，确认后才替换线上排序并可恢复基线。 */
@Composable
internal fun EvolutionLabScreen(onBack: () -> Unit) {
    val state by EvolutionLabRepository.state.collectAsStateWithLifecycle()
    val report = state.report
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAdoptConfirm by remember { mutableStateOf(false) }

    ScaffoldPage(
        title = stringResource(R.string.maple_evolution_title),
        onBack = onBack,
    ) {
        item(key = "evolution_note") {
            Text(
                text = stringResource(R.string.maple_evolution_note),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(
                    horizontal = MapleDimens.PageHorizontal,
                    vertical = MapleDimens.PageTopSpacing,
                ),
            )
        }
        item(key = "evolution_policy") {
            Text(
                text = stringResource(R.string.maple_evolution_current_policy, policyLabel(state.policy)),
                style = MiuixTheme.textStyles.body2,
                modifier = Modifier.padding(
                    horizontal = MapleDimens.PageHorizontal,
                    vertical = MapleDimens.PageTopSpacing,
                ),
            )
        }
        item(key = "evolution_run") {
            MaplePrimaryButton(
                text = stringResource(
                    if (state.isRunning) R.string.maple_evolution_running else R.string.maple_evolution_run,
                ),
                enabled = !state.isRunning,
                onClick = { scope.launch(Dispatchers.Default) { EvolutionLabRepository.runExperiment() } },
                modifier = Modifier.padding(
                    horizontal = MapleDimens.PageHorizontal,
                    vertical = MapleDimens.PageTopSpacing,
                ),
            )
        }
        state.error?.let { error ->
            item(key = "evolution_error") {
                MapleErrorState(
                    message = error,
                    title = stringResource(R.string.maple_evolution_failed),
                    onAction = { scope.launch(Dispatchers.Default) { EvolutionLabRepository.runExperiment() } },
                    modifier = Modifier.padding(horizontal = MapleDimens.PageHorizontal),
                )
            }
        }
        if (state.isRunning) {
            item(key = "evolution_loading") {
                MapleLoadingState(
                    text = stringResource(R.string.maple_evolution_running),
                    modifier = Modifier.padding(horizontal = MapleDimens.PageHorizontal),
                )
            }
        }
        if (report == null) {
            item(key = "evolution_no_report") {
                Text(
                    text = stringResource(R.string.maple_evolution_no_report),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(
                        horizontal = MapleDimens.PageHorizontal,
                        vertical = MapleDimens.PageTopSpacing,
                    ),
                )
            }
        } else {
            item(key = "evolution_problem") {
                Column(
                    modifier = Modifier.padding(
                        horizontal = MapleDimens.PageHorizontal,
                        vertical = MapleDimens.PageTopSpacing,
                    ),
                ) {
                    Text(text = stringResource(R.string.maple_evolution_problem), style = MiuixTheme.textStyles.footnote1)
                    Text(text = report.problem, style = MiuixTheme.textStyles.body2)
                    Text(
                        text = stringResource(R.string.maple_evolution_acceptance),
                        style = MiuixTheme.textStyles.footnote1,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(text = report.acceptance, style = MiuixTheme.textStyles.body2)
                }
            }
            settingsGroup(key = "evolution_samples", titleRes = R.string.maple_evolution_results_section) {
                report.outcomes.forEach { outcome ->
                    val pass = stringResource(R.string.maple_evolution_pass)
                    val fail = stringResource(R.string.maple_evolution_fail)
                    BasicComponent(
                        title = outcome.summary,
                        summary = stringResource(
                            R.string.maple_evolution_sample_summary,
                            if (outcome.baselinePassed) pass else fail,
                            if (outcome.candidatePassed) pass else fail,
                            if (outcome.heldOut) stringResource(R.string.maple_evolution_heldout) else "",
                        ) + "\n" + stringResource(
                            R.string.maple_evolution_sample_pick,
                            outcome.baselineChoice,
                            outcome.candidateChoice,
                        ),
                    )
                }
            }
            item(key = "evolution_verdict") {
                Text(
                    text = stringResource(
                        if (report.candidateBetter) R.string.maple_evolution_verdict_improved
                        else R.string.maple_evolution_verdict_not_improved,
                    ),
                    style = MiuixTheme.textStyles.body2,
                    modifier = Modifier.padding(
                        horizontal = MapleDimens.PageHorizontal,
                        vertical = MapleDimens.PageTopSpacing,
                    ),
                )
            }
            item(key = "evolution_limitations") {
                Text(
                    text = stringResource(R.string.maple_evolution_limitations),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(
                        horizontal = MapleDimens.PageHorizontal,
                        vertical = MapleDimens.PageTopSpacing,
                    ),
                )
            }
            if (state.policy == MemoryRankingPolicy.CANDIDATE) {
                item(key = "evolution_restore") {
                    MaplePrimaryButton(
                        text = stringResource(R.string.maple_evolution_restore),
                        onClick = {
                            EvolutionLabRepository.restoreBaseline()
                            Toast.makeText(context, R.string.maple_evolution_restored_toast, Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.padding(
                            horizontal = MapleDimens.PageHorizontal,
                            vertical = MapleDimens.PageTopSpacing,
                        ),
                    )
                }
            } else if (report.candidateBetter) {
                item(key = "evolution_adopt") {
                    MaplePrimaryButton(
                        text = stringResource(R.string.maple_evolution_adopt),
                        onClick = { showAdoptConfirm = true },
                        modifier = Modifier.padding(
                            horizontal = MapleDimens.PageHorizontal,
                            vertical = MapleDimens.PageTopSpacing,
                        ),
                    )
                }
            }
        }
    }

    if (showAdoptConfirm) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.maple_evolution_adopt_confirm_title),
            summary = stringResource(R.string.maple_evolution_adopt_confirm_body),
            onDismissRequest = { showAdoptConfirm = false },
        ) {
            DialogActions(
                confirmText = stringResource(R.string.maple_evolution_adopt),
                cancelText = stringResource(R.string.maple_evolution_cancel),
                onConfirm = {
                    val adopted = EvolutionLabRepository.adoptCandidate()
                    showAdoptConfirm = false
                    if (adopted) {
                        Toast.makeText(context, R.string.maple_evolution_adopted_toast, Toast.LENGTH_SHORT).show()
                    }
                },
                onCancel = { showAdoptConfirm = false },
            )
        }
    }
}

@Composable
private fun policyLabel(policy: MemoryRankingPolicy): String = when (policy) {
    MemoryRankingPolicy.BASELINE -> stringResource(R.string.maple_evolution_policy_baseline)
    MemoryRankingPolicy.CANDIDATE -> stringResource(R.string.maple_evolution_policy_candidate)
}
