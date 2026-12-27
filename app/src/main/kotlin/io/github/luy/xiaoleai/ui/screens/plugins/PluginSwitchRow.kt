package io.github.luy.xiaoleai.ui.screens.plugins

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.TopLayer
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.model.SkillItemUi
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 插件行：开关 + 更多菜单（移到分组、导出 ZIP、移除）。 */
@Composable
internal fun PluginSwitchRow(
    plugin: SkillItemUi,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onExport: (() -> Unit)?,
    onMove: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    var showMenu by remember { mutableStateOf(false) }
    val moreAnchor = rememberGlassPopupAnchor()
    val backdrop = currentGlassOverlayBackdrop()
    val haptics = rememberMapleHaptics()

    BasicComponent(
        enabled = enabled,
        onClick = { onToggle(!plugin.enabled) },
        endActions = {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .glassPopupAnchor(anchor = moreAnchor, cornerRadius = MapleDimens.ButtonCorner)
                    .size(MapleDimens.InlineButtonHeight)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, enabled = enabled) {
                        haptics.click()
                        showMenu = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MapleIcons.More,
                    contentDescription = stringResource(R.string.maple_plugin_more_named, plugin.name),
                    modifier = Modifier.size(MapleDimens.ButtonIconSize).glassPopupAnchorContent(moreAnchor),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
            Spacer(modifier = Modifier.width(MapleDimens.IconEndPadding))
            Switch(
                checked = plugin.enabled,
                onCheckedChange = onToggle,
                enabled = enabled,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        },
    ) {
        Column {
            Text(
                text = plugin.name,
                style = MiuixTheme.textStyles.headline1,
                color = if (enabled) MiuixTheme.colorScheme.onBackground else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            plugin.description.takeIf { it.isNotBlank() }?.let { description ->
                Text(
                    text = description,
                    style = MiuixTheme.textStyles.body2,
                    color = if (enabled) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
    TopLayer {
        GlassTransformPopup(
            show = showMenu,
            onDismissRequest = { showMenu = false },
            anchor = moreAnchor,
            backdrop = backdrop,
            anchorContent = {
                Icon(
                    imageVector = MapleIcons.More,
                    contentDescription = null,
                    modifier = Modifier.size(MapleDimens.ButtonIconSize),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            },
        ) {
            if (onMove != null) {
                GlassPopupItem(
                    text = stringResource(R.string.maple_skills_group_move_skill),
                    icon = Icons.Rounded.Folder,
                    onClick = {
                        showMenu = false
                        haptics.click()
                        onMove()
                    },
                )
            }
            if (onExport != null) {
                GlassPopupItem(
                    text = stringResource(R.string.maple_plugin_export),
                    icon = Icons.Rounded.UploadFile,
                    onClick = {
                        showMenu = false
                        haptics.click()
                        onExport()
                    },
                )
            }
            if (onDelete != null) {
                GlassPopupItem(
                    text = stringResource(R.string.maple_plugin_delete_confirm),
                    icon = MapleIcons.Delete,
                    contentColor = MiuixTheme.colorScheme.error,
                    onClick = {
                        showMenu = false
                        haptics.click()
                        onDelete()
                    },
                )
            }
        }
    }
}
