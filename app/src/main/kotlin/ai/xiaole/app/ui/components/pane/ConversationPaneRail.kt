package ai.xiaole.app.ui.components.pane

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.model.ConversationPaneUiState
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.NewMessage
import top.yukonga.miuix.kmp.icon.glass.Sidebar

internal data class ConversationRailAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/** Compact navigation has its own content; it never squeezes the full search/list layout to 76dp. */
@Composable
internal fun ConversationPaneRail(
    state: ConversationPaneUiState,
    width: Dp,
    onExpand: (() -> Unit)?,
    onNewConversation: () -> Unit,
    onConversationSelected: (String) -> Unit,
    actions: List<ConversationRailAction>,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.width(width).fillMaxHeight().background(Lumen.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
    ) {
        if (onExpand != null) item("expand") {
            RailAction(MiuixIcons.Glass.Sidebar, stringResource(R.string.ui_expand_navigation), onExpand)
        }
        item("new") { RailAction(MiuixIcons.Glass.NewMessage, stringResource(R.string.action_new_conversation), onNewConversation) }
        items(actions, key = { it.label }) { action -> RailAction(action.icon, action.label, action.onClick) }
        items(state.conversations, key = { "conversation:${it.id}" }) { conversation ->
            val selected = conversation.id == state.selectedConversationId
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape)
                    .background(if (selected) Lumen.identity.soft else Lumen.colors.fill1)
                    .semantics { contentDescription = conversation.title }
                    .clickable(role = Role.Button) { onConversationSelected(conversation.id) },
                contentAlignment = Alignment.Center,
            ) {
                Text(conversation.characterName?.take(1) ?: conversation.title.take(1).ifBlank { "·" },
                    style = LumenType.Title2, color = Lumen.colors.label1)
            }
        }
    }
}

@Composable
private fun RailAction(icon: ImageVector, label: String, action: () -> Unit) {
    IconButton(onClick = action, minWidth = 44.dp, minHeight = 44.dp) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp), tint = Lumen.colors.label1)
    }
}
