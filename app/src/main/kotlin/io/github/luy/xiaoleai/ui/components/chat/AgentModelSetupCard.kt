package io.github.luy.xiaoleai.ui.components.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MaplePrimaryButton
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.color
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页“还没有可用模型”的接入引导：只引导用户到模型服务商配置里添加服务商与 API 密钥。
 */
@Composable
internal fun AgentModelSetupCard(
    onOpenModelProviders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val service = stringResource(R.string.maple_brand_service_name)

    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(MapleDimens.CardContentPadding),
    ) {
        Text(
            text = stringResource(R.string.maple_chat_setup_title),
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SetupBody(stringResource(R.string.maple_chat_setup_configure_body, service))
            MaplePrimaryButton(
                text = stringResource(R.string.maple_chat_setup_configure),
                onClick = onOpenModelProviders,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SetupBody(
    text: String,
    tone: MapleTone = MapleTone.Neutral,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = if (tone == MapleTone.Neutral) {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        } else {
            tone.color()
        },
    )
}
