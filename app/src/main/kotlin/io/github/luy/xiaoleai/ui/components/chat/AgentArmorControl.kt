package io.github.luy.xiaoleai.ui.components.chat

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.ui.components.TopLayer
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.LocalMapleDarkTheme
import io.github.luy.xiaoleai.ui.components.maple.MapleCrossfade
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleMotion
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.color
import io.github.luy.xiaoleai.ui.components.maple.maplePressScale
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import java.io.Serializable
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CheckboxDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SwitchDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class ArmorProfile(@StringRes val title: Int, val tone: MapleTone, val versions: List<Int>) {
    GPT(R.string.maple_chat_armor_gpt, MapleTone.ArmorIndigo, listOf(1, 2)),
    BIG_FISH(R.string.maple_chat_armor_fish, MapleTone.ArmorBlue, listOf(1, 2)),
}

@Immutable
internal data class ArmorPreview(
    val enabled: Boolean = false,
    val selected: ArmorProfile = ArmorProfile.GPT,
    private val gptVersion: Int = ArmorProfile.GPT.versions.first(),
    private val fishVersion: Int = ArmorProfile.BIG_FISH.versions.first(),
) : Serializable {
    val active: ArmorProfile? get() = selected.takeIf { enabled }

    fun version(profile: ArmorProfile): Int = when (profile) {
        ArmorProfile.GPT -> gptVersion
        ArmorProfile.BIG_FISH -> fishVersion
    }

    fun select(profile: ArmorProfile, version: Int = version(profile)): ArmorPreview = when (profile) {
        ArmorProfile.GPT -> copy(selected = profile, gptVersion = version)
        ArmorProfile.BIG_FISH -> copy(selected = profile, fishVersion = version)
    }
}

@Composable
internal fun AgentArmorControl(
    selection: MutableState<ArmorPreview>,
    popup: MutableState<Boolean>,
    effects: ComposerEffects,
    inputContainerTopPx: Float,
    glassBackdrop: Backdrop?,
) {
    val anchor = rememberGlassPopupAnchor()
    var preview by selection
    var show by popup
    var top by remember { mutableFloatStateOf(0f) }
    var bottom by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableFloatStateOf(0f) }
    val backdrop = currentGlassOverlayBackdrop() ?: glassBackdrop
    val haptics = rememberMapleHaptics()
    val interaction = remember { MutableInteractionSource() }
    val dark = LocalMapleDarkTheme.current
    val accent = preview.selected.tone.color()
    val ink = MiuixTheme.colorScheme.onSurface
    val tint by animateColorAsState(
        if (preview.enabled) accent else ink.copy(alpha = if (dark) 0.58f else 0.54f),
        MapleMotion.fast(), label = "armor_icon",
    )
    val fill by animateColorAsState(
        if (preview.enabled) accent.copy(alpha = if (dark) 0.18f else 0.1f)
        else ink.copy(alpha = if (dark) 0.06f else 0.038f),
        MapleMotion.fast(), label = "armor_fill",
    )
    val title = stringResource(R.string.maple_chat_armor)
    val status = preview.active?.let { profile ->
        stringResource(
            R.string.maple_chat_armor_selection,
            stringResource(profile.title),
            stringResource(R.string.maple_chat_armor_version, preview.version(profile)),
        )
    } ?: stringResource(R.string.maple_chat_effort_name_off)
    val icon: @Composable () -> Unit = {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_armor_devil),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(MapleDimens.Composer.ControlIcon),
        )
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(MapleDimens.Composer.ControlSize)
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInWindow()
                top = bounds.top
                bottom = bounds.bottom
            }
            .clip(CircleShape)
            .background(fill)
            .border(MapleDimens.Composer.ControlBorder, fill.copy(alpha = fill.alpha * 2), CircleShape)
            .maplePressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                haptics.click()
                show = !show
            }
            .semantics {
                contentDescription = title
                stateDescription = status
            },
    ) {
        Box(Modifier.matchParentSize().glassPopupAnchor(anchor, cornerRadius = MapleDimens.Composer.ControlSize / 2))
        icon()
    }
    TopLayer {
        val layout = rememberInputBarPopupLayout(inputContainerTopPx, top, bottom, height)
        GlassTransformPopup(
            show = show,
            onDismissRequest = { show = false },
            anchor = anchor,
            backdrop = backdrop,
            gap = layout.gap,
            sizing = GlassPopupSizing(
                minWidth = MapleDimens.Composer.ArmorPopupWidth,
                maxWidth = MapleDimens.Composer.ArmorPopupWidth,
                maxHeight = layout.maxHeight,
            ),
            contentPadding = PaddingValues(0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            onMeasured = { height = it.height },
            anchorContent = icon,
        ) {
            ArmorPopupContent(preview, { preview = it }, effects)
        }
    }
}

