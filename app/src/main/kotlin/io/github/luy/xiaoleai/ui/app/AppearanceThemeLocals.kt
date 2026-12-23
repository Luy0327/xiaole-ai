package io.github.luy.xiaoleai.ui.app

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.luy.xiaoleai.data.model.AppearanceSettings
import io.github.luy.xiaoleai.ui.components.TopLayerState
import top.yukonga.miuix.kmp.blur.Backdrop

internal val LocalAppearanceSettings = staticCompositionLocalOf { AppearanceSettings() }
internal val LocalGlassSceneBackdrop = staticCompositionLocalOf<Backdrop?> { null }
internal val LocalGlassPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }
internal val LocalTopLayer = staticCompositionLocalOf<TopLayerState?> { null }
