package ai.xiaole.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun LumenPageSection(
    modifier: Modifier = Modifier,
    contentPadding: Dp = LumenSpace.X16,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Lumen.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LumenRadius.M))
            .background(colors.surfaceSolid)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
internal fun LumenLegacySection(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    LumenPageSection(modifier = modifier, contentPadding = 0.dp, content = content)
}

@Composable

internal fun LumenSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text = text,
        modifier = modifier.padding(horizontal = LumenSpace.X4, vertical = LumenSpace.X8),
        style = LumenType.Footnote.copy(color = Lumen.colors.label2),
    )
}

@Composable
internal fun LumenSettingRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = Lumen.colors
    val rowModifier = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = LumenSpace.X56)
        .then(if (onClick != null) Modifier.semantics(mergeDescendants = true) {} else Modifier)
        .then(
            if (onClick != null) {
                Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            } else {
                Modifier
            },
        )
        .padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X8)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LumenSpace.X12),
    ) {
        if (leading != null) leading()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LumenSpace.X2)) {
            BasicText(
                text = title,
                style = LumenType.Body1.copy(color = if (enabled) colors.label1 else colors.disabledContent),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                BasicText(
                    text = summary,
                    style = LumenType.Footnote.copy(
                        color = if (enabled) colors.label2 else colors.disabledContent,
                    ),
                    maxLines = if (onClick == null) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
internal fun LumenActionRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    LumenSettingRow(
        title = title,
        modifier = modifier,
        summary = summary,
        enabled = enabled,
        onClick = onClick,
        trailing = trailing,
    )
}
