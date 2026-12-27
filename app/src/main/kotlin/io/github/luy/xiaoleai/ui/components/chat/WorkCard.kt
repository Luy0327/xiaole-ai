package io.github.luy.xiaoleai.ui.components.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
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
import io.github.luy.xiaoleai.agent.work.WorkCardSnapshot
import io.github.luy.xiaoleai.agent.work.WorkToolCatalog
import io.github.luy.xiaoleai.data.repository.WorkRepository
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleExpand
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.rememberHapticClick
import io.github.luy.xiaoleai.ui.model.ToolActivityMessageUi
import io.github.luy.xiaoleai.ui.model.ToolActivityStatusUi
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/** 聊天里点开作品卡片的动作；由首页的导航层提供。 */
internal fun interface WorkCardNavigator {
    fun open(workId: String, versionId: String?)
}

internal val LocalWorkCardNavigator = staticCompositionLocalOf<WorkCardNavigator?> { null }

/** 作品卡片只在工具成功且带有作品快照时出现；失败和进行中的调用留在工作过程里。 */
internal fun ToolActivityMessageUi.isWorkCard(): Boolean =
    toolName == WorkToolCatalog.TOOL_NAME &&
        status == ToolActivityStatusUi.Success &&
        WorkCardSnapshot.decode(command) != null

/**
 * 对话中的作品卡片：标题、版本和打开按钮。
 * 点开的是这条消息交付的那一版（快照里的版本），不是作品后来更新的版本。
 */
@Composable
internal fun WorkCard(
    message: ToolActivityMessageUi,
    modifier: Modifier = Modifier,
) {
    val snapshot = remember(message.command, message.status) {
        if (message.status == ToolActivityStatusUi.Success) WorkCardSnapshot.decode(message.command) else null
    }
    if (snapshot == null) {
        ToolActivityInline(message, onOpenBrowser = {}, showBrowserShortcut = false, modifier = modifier)
        return
    }
    val work by remember(snapshot.workId) { WorkRepository.observeWork(snapshot.workId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val navigator = LocalWorkCardNavigator.current
    val title = work?.title ?: stringResource(R.string.maple_work_route_title)
    var expanded by remember(snapshot.workId, snapshot.versionId) { mutableStateOf(false) }

    val canOpen = work != null && navigator != null
    val openWork = rememberHapticClick { if (canOpen) navigator?.open(snapshot.workId, snapshot.versionId) }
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
                imageVector = Icons.Rounded.Apps,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(MapleDimens.IconSize),
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.maple_work_version_label, snapshot.version),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            MapleInlineButton(
                text = stringResource(R.string.maple_work_open),
                onClick = openWork,
                enabled = canOpen,
                primary = true,
            )
        }
        MapleExpand(visible = expanded) {
            Column(modifier = Modifier.padding(horizontal = MapleDimens.CardContentPadding, vertical = MapleDimens.IconEndPadding)) {
                Text(
                    text = stringResource(R.string.maple_work_card_expanded_summary),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (canOpen) {
                    MapleInlineButton(
                        text = stringResource(R.string.maple_work_open_run),
                        onClick = openWork,
                        primary = true,
                        modifier = Modifier.padding(top = MapleDimens.IconEndPadding),
                    )
                }
            }
        }
    }
}
