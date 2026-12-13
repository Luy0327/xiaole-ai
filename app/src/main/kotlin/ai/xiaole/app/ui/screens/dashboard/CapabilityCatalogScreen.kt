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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.rememberDraftTextFieldState
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.model.ToolGroupUi
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference

/**
 * P40 能力目录：已启用 / 可发现 / 全部 + 按目标搜索。
 * 卡片只投影既有工具开关；点击任意卡进入 P41（唯一开关主入口）。
 */
@Composable
internal fun CapabilityCatalogScreen(
    groups: List<ToolGroupUi>,
    grants: CapabilityGrantStore,
    onOpenCapability: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var section by rememberSaveable { mutableStateOf(CapabilitySection.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    val cards = remember(groups, grants) { buildCapabilityCards(groups) { grants.isEnabled(it) } }
    val filtered = filterCapabilities(cards, section, query)
    val grouped = groupCapabilities(filtered)

    ScaffoldPage(
        title = stringResource(R.string.ui2_capability_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "capability-search") {
            val searchState = rememberDraftTextFieldState(query) { query = it }
            TextField(
                state = searchState,
                label = stringResource(R.string.ui2_capability_search),
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X8),
            )
        }
        item(key = "capability-sections") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X4),
                horizontalArrangement = Arrangement.spacedBy(LumenSpace.X8),
            ) {
                CapabilitySection.entries.forEach { candidate ->
                    val selected = candidate == section
                    Card(
                        modifier = Modifier.weight(1f),
                        onClick = { section = candidate },
                    ) {
                        Text(
                            text = stringResource(candidate.labelRes()),
                            style = LumenType.Footnote,
                            color = if (selected) Lumen.identityContent else Lumen.colors.label2,
                            modifier = Modifier.padding(LumenSpace.X12),
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item(key = "capability-empty") {
                Text(
                    text = stringResource(R.string.ui2_capability_empty),
                    style = LumenType.Body1,
                    color = Lumen.colors.label2,
                    modifier = Modifier.padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X12),
                )
            }
        }
        grouped.forEach { group ->
            item(key = "capability-group-${group.advanced}") {
                SmallTitle(
                    stringResource(
                        if (group.advanced) R.string.ui2_capability_advanced else R.string.ui2_capability_common,
                    ),
                )
            }
            group.cards.forEach { card ->
                item(key = "capability-card-${card.id}") {
                    Card(modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = 4.dp)) {
                        ArrowPreference(
                            title = card.title,
                            summary = capabilityCardSummary(card),
                            onClick = { onOpenCapability(card.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun capabilityCardSummary(card: CapabilityCardUi): String {
    val status = when {
        card.enabledTools.isEmpty() -> stringResource(R.string.ui2_capability_disabled_status)
        card.enabled -> stringResource(R.string.ui2_capability_enabled_status)
        else -> stringResource(R.string.ui2_capability_partial_status)
    }
    val parts = buildList {
        add(status)
        if (card.advanced) add(stringResource(R.string.ui2_capability_advanced_badge))
        if (card.requiresRoot) add(stringResource(R.string.ui2_capability_root_required))
        add("${card.enabledCount}/${card.tools.size}")
    }
    return parts.joinToString(" · ")
}

private fun CapabilitySection.labelRes(): Int = when (this) {
    CapabilitySection.ENABLED -> R.string.ui2_capability_enabled
    CapabilitySection.DISCOVERABLE -> R.string.ui2_capability_discoverable
    CapabilitySection.ALL -> R.string.ui2_capability_all
}
