package io.github.luy.xiaoleai.ui.screens.share

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.share.ConversationShareCodec
import io.github.luy.xiaoleai.data.share.SharedChatDocument
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.components.rememberRetained
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.glass.GlassDialog

/** 会话分享：从分享文件导入会话。 */
@Composable
internal fun ConversationShareScreen(
    onBack: () -> Unit,
    onImport: (SharedChatDocument) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val haptics = rememberMapleHaptics()
    var importError by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<SharedChatDocument?>(null) }
    var retainedImport by remember { mutableStateOf<SharedChatDocument?>(null) }
    if (pendingImport != null) retainedImport = pendingImport

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importError = null
            try {
                val text = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: error(resources.getString(R.string.data_transfer_open_failed))
                    stream.use { it.readBytes().toString(Charsets.UTF_8) }
                }
                withContext(Dispatchers.Default) { ConversationShareCodec.parse(text) }
                    .onSuccess { pendingImport = it }
                    .onFailure {
                        haptics.reject()
                        importError = resources.getString(R.string.data_share_import_invalid, it.message ?: it.javaClass.simpleName)
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                haptics.reject()
                importError = failure.message ?: failure.javaClass.simpleName
            }
        }
    }

    ScaffoldPage(title = stringResource(R.string.data_share_route_title), onBack = onBack) {
        settingsGroup(key = "share_import", titleRes = R.string.data_share_import_group) {
            MapleArrowPreference(
                title = stringResource(R.string.data_share_import),
                summary = stringResource(R.string.data_share_import_summary),
                icon = Icons.Rounded.FileOpen,
                onClick = { picker.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
            )
            MapleInlineError(message = importError)
        }
    }

    val importDoc = pendingImport ?: retainedImport
    GlassDialog(
        show = pendingImport != null,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.data_share_import_confirm_title),
        summary = importDoc?.let {
            stringResource(
                R.string.data_share_import_confirm_summary,
                it.title.ifBlank { stringResource(R.string.data_share_import_default_title) },
                it.messages.size,
            )
        },
        onDismissRequest = { pendingImport = null },
        onDismissFinished = { if (pendingImport == null) retainedImport = null },
    ) {
        DialogActions(
            confirmText = stringResource(R.string.data_share_import_confirm),
            onCancel = { pendingImport = null },
            onConfirm = {
                val document = pendingImport ?: return@DialogActions
                pendingImport = null
                haptics.confirm()
                onImport(document)
            },
        )
    }
}
