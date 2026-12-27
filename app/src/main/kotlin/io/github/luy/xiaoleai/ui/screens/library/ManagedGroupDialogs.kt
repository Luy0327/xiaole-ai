package io.github.luy.xiaoleai.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.library.ManagedGroup
import io.github.luy.xiaoleai.data.library.groupNameError
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.TopLayer
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleCrossfade
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.SettingsIcon
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 插件页与模块页的分组头：展开/收起、组内上移下移；[trailing] 放本页自己的批量开关。 */
@Composable
internal fun ManagedGroupHeader(
    group: ManagedGroup,
    memberCount: Int,
    expanded: Boolean,
    enabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onExpand: () -> Unit,
    onMove: (Int) -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    var showMenu by remember(group.id) { mutableStateOf(false) }
    val moreAnchor = rememberGlassPopupAnchor()
    val backdrop = currentGlassOverlayBackdrop()
    val haptics = rememberMapleHaptics()
    val expansionState = stringResource(
        if (expanded) R.string.maple_skills_group_expanded else R.string.maple_skills_group_collapsed,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicComponent(
            title = group.name,
            summary = stringResource(R.string.maple_managed_group_member_count, memberCount),
            modifier = Modifier.weight(1f).semantics { stateDescription = expansionState },
            onClick = {
                haptics.click()
                onExpand()
            },
            startAction = {
                MapleCrossfade(state = expanded) { isExpanded ->
                    SettingsIcon(if (isExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight)
                }
            },
            endActions = {
                trailing()
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .glassPopupAnchor(anchor = moreAnchor, cornerRadius = MapleDimens.ButtonCorner)
                        .size(MapleDimens.InlineButtonHeight)
                        .clip(CircleShape)
                        .clickable(enabled = enabled, role = Role.Button) {
                            haptics.click()
                            showMenu = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MapleIcons.More,
                        contentDescription = stringResource(R.string.maple_managed_group_more_named, group.name),
                        modifier = Modifier.size(MapleDimens.ButtonIconSize).glassPopupAnchorContent(moreAnchor),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                }
            },
        )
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
            GlassPopupItem(
                text = stringResource(R.string.maple_skills_group_move_up),
                icon = Icons.Rounded.KeyboardArrowUp,
                enabled = enabled && canMoveUp,
                onClick = {
                    showMenu = false
                    if (enabled && canMoveUp) {
                        haptics.click()
                        onMove(-1)
                    }
                },
            )
            GlassPopupItem(
                text = stringResource(R.string.maple_skills_group_move_down),
                icon = Icons.Rounded.KeyboardArrowDown,
                enabled = enabled && canMoveDown,
                onClick = {
                    showMenu = false
                    if (enabled && canMoveDown) {
                        haptics.click()
                        onMove(1)
                    }
                },
            )
        }
    }
}

/** 新建分组：与 Skill 页相同的命名校验（非空、≤80 字、忽略大小写不重名）。 */
@Composable
internal fun CreateManagedGroupDialog(
    show: Boolean,
    groups: List<ManagedGroup>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    val input = remember { TextFieldState() }
    LaunchedEffect(show) {
        if (show) input.setTextAndPlaceCursorAtEnd("")
    }
    val name = input.text.toString().trim()
    val error = groupNameError(groups, name)?.let { stringResource(it) }
    GlassDialog(
        show = show,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.maple_managed_group_create_title),
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding)) {
            GlassTextField(
                state = input,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = stringResource(R.string.maple_skills_group_name),
                enabled = enabled,
                inputTransformation = InputTransformation.maxLengthTrim(80),
                modifier = Modifier.fillMaxWidth(),
            )
            MapleInlineError(message = error)
            GroupDialogActions(
                confirmText = stringResource(R.string.maple_managed_group_create_confirm),
                confirmEnabled = enabled && name.isNotEmpty() && error == null,
                onConfirm = { onCreate(name) },
                onDismiss = onDismiss,
            )
        }
    }
}

/** 把一条插件/模块移到另一个分组；目标与当前分组相同时确认按钮不可用。 */
@Composable
internal fun MoveManagedItemDialog(
    itemName: String?,
    currentGroupId: String?,
    groups: List<ManagedGroup>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onMove: (String) -> Unit,
) {
    var retainedName by remember { mutableStateOf(itemName) }
    if (itemName != null) retainedName = itemName
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(itemName) {
        if (itemName != null) selectedGroupId = currentGroupId ?: groups.firstOrNull()?.id
    }
    val selectedIndex = groups.indexOfFirst { it.id == selectedGroupId }
    val groupNames = remember(groups) { groups.map { it.name } }
    GlassDialog(
        show = itemName != null,
        backdrop = currentGlassOverlayBackdrop(),
        title = retainedName?.let { stringResource(R.string.maple_skills_group_move_title, it) },
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding)) {
            GlassDropdownPreference(
                title = stringResource(R.string.maple_skills_group_move_target),
                items = groupNames,
                selectedIndex = selectedIndex.coerceAtLeast(0),
                backdrop = currentGlassOverlayBackdrop(),
                enabled = enabled && groups.isNotEmpty(),
                onSelectedIndexChange = { index ->
                    groups.getOrNull(index)?.let { selectedGroupId = it.id }
                },
            )
            GroupDialogActions(
                confirmText = stringResource(R.string.maple_skills_group_move_confirm),
                confirmEnabled = enabled && itemName != null && selectedIndex >= 0 && selectedGroupId != currentGroupId,
                onConfirm = { selectedGroupId?.let(onMove) },
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun GroupDialogActions(
    confirmText: String,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberMapleHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding)) {
        GlassDialogButton(
            onClick = {
                haptics.click()
                onConfirm()
            },
            enabled = confirmEnabled,
            role = GlassDialogButtonRole.Primary,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = confirmText,
                style = MiuixTheme.textStyles.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GlassDialogButton(
            onClick = {
                haptics.click()
                onDismiss()
            },
            role = GlassDialogButtonRole.Normal,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.action_cancel),
                style = MiuixTheme.textStyles.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
