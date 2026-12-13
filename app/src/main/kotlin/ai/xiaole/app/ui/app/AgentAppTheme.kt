package ai.xiaole.app.ui.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.onSizeChanged
import ai.xiaole.app.data.model.AppearanceAccentColor
import ai.xiaole.app.data.model.AppearancePaletteStyle
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceThemeFamily
import ai.xiaole.app.data.model.AppearanceThemeMode
import ai.xiaole.app.data.model.AppearanceDensity
import ai.xiaole.app.ui.components.DemandSceneBackdrop
import ai.xiaole.app.ui.components.TopLayerHost
import ai.xiaole.app.ui.design.DynamicToastHost
import ai.xiaole.app.ui.design.LumenDesignProvider
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.design.LumenColors
import ai.xiaole.app.ui.design.readableContent
import ai.xiaole.app.ui.design.readableAccent
import ai.xiaole.app.ui.components.TopLayerState
import ai.xiaole.app.ui.components.captureGlassBackdrop
import ai.xiaole.app.ui.components.rememberGlassBackdrop
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.platformDynamicColors
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.MiuixPopupHost
import java.util.Calendar

@Composable
fun AgentAppTheme(
    appearance: AppearanceSettings,
    provideGlassHost: Boolean = false,
    onResolvedDarkModeChange: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (appearance.themeMode) {
        AppearanceThemeMode.SYSTEM -> systemDark
        AppearanceThemeMode.LIGHT -> false
        AppearanceThemeMode.DARK -> true
    }
    val colorSchemeMode = when {
        !appearance.monetEnabled && appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.Light
        !appearance.monetEnabled && appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.Dark
        !appearance.monetEnabled -> ColorSchemeMode.System
        appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.MonetLight
        appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.MonetDark
        else -> ColorSchemeMode.MonetSystem
    }
    val systemSeedColor = if (
        appearance.monetEnabled &&
        appearance.accentColor == AppearanceAccentColor.SYSTEM &&
        appearance.paletteStyle != AppearancePaletteStyle.TONAL_SPOT
    ) {
        platformDynamicColors(isDark).primary
    } else {
        null
    }
    val keyColor = when {
        !appearance.monetEnabled -> null
        appearance.accentColor == AppearanceAccentColor.SYSTEM -> systemSeedColor
        else -> appearance.accentColor.seedColor()
    }
    val controller = remember(appearance, colorSchemeMode, keyColor, isDark) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            colorSpec = ThemeColorSpec.Spec2025,
            paletteStyle = appearance.paletteStyle.toMiuixPaletteStyle(),
            isDark = isDark,
        )
    }

    LaunchedEffect(isDark) { onResolvedDarkModeChange(isDark) }

    MiuixTheme(controller = controller) {
        val baseColors = MiuixTheme.colorScheme
        val pureBlack = appearance.monetEnabled && appearance.pureBlackEnabled && isDark
        // Appearance preferences resolve once; Lumen and legacy controls share the resulting roles.
        val nightHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val tokens = remember(appearance.themeFamily, appearance.nightComfort, isDark, nightHour) {
            Ui2Tokens.of(
                family = when (appearance.themeFamily) {
                    AppearanceThemeFamily.WARM -> Ui2ThemeFamily.WARM
                    AppearanceThemeFamily.PROFESSIONAL -> Ui2ThemeFamily.PROFESSIONAL
                },
                isDark = isDark,
                nightComfort = resolveNightComfortActive(appearance.nightComfort, isDark, nightHour),
            )
        }
        val themedColors = remember(baseColors, pureBlack, isDark, tokens, appearance.monetEnabled) {
            when {
                pureBlack -> baseColors.withUi2Roles(
                    background = Color.Black,
                    surface = Color.Black,
                    containerSurface = Color(0xFF121218),
                    primary = Color(0xFF8C7BFF),
                    onPrimary = Color(0xFF0B0B12),
                    content = Color(0xFFF4F4FA),
                    secondaryContent = Color(0xFFB8B8C7),
                    error = Color(0xFFFF6468),
                    onError = Color(0xFF220006),
                    outline = Color(0xFFF4F4FA).copy(alpha = 0.18f),
                )
                appearance.monetEnabled && isDark -> baseColors.withUi2Roles(
                    background = Color(0xFF06111F),
                    surface = Color(0xFF081A2D),
                    containerSurface = Color(0xFF0D2740),
                    primary = Color(0xFF52D6FF),
                    onPrimary = Color(0xFF00131D),
                    content = Color(0xFFEAF7FF),
                    secondaryContent = Color(0xFFB7D5E6),
                    error = Color(0xFFFF7B82),
                    onError = Color(0xFF2A0004),
                    outline = Color(0xFFEAF7FF).copy(alpha = 0.18f),
                )
                appearance.monetEnabled -> baseColors
                else -> baseColors.withUi2Roles(
                    background = tokens.bgPage,
                    surface = tokens.surface1,
                    primary = tokens.primaryFill,
                    onPrimary = tokens.onPrimary,
                    content = tokens.textPrimary,
                    secondaryContent = tokens.textSecondary,
                    error = tokens.danger,
                    onError = tokens.onPrimary,
                    outline = tokens.borderSubtle,
                )
            }.withReadableDisabledActions()
        }

        val lumenColors = remember(themedColors, isDark) {
            val base = LumenColors.of(isDark)
            val surfaces = listOf(themedColors.background, themedColors.surfaceContainer, themedColors.surfaceContainerHighest)
                .flatMap { listOf(it, base.fill1.compositeOver(it), base.fill2.compositeOver(it)) }
            base.copy(
                canvas = themedColors.background,
                surfaceSolid = themedColors.surfaceContainer,
                surfaceRaised = themedColors.surfaceContainerHighest,
                label1 = themedColors.onSurface,
                label2 = readableContent(themedColors.onSurfaceVariantSummary, surfaces),
                label3 = readableContent(base.label3, surfaces),
            )
        }
        val unifiedTokens = remember(tokens, lumenColors, themedColors) {
            tokens.copy(
                bgPage = lumenColors.canvas,
                surface1 = lumenColors.surfaceSolid,
                primaryFill = themedColors.primary,
                primaryContent = lumenColors.readableAccent(themedColors.primary),
                onPrimary = themedColors.onPrimary,
                textPrimary = lumenColors.label1,
                textSecondary = lumenColors.label2,
                success = lumenColors.statusContent.done,
                warning = lumenColors.statusContent.waiting,
                danger = lumenColors.statusContent.error,
                info = lumenColors.statusContent.info,
            )
        }
        MiuixTheme(colors = themedColors, textStyles = rememberLumenMiuixTextStyles()) {
            CompositionLocalProvider(
                LocalContentColor provides themedColors.onBackground,
                LocalAppearanceSettings provides appearance,
                LocalUi2Density provides appearance.density,
                LocalUi2ColorTokens provides unifiedTokens,
            ) {
              LumenDesignProvider(isDark = isDark, appearance = appearance, colors = lumenColors, accent = themedColors.primary) {
                if (provideGlassHost) {
                    val surfaceColor = themedColors.surface
                    val delegateBackdrop = rememberGlassBackdrop(surfaceColor)
                    val sceneBackdrop = remember(delegateBackdrop, surfaceColor) {
                        delegateBackdrop?.let { DemandSceneBackdrop(it, fallbackColor = surfaceColor) }
                    }
                    val topLayer = remember { TopLayerState() }
                    var hasActiveMiuixPopup by remember { mutableStateOf(false) }
                    var hasActiveTopLayerOverlay by remember { mutableStateOf(false) }
                    val hasActiveOverlay = hasActiveMiuixPopup || hasActiveTopLayerOverlay
                    val captureActive = hasActiveOverlay || sceneBackdrop?.isActive == true
                    if (sceneBackdrop != null) {
                        SideEffect {
                            sceneBackdrop.setDelegateAttached(captureActive)
                        }
                        LaunchedEffect(sceneBackdrop.isActive, hasActiveOverlay) {
                            if (!sceneBackdrop.isActive || hasActiveOverlay) return@LaunchedEffect
                            while (sceneBackdrop.isActive && !hasActiveOverlay) {
                                delay(250L)
                                sceneBackdrop.refreshIdleState()
                            }
                        }
                    }
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets(0),
                        popupHost = {
                            Box(
                                modifier = Modifier.onSizeChanged { size ->
                                    hasActiveMiuixPopup = size.width > 0 && size.height > 0
                                },
                            ) {
                                MiuixPopupHost()
                            }
                        },
                    ) {
                        CompositionLocalProvider(
                            LocalGlassSceneBackdrop provides sceneBackdrop,
                            LocalTopLayer provides topLayer,
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .captureGlassBackdrop(
                                            if (captureActive) delegateBackdrop else null,
                                        ),
                                ) {
                                    content()
                                }
                                TopLayerHost(
                                    state = topLayer,
                                    onActiveOverlayChanged = { hasActiveTopLayerOverlay = it },
                                )
                                DynamicToastHost()
                            }
                        }
                    }
                } else {
                    content()
                }
              }
            }
        }
    }
}

