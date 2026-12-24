package io.github.luy.xiaoleai.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.repository.AgentIdentityRepository
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MaplePrimaryButton
import io.github.luy.xiaoleai.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 小乐的自我认识：用户可查看和纠正，保存后随非角色对话的系统上下文发送。 */
@Composable
internal fun IdentityScreen(onBack: () -> Unit) {
    val savedIdentity by AgentIdentityRepository.state.collectAsStateWithLifecycle()
    var draft by remember(savedIdentity) { mutableStateOf(savedIdentity) }
    val context = LocalContext.current

    ScaffoldPage(
        title = stringResource(R.string.maple_identity_title),
        onBack = onBack,
    ) {
        item(key = "identity_intro") {
            Text(
                text = stringResource(R.string.maple_identity_placeholder),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(
                    horizontal = MapleDimens.PageHorizontal,
                    vertical = MapleDimens.PageTopSpacing,
                ),
            )
        }
        item(key = "identity_editor") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MapleDimens.PageHorizontal),
                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Lazy 列表条目高度无上限；给编辑区一个上限，内部滚动的测量约束才有界。
                        .heightIn(min = 240.dp, max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(MapleDimens.CardContentPadding),
                ) {
                    BasicTextField(
                        state = rememberDraftTextFieldState(draft) { draft = it.take(AgentIdentityRepository.MAX_CHARS) },
                        textStyle = MiuixTheme.textStyles.body2.copy(
                            lineHeight = 22.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item(key = "identity_save") {
            MaplePrimaryButton(
                text = stringResource(R.string.maple_identity_save),
                onClick = {
                    AgentIdentityRepository.update(draft)
                    Toast.makeText(context, R.string.maple_identity_saved, Toast.LENGTH_SHORT).show()
                },
                enabled = draft.trim() != savedIdentity,
                modifier = Modifier.padding(
                    horizontal = MapleDimens.PageHorizontal,
                    vertical = MapleDimens.PageTopSpacing,
                ),
            )
        }
    }
}