@Composable
private fun ArmorPopupContent(preview: ArmorPreview, onChange: (ArmorPreview) -> Unit, effects: ComposerEffects) {
    val accent by animateColorAsState(preview.selected.tone.color(), MapleMotion.fast(), label = "armor_switch")
    Box(Modifier.fillMaxWidth()) {
        MapleCrossfade(state = preview.active, modifier = Modifier.matchParentSize()) { profile ->
            val palette = effects.palette
            val color = profile?.tone?.color()
            val field = rememberUltraAmbientField(remember(palette, color) {
                if (color == null) palette else palette.copy(cells = palette.cells.map { lerp(it, color, 0.85f) })
            })
            Box(Modifier.fillMaxSize().drawBehind {
                val strength = if (profile == null) effects.ultra.value else 1f
                if (strength > 0.01f) field.draw(this, effects.clock.floatValue, strength * 0.23f)
            })
        }
        Column(Modifier.fillMaxWidth().padding(bottom = MapleDimens.GroupSpacing)) {
            SwitchPreference(
                title = stringResource(R.string.maple_chat_armor),
                summary = stringResource(R.string.maple_chat_armor_preview),
                checked = preview.enabled,
                onCheckedChange = { onChange(preview.copy(enabled = it)) },
                switchColors = SwitchDefaults.switchColors(checkedTrackColor = accent),
                insideMargin = PaddingValues(horizontal = MapleDimens.CardContentPadding, vertical = MapleDimens.GroupSpacing),
            )
            Column(
                Modifier.padding(horizontal = MapleDimens.PageHorizontal).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(MapleDimens.PageTopSpacing),
            ) {
                ArmorProfile.entries.forEach { profile -> ArmorOption(profile, preview, onChange, effects) }
            }
        }
    }
}

@Composable
private fun ArmorOption(
    profile: ArmorProfile,
    preview: ArmorPreview,
    onChange: (ArmorPreview) -> Unit,
    effects: ComposerEffects,
) {
    val title = stringResource(profile.title)
    val accent = profile.tone.color()
    val selected = preview.active == profile
    val surface by animateColorAsState(
        if (selected) accent.copy(alpha = 0.11f) else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.04f),
        MapleMotion.fast(), label = "armor_option",
    )
    val haptics = rememberMapleHaptics()
    Column(
        Modifier.fillMaxWidth()
            .background(surface, RoundedCornerShape(MapleDimens.ButtonCorner))
            .armorDevilBackdrop(profile, effects)
            .padding(horizontal = MapleDimens.GroupSpacing, vertical = MapleDimens.Composer.ControlGap),
    ) {
        ArmorChoice(
            label = title,
            selected = selected,
            enabled = preview.enabled,
            accent = accent,
            modifier = Modifier.fillMaxWidth(),
        ) {
            haptics.step()
            onChange(preview.select(profile))
        }
        val labels = profile.versions.map { stringResource(R.string.maple_chat_armor_version, it) }
        val index = profile.versions.indexOf(preview.version(profile)).coerceAtLeast(0)
        val description = stringResource(R.string.maple_chat_armor_selection, title, labels[index])
        GlassDropdownPreference(
            title = stringResource(R.string.maple_chat_armor_version_title),
            items = labels,
            selectedIndex = index,
            onSelectedIndexChange = { onChange(preview.select(profile, profile.versions[it])) },
            enabled = preview.enabled,
            backdrop = currentGlassOverlayBackdrop(),
            renderInRootScaffold = true,
            insideMargin = PaddingValues(0.dp),
            modifier = Modifier
                .padding(end = MapleDimens.Composer.ArmorMascot + MapleDimens.Composer.ControlGap)
                .heightIn(max = MapleDimens.CommandRowHeight)
                .semantics { contentDescription = description },
        )
    }
}

@Composable
private fun ArmorChoice(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    accent: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val color by animateColorAsState(
        when {
            !enabled -> MiuixTheme.colorScheme.disabledOnSurface
            selected -> accent
            else -> MiuixTheme.colorScheme.onSurface
        }, MapleMotion.fast(), label = "armor_label",
    )
    Row(
        modifier = modifier.heightIn(min = MapleDimens.InlineButtonHeight)
            .maplePressScale(interaction)
            .selectable(selected, interaction, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(end = MapleDimens.Composer.ArmorMascot)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding),
    ) {
        Checkbox(
            state = ToggleableState(selected),
            onClick = null,
            enabled = enabled,
            colors = CheckboxDefaults.checkboxColors(
                checkedBackgroundColor = accent,
                disabledCheckedBackgroundColor = MiuixTheme.colorScheme.disabledOnSurface,
            ),
            modifier = Modifier.size(MapleDimens.IconSize)
                .scale(0.85f)
                .clearAndSetSemantics {},
        )
        Text(
            text = label,
            color = color,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}
