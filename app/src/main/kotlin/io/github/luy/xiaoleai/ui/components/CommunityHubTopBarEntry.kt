package io.github.luy.xiaoleai.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.ui.components.maple.MapleMotion
import io.github.luy.xiaoleai.ui.components.maple.rememberHapticClick
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 对话、作品、成长、设备管理四页右上角常驻的社区仓库入口。 */
@Composable
internal fun CommunityHubTopBarEntry(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val click = rememberHapticClick(onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = MapleMotion.press(),
        label = "community_hub_press",
    )
    val rotation by animateFloatAsState(
        targetValue = if (pressed) -6f else 0f,
        animationSpec = MapleMotion.release(),
        label = "community_hub_rotation",
    )
    Box(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .size(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = rotation
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = click,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MapleIcons.GridView,
            contentDescription = stringResource(R.string.community_center_entry),
            modifier = Modifier.size(26.dp),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}