@Composable
private fun rememberLumenMiuixTextStyles(): TextStyles = remember {
    lumenMiuixTextStyles()
}

internal fun lumenMiuixTextStyles(): TextStyles =
    TextStyles(
        LumenType.Body1,
        LumenType.Body1,
        LumenType.Body1,
        LumenType.Footnote,
        LumenType.Callout.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
        LumenType.Subhead,
        LumenType.Footnote,
        LumenType.Body1,
        LumenType.Subhead,
        LumenType.Footnote,
        LumenType.LargeTitle,
        LumenType.Title1,
        LumenType.Title2,
        LumenType.Callout,
    )

private fun Colors.withReadableDisabledActions(): Colors {
    val surfaces = listOf(background, surface, surfaceContainer, surfaceContainerHighest)
    val fill = primary.copy(alpha = 0.12f)
    val muted = readableContent(onSurface.copy(alpha = 0.52f),
        surfaces + surfaces.map { fill.compositeOver(it) }, 4.8f)
    return copy(
        disabledPrimary = fill, disabledOnPrimary = muted,
        disabledPrimaryButton = fill, disabledOnPrimaryButton = muted,
        disabledSecondary = fill, disabledOnSecondary = muted,
        disabledSecondaryVariant = fill, disabledOnSecondaryVariant = muted,
        disabledOnSurface = muted,
    )
}

