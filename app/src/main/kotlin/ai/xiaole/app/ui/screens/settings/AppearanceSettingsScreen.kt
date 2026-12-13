package ai.xiaole.app.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.data.model.AppearanceAccentColor
import ai.xiaole.app.data.model.AppearanceDensity
import ai.xiaole.app.data.model.AppearanceMotionLevel
import ai.xiaole.app.data.model.AppearanceNightComfort
import ai.xiaole.app.data.model.AppearancePaletteStyle
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceThemeFamily
import ai.xiaole.app.data.model.AppearanceThemeMode
import ai.xiaole.app.data.repository.AppearanceSettingsRepository
import ai.xiaole.app.ui.app.LocalAppearanceSettings
import ai.xiaole.app.ui.app.LocalUi2Density
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.design.LumenLegacySection
import ai.xiaole.app.ui.design.LumenSectionLabel
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun AppearanceSettingsScreen(onBack: () -> Unit) {
    val appearance = LocalAppearanceSettings.current
    val coroutineScope = rememberCoroutineScope()

    fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        coroutineScope.launch {
            AppearanceSettingsRepository.update(transform)
        }
    }

    val themeModes = AppearanceThemeMode.entries
    val themeModeLabels = listOf(
        stringResource(R.string.appearance_theme_system),
        stringResource(R.string.appearance_theme_light),
        stringResource(R.string.appearance_theme_dark),
    )
    val themeFamilies = AppearanceThemeFamily.entries
    val themeFamilyLabels = listOf(
        stringResource(R.string.appearance_theme_family_warm),
        stringResource(R.string.appearance_theme_family_professional),
    )
    val nightComfortModes = AppearanceNightComfort.entries
    val nightComfortLabels = listOf(
        stringResource(R.string.appearance_night_comfort_off),
        stringResource(R.string.appearance_night_comfort_on),
        stringResource(R.string.appearance_night_comfort_auto),
    )
    val paletteStyles = AppearancePaletteStyle.entries
    val paletteLabels = listOf(
        stringResource(R.string.appearance_palette_tonal_spot),
        stringResource(R.string.appearance_palette_neutral),
        stringResource(R.string.appearance_palette_vibrant),
        stringResource(R.string.appearance_palette_expressive),
        stringResource(R.string.appearance_palette_rainbow),
        stringResource(R.string.appearance_palette_fruit_salad),
        stringResource(R.string.appearance_palette_monochrome),
        stringResource(R.string.appearance_palette_fidelity),
        stringResource(R.string.appearance_palette_content),
        stringResource(R.string.appearance_palette_cmf),
    )
    val accentColors = AppearanceAccentColor.entries
    val accentLabels = listOf(
        stringResource(R.string.appearance_accent_system),
        stringResource(R.string.appearance_accent_blue),
        stringResource(R.string.appearance_accent_purple),
        stringResource(R.string.appearance_accent_pink),
        stringResource(R.string.appearance_accent_red),
        stringResource(R.string.appearance_accent_orange),
        stringResource(R.string.appearance_accent_yellow),
        stringResource(R.string.appearance_accent_green),
        stringResource(R.string.appearance_accent_teal),
    )
    val densityOptions = AppearanceDensity.entries
    val densityLabels = listOf(
        stringResource(R.string.appearance_density_compact),
        stringResource(R.string.appearance_density_comfortable),
    )

    ScaffoldPage(
        title = stringResource(R.string.appearance_title),
        onBack = onBack,
    ) {
        item(key = "appearance_color") {
            val backdrop = currentGlassOverlayBackdrop()
            LumenSectionLabel(text = stringResource(R.string.appearance_group_color))
            LumenLegacySection(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                GlassDropdownPreference(
                    title = stringResource(R.string.appearance_theme_family),
                    items = themeFamilyLabels,
                    selectedIndex = appearance.themeFamily.ordinal,
                    backdrop = backdrop,
                    onSelectedIndexChange = { index ->
                        themeFamilies.getOrNull(index)?.let { family ->
                            update { current -> current.copy(themeFamily = family) }
                        }
                    },
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.appearance_theme_mode),
                    items = themeModeLabels,
                    selectedIndex = appearance.themeMode.ordinal,
                    backdrop = backdrop,
                    onSelectedIndexChange = { index ->
                        themeModes.getOrNull(index)?.let { mode ->
                            update { current -> current.copy(themeMode = mode) }
                        }
                    },
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.appearance_night_comfort),
                    items = nightComfortLabels,
                    selectedIndex = appearance.nightComfort.ordinal,
                    backdrop = backdrop,
                    onSelectedIndexChange = { index ->
                        nightComfortModes.getOrNull(index)?.let { mode ->
                            update { current -> current.copy(nightComfort = mode) }
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.appearance_monet),
                    checked = appearance.monetEnabled,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(monetEnabled = enabled) }
                    },
                )
                AnimatedVisibility(
                    visible = appearance.monetEnabled,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                ) {
                    Column {
                        GlassDropdownPreference(
                            title = stringResource(R.string.appearance_palette_style),
                            items = paletteLabels,
                            selectedIndex = appearance.paletteStyle.ordinal,
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                paletteStyles.getOrNull(index)?.let { style ->
                                    update { current -> current.copy(paletteStyle = style) }
                                }
                            },
                        )
                        GlassDropdownPreference(
                            title = stringResource(R.string.appearance_accent_color),
                            items = accentLabels,
                            selectedIndex = appearance.accentColor.ordinal,
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                accentColors.getOrNull(index)?.let { accent ->
                                    update { current -> current.copy(accentColor = accent) }
                                }
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.appearance_pure_black),
                            checked = appearance.pureBlackEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(pureBlackEnabled = enabled) }
                            },
                        )
                    }
                }
            }
        }

        item(key = "appearance_interface") {
            val density = LocalUi2Density.current
            LumenSectionLabel(text = stringResource(R.string.appearance_group_interface))
            LumenLegacySection(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                GlassDropdownPreference(
                    title = stringResource(R.string.appearance_density),
                    summary = stringResource(
                        if (density == AppearanceDensity.COMPACT) R.string.appearance_density_compact_summary
                        else R.string.appearance_density_comfortable_summary,
                    ),
                    items = densityLabels,
                    selectedIndex = densityOptions.indexOf(appearance.density).coerceAtLeast(0),
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = { index ->
                        densityOptions.getOrNull(index)?.let { density ->
                            update { current -> current.copy(density = density) }
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.appearance_swipe_dismiss),
                    checked = appearance.swipeDismissEnabled,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(swipeDismissEnabled = enabled) }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.appearance_predictive_back),
                    checked = appearance.predictiveBackEnabled,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(predictiveBackEnabled = enabled) }
                    },
                )
                val motionLevels = AppearanceMotionLevel.entries
                GlassDropdownPreference(
                    title = stringResource(R.string.appearance_motion_level),
                    summary = stringResource(R.string.appearance_motion_level_summary),
                    items = listOf(
                        stringResource(R.string.appearance_motion_full),
                        stringResource(R.string.appearance_motion_reduced),
                        stringResource(R.string.appearance_motion_off),
                    ),
                    selectedIndex = motionLevels.indexOf(appearance.motionLevel).coerceAtLeast(0),
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = { index ->
                        motionLevels.getOrNull(index)?.let { level ->
                            update { current -> current.copy(motionLevel = level) }
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.appearance_reduce_transparency),
                    summary = stringResource(R.string.appearance_reduce_transparency_summary),
                    checked = appearance.reduceTransparency,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(reduceTransparency = enabled) }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.appearance_tilt_light),
                    summary = stringResource(R.string.appearance_tilt_light_summary),
                    checked = appearance.tiltLightEnabled,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(tiltLightEnabled = enabled) }
                    },
                )
                if (isRuntimeShaderSupported()) {
                    SwitchPreference(
                        title = stringResource(R.string.appearance_progressive_blur),
                        summary = stringResource(R.string.appearance_progressive_blur_summary),
                        checked = appearance.progressiveBlurEnabled,
                        onCheckedChange = { enabled ->
                            update { current -> current.copy(progressiveBlurEnabled = enabled) }
                        },
                    )
                }
            }
        }
    }
}
