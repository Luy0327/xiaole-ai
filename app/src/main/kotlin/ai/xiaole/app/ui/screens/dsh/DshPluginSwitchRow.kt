package ai.xiaole.app.ui.screens.dsh

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.ItemDescriptionDialog
import ai.xiaole.app.ui.components.TopLayer
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.model.DshPluginItemUi
import ai.xiaole.app.ui.model.localizedDisplayText
import ai.xiaole.app.ui.model.localizedPluginType
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Delete
import top.yukonga.miuix.kmp.icon.glass.Info
import top.yukonga.miuix.kmp.icon.glass.More
import top.yukonga.miuix.kmp.icon.glass.Refresh

@Composable
internal fun DshPluginSwitchRow(
    plugin: DshPluginItemUi,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onViewDetail: () -> Unit,
    onUninstall: () -> Unit,
    onUpdate: () -> Unit,
) {
    var showDescription by remember(plugin.packageName) { mutableStateOf(false) }
    val description = plugin.description.ifBlank { stringResource(R.string.dsh_plugin_detail_description) }
    var showMenu by remember { mutableStateOf(false) }
    val moreAnchor = rememberGlassPopupAnchor()
    val overlayBackdrop = currentGlassOverlayBackdrop()

    BasicComponent(
        enabled = enabled,
        onClick = { onToggle(!plugin.enabled) },
        endActions = {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .glassPopupAnchor(
                        anchor = moreAnchor,
                        cornerRadius = 16.dp,
                    )
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { showMenu = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Glass.More,
                    contentDescription = stringResource(R.string.action_more),
                    modifier = Modifier
                        .size(20.dp)
                        .glassPopupAnchorContent(moreAnchor),
                    tint = Lumen.colors.label2,
                )
            }
            Spacer(modifier = Modifier.width(LumenSpace.X8))
            Switch(
                checked = plugin.enabled,
                onCheckedChange = onToggle,
                enabled = enabled,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        },
    ) {
        Text(
            text = plugin.name,
            style = LumenType.Subhead,
            fontWeight = FontWeight.Medium,
            color = if (enabled) Lumen.colors.label1 else Lumen.colors.label3,
        )
        Text(
            text = buildString {
                append(plugin.localizedPluginType())
                append(" · ")
                append(plugin.version)
                append(" · ")
                append(plugin.source.localizedDisplayText())
                if (plugin.updateAvailable) {
                    append(" · ")
                    append(stringResource(R.string.dsh_plugin_update_available))
                }
            },
            style = LumenType.Caption,
            color = if (enabled) Lumen.colors.label2 else Lumen.colors.label3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        if (plugin.description.isNotBlank()) {
            Text(
                text = plugin.description,
                style = LumenType.Footnote,
                color = if (enabled) Lumen.colors.label2 else Lumen.colors.label3,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
    TopLayer {
        GlassTransformPopup(
            show = showMenu,
            onDismissRequest = { showMenu = false },
            anchor = moreAnchor,
            backdrop = overlayBackdrop,
            visuals = if (Lumen.reduceTransparency) {
                GlassPopupDefaults.visuals(containerColor = Lumen.colors.surfaceRaised)
            } else GlassPopupDefaults.visuals(),
            anchorContent = {
                Icon(
                    imageVector = MiuixIcons.Glass.More,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = Lumen.colors.label2,
                )
            },
        ) {
            GlassPopupItem(
                text = stringResource(R.string.dsh_plugin_view_detail),
                icon = MiuixIcons.Glass.Info,
                onClick = {
                    showMenu = false
                    onViewDetail()
                },
            )
            if (plugin.updateAvailable) {
                GlassPopupItem(
                    text = stringResource(R.string.dsh_plugin_update),
                    icon = MiuixIcons.Glass.Refresh,
                    enabled = enabled,
                    onClick = {
                        showMenu = false
                        if (enabled) onUpdate()
                    },
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(
                    horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                    vertical = GlassPopupDefaults.DividerPaddingVertical,
                ),
                thickness = GlassPopupDefaults.DividerThickness,
            )
            GlassPopupItem(
                text = stringResource(R.string.dsh_plugin_uninstall),
                icon = MiuixIcons.Glass.Delete,
                enabled = enabled,
                contentColor = Lumen.colors.statusContent.error,
                onClick = {
                    showMenu = false
                    if (enabled) onUninstall()
                },
            )
        }
    }
    ItemDescriptionDialog(
        show = showDescription,
        title = plugin.name,
        description = description,
        onDismiss = { showDescription = false },
    )
}
