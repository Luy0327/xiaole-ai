package ai.xiaole.app.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** WCAG contrast after compositing a foreground onto its actual opaque surface. */
internal fun contentContrast(foreground: Color, background: Color): Float {
    val first = foreground.compositeOver(background).luminance()
    val second = background.luminance()
    return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
}

/** Preserve the hue where possible; filling a control and writing on it are different roles. */
internal fun readableContent(
    color: Color,
    backgrounds: List<Color>,
    minimumContrast: Float = 4.5f,
): Color {
    require(backgrounds.isNotEmpty())
    fun lowest(candidate: Color) = backgrounds.minOf { contentContrast(candidate, it) }
    if (lowest(color) >= minimumContrast) return color
    val opaque = color.compositeOver(backgrounds.first()).copy(alpha = 1f)
    val target = if (lowest(Color.Black) >= lowest(Color.White)) Color.Black else Color.White
    for (step in 1..255) {
        val candidate = lerp(opaque, target, step / 255f)
        if (lowest(candidate) >= minimumContrast) return candidate
    }
    return target
}

internal fun LumenColors.contentSurfaces(): List<Color> =
    listOf(canvas, surfaceSolid, surfaceRaised).flatMap { surface ->
        listOf(surface, fill1.compositeOver(surface), fill2.compositeOver(surface))
    }

internal fun LumenColors.readableAccent(accent: Color): Color {
    val surfaces = contentSurfaces()
    return readableContent(accent, surfaces + surfaces.map { accent.copy(alpha = 0.14f).compositeOver(it) })
}