private fun Colors.withUi2Roles(
    background: Color,
    surface: Color,
    containerSurface: Color = surface,
    primary: Color,
    onPrimary: Color,
    content: Color,
    secondaryContent: Color,
    error: Color,
    onError: Color,
    outline: Color,
): Colors = copy(
    primary = primary,
    onPrimary = onPrimary,
    primaryVariant = primary,
    onPrimaryVariant = onPrimary,
    primaryContainer = primary.copy(alpha = 0.14f),
    onPrimaryContainer = content,
    secondary = primary,
    onSecondary = onPrimary,
    secondaryVariant = primary,
    onSecondaryVariant = onPrimary,
    secondaryContainer = primary.copy(alpha = 0.14f),
    onSecondaryContainer = content,
    secondaryContainerVariant = primary.copy(alpha = 0.10f),
    tertiaryContainer = primary.copy(alpha = 0.14f),
    onTertiaryContainer = content,
    tertiaryContainerVariant = primary.copy(alpha = 0.10f),
    error = error,
    onError = onError,
    errorContainer = error.copy(alpha = 0.14f),
    onErrorContainer = content,
    disabledPrimarySlider = primary.copy(alpha = 0.38f),
    background = background,
    onBackground = content,
    onBackgroundVariant = secondaryContent,
    surface = surface,
    onSurface = content,
    surfaceVariant = containerSurface,
    onSurfaceSecondary = secondaryContent,
    onSurfaceVariantSummary = secondaryContent,
    onSurfaceVariantActions = primary,
    surfaceContainer = containerSurface,
    onSurfaceContainer = content,
    onSurfaceContainerVariant = secondaryContent,
    surfaceContainerHigh = containerSurface,
    onSurfaceContainerHigh = content,
    surfaceContainerHighest = containerSurface,
    onSurfaceContainerHighest = content,
    outline = outline,
    dividerLine = outline,
    windowDimming = Color.Black.copy(alpha = 0.52f),
    sliderKeyPoint = primary,
    sliderKeyPointForeground = onPrimary,
    sliderBackground = outline,
)

private fun AppearancePaletteStyle.toMiuixPaletteStyle(): ThemePaletteStyle = when (this) {
    AppearancePaletteStyle.TONAL_SPOT -> ThemePaletteStyle.TonalSpot
    AppearancePaletteStyle.NEUTRAL -> ThemePaletteStyle.Neutral
    AppearancePaletteStyle.VIBRANT -> ThemePaletteStyle.Vibrant
    AppearancePaletteStyle.EXPRESSIVE -> ThemePaletteStyle.Expressive
    AppearancePaletteStyle.RAINBOW -> ThemePaletteStyle.Rainbow
    AppearancePaletteStyle.FRUIT_SALAD -> ThemePaletteStyle.FruitSalad
    AppearancePaletteStyle.MONOCHROME -> ThemePaletteStyle.Monochrome
    AppearancePaletteStyle.FIDELITY -> ThemePaletteStyle.Fidelity
    AppearancePaletteStyle.CONTENT -> ThemePaletteStyle.Content
    AppearancePaletteStyle.CMF -> ThemePaletteStyle.Cmf
}

private fun AppearanceAccentColor.seedColor(): Color = when (this) {
    AppearanceAccentColor.SYSTEM, AppearanceAccentColor.BLUE -> Color(0xFF4285F4)
    AppearanceAccentColor.PURPLE -> Color(0xFF7C4DFF)
    AppearanceAccentColor.PINK -> Color(0xFFE91E63)
    AppearanceAccentColor.RED -> Color(0xFFEA4335)
    AppearanceAccentColor.ORANGE -> Color(0xFFFF5722)
    AppearanceAccentColor.YELLOW -> Color(0xFFFBBC04)
    AppearanceAccentColor.GREEN -> Color(0xFF34A853)
    AppearanceAccentColor.TEAL -> Color(0xFF00BCD4)
}
