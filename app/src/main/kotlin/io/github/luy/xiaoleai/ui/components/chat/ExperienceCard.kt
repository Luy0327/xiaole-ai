package io.github.luy.xiaoleai.ui.components.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.experience.ExperienceNoticeSnapshot
import io.github.luy.xiaoleai.agent.experience.ExperienceToolCatalog
import io.github.luy.xiaoleai.data.model.ExperienceStatus
import io.github.luy.xiaoleai.data.repository.ExperienceRepository
import io.github.luy.xiaoleai.ui.components.maple.MapleCrossfade
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleExpand
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.color
import io.github.luy.xiaoleai.ui.model.ToolActivityMessageUi
import io.github.luy.xiaoleai.ui.model.ToolActivityStatusUi
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/** 点开成长提示卡片的动作；由首页导航层提供。 */
internal fun interface GrowthNavigator {
    fun open()
}

internal val LocalGrowthNavigator = staticCompositionLocalOf<GrowthNavigator?> { null }

/** 经验工具成功且带有状态快照时显示为成长提示卡片；其余情况留给工作过程工具行。 */
internal fun ToolActivityMessageUi.isExperienceCard(): Boolean =
    toolName == ExperienceToolCatalog.WRITE_TOOL_NAME &&
        status == ToolActivityStatusUi.Success &&
        ExperienceNoticeSnapshot.decode(command) != null

/**
 * 对话中的成长提示：新记录、验证、撤回或复用的经验及当前状态。
 * 点击卡片打开成长页查看依据与全部记录。
 */
@Composable
internal fun ExperienceCard(
    message: ToolActivityMessageUi,
    modifier: Modifier = Modifier,
) {
    val snapshot = remember(message.command, message.status) {
        if (message.status == ToolActivityStatusUi.Success) ExperienceNoticeSnapshot.decode(message.command) else null
    }
    if (snapshot == null) {
        ToolActivityInline(message, onOpenBrowser = {}, showBrowserShortcut = false, modifier = modifier)
        return
    }
    val navigator = LocalGrowthNavigator.current
    var expanded by remember(snapshot.id) { mutableStateOf(false) }
    val records by ExperienceRepository.state.collectAsStateWithLifecycle()
    val current = records.firstOrNull { it.id == snapshot.id }
    val status = current?.status?.wire ?: snapshot.status
    val statement = current?.statement ?: snapshot.statement
    val reuseCount = current?.reuseCount ?: snapshot.reuseCount
    val statusLabel = when (status) {
        ExperienceStatus.CANDIDATE.wire -> stringResource(R.string.maple_growth_section_candidate)
        ExperienceStatus.VERIFIED.wire -> stringResource(R.string.maple_growth_section_verified)
        ExperienceStatus.REVOKED.wire -> stringResource(R.string.maple_growth_section_revoked)
        else -> status
    }
    val statusTone = when (status) {
        ExperienceStatus.CANDIDATE.wire -> MapleTone.Warning
        ExperienceStatus.VERIFIED.wire -> MapleTone.Positive
        ExperienceStatus.REVOKED.wire -> MapleTone.Neutral
        else -> MapleTone.Neutral
    }
    val meta = buildString {
        append(statusLabel)
        if (reuseCount > 0) {
            append(" · ")
            append(stringResource(R.string.maple_growth_reuse_count, reuseCount))
        }
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MapleDimens.PageHorizontal, vertical = MapleDimens.IconEndPadding),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = true,
        onClick = { expanded = !expanded },
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MapleDimens.CardContentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Psychology,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(MapleDimens.IconSize),
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = statement.take(120),
                    style = MiuixTheme.textStyles.body1,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                MapleCrossfade(
                    state = meta to statusTone,
                    modifier = Modifier.padding(top = 2.dp),
                ) { (label, tone) ->
                    Text(
                        text = label,
                        style = MiuixTheme.textStyles.footnote2,
                        color = tone.color(),
                    )
                }
            }
        }
        MapleExpand(visible = expanded) {
            Column(modifier = Modifier.padding(horizontal = MapleDimens.CardContentPadding, vertical = MapleDimens.IconEndPadding)) {
                Text(
                    text = stringResource(R.string.maple_growth_card_expanded_summary),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (navigator != null) {
                    MapleInlineButton(
                        text = stringResource(R.string.maple_growth_open),
                        onClick = navigator::open,
                        primary = true,
                        modifier = Modifier.padding(top = MapleDimens.IconEndPadding),
                    )
                }
            }
        }
    }
}
