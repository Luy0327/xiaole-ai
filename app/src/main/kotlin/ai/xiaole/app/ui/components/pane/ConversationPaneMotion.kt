package ai.xiaole.app.ui.components.pane

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn

internal data class ConversationPaneMotion(
    val progress: Float,
    val foregroundOffset: Float,
    val panelOffset: Float,
)

internal fun conversationPaneMotion(offset: Float, paneWidth: Float): ConversationPaneMotion {
    val width = paneWidth.takeIf { it.isFinite() && it > 0f } ?: 0f
    val displacement = if (offset.isFinite()) offset.fastCoerceIn(0f, width) else 0f
    return ConversationPaneMotion(
        progress = if (width > 0f) displacement / width else 0f,
        foregroundOffset = displacement,
        panelOffset = displacement - width,
    )
}

internal fun conversationPaneWidth(
    viewportWidth: Dp,
    targetFraction: Float = 0.9f,
    maxWidth: Dp = 400.dp,
    minimumChatPeek: Dp = 40.dp,
): Dp {
    val viewport = viewportWidth.coerceAtLeast(0.dp)
    val peek = minimumChatPeek.coerceAtLeast(0.dp).coerceAtMost(viewport)
    return minOf(
        viewport * targetFraction.coerceIn(0f, 1f),
        maxWidth.coerceAtLeast(0.dp),
        viewport - peek,
    )
}
