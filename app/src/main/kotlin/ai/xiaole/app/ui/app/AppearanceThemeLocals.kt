package ai.xiaole.app.ui.app

import androidx.compose.runtime.staticCompositionLocalOf
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceDensity
import ai.xiaole.app.ui.components.TopLayerState
import top.yukonga.miuix.kmp.blur.Backdrop

internal val LocalAppearanceSettings = staticCompositionLocalOf { AppearanceSettings() }
internal val LocalUi2Density = staticCompositionLocalOf { AppearanceDensity.COMFORTABLE }
internal val LocalUi2ColorTokens = staticCompositionLocalOf { Ui2Tokens.WarmLight }
internal val LocalGlassSceneBackdrop = staticCompositionLocalOf<Backdrop?> { null }
internal val LocalGlassPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }
internal val LocalTopLayer = staticCompositionLocalOf<TopLayerState?> { null }
