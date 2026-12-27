package io.github.luy.xiaoleai.ui.screens.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PersistableBundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.device.DevicePairingCodec
import io.github.luy.xiaoleai.agent.device.DevicePairingLan
import io.github.luy.xiaoleai.agent.device.LocalNetworkPermission
import io.github.luy.xiaoleai.data.model.PairedDevice
import io.github.luy.xiaoleai.data.repository.DeviceRegistryRepository
import io.github.luy.xiaoleai.ui.app.rememberLocalNetworkPermissionRequest
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleCrossfade
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.qrCodeImage
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class DevicePairAction(@StringRes val title: Int) {
    INVITE(R.string.maple_device_pair_invite_button),
    SCAN(R.string.maple_device_pair_scan),
    OFFLINE(R.string.maple_device_pair_offline),
}

private enum class CodeKind(@StringRes val hint: Int) {
    LAN(R.string.maple_device_pair_invite_hint),
    OFFLINE(R.string.maple_device_pair_offline_hint),
    REPLY(R.string.maple_device_pair_reply_hint),
}

private sealed interface PairStage {
    data object Loading : PairStage
    data object Scan : PairStage
    class Code(val image: ImageBitmap, val text: String, val expiry: Long, val kind: CodeKind) : PairStage
    class Error(@StringRes val message: Int) : PairStage
}

@Composable
internal fun DevicePairingDialog(action: DevicePairAction?, onDismiss: () -> Unit, onPaired: (PairedDevice) -> Unit) {
    var attempt by remember(action) { mutableIntStateOf(0) }
    GlassDialog(
        show = action != null,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(action?.title ?: R.string.maple_device_pair_title),
        onDismissRequest = onDismiss,
    ) {
        if (action != null) key(action, attempt) {
            PairingContent(action, onDismiss, onPaired, onRetry = { attempt++ })
        }
    }
}

@Composable
private fun PairingContent(
    action: DevicePairAction,
    onDismiss: () -> Unit,
    onPaired: (PairedDevice) -> Unit,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    var stage by remember { mutableStateOf<PairStage>(PairStage.Loading) }
    var input by remember { mutableStateOf<String?>(null) }
    var networkReady by remember {
        mutableStateOf(LocalNetworkPermission.accessState(context) != LocalNetworkPermission.AccessState.DENIED)
    }
    val requestNetwork = rememberLocalNetworkPermissionRequest {
        networkReady = LocalNetworkPermission.accessState(context) != LocalNetworkPermission.AccessState.DENIED
        if (!networkReady) stage = PairStage.Error(R.string.permission_local_network_denied)
    }
    val requestCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        stage = if (granted) PairStage.Scan else PairStage.Error(R.string.maple_device_pair_camera_permission)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP, onEvent = onDismiss)

    LaunchedEffect(input, networkReady) {
        stage = PairStage.Loading
        val self = DeviceRegistryRepository.state.value ?: return@LaunchedEffect onDismiss()
        suspend fun showCode(invite: DevicePairingCodec.Invite, kind: CodeKind) {
            val text = if (kind == CodeKind.REPLY) DevicePairingLan.response(self, invite) else DevicePairingCodec.encodeInvite(invite)
            val image = withContext(Dispatchers.Default) { qrCodeImage(text) } ?: throw IllegalArgumentException()
            withContext(Dispatchers.Main.immediate) { stage = PairStage.Code(image, text, invite.expiresAtMs, kind) }
            if (kind != CodeKind.LAN) {
                delay(invite.expiresAtMs - System.currentTimeMillis())
                stage = PairStage.Error(R.string.maple_device_pair_expired)
            }
        }

        val raw = input
        try {
            if (action == DevicePairAction.SCAN && raw == null) {
                if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    stage = PairStage.Scan
                } else requestCamera.launch(Manifest.permission.CAMERA)
                return@LaunchedEffect
            }
            val payload = raw?.let { DevicePairingCodec.decode(it) }
            if (raw != null && (payload == null || payload.deviceId == self.selfId)) {
                stage = PairStage.Error(R.string.maple_device_pair_failed)
                return@LaunchedEffect
            }
            if (payload is DevicePairingCodec.Accept) {
                val device = withContext(Dispatchers.IO) { DeviceRegistryRepository.completePairing(payload) }
                if (device != null) onPaired(device) else stage = PairStage.Error(R.string.maple_device_pair_failed)
                return@LaunchedEffect
            }
            val invite = payload as? DevicePairingCodec.Invite
            if (invite != null && invite.expiresAtMs <= System.currentTimeMillis()) throw DevicePairingLan.Expired()
            if (invite != null && invite.endpoint == null) {
                showCode(invite, CodeKind.REPLY)
            } else if (invite == null && action == DevicePairAction.OFFLINE) {
                val offline = withContext(Dispatchers.IO) { DeviceRegistryRepository.createInvite() }
                if (offline == null) {
                    stage = PairStage.Error(R.string.maple_device_pair_invite_failed)
                    return@LaunchedEffect
                }
                showCode(offline, CodeKind.OFFLINE)
            } else {
                if (!networkReady) return@LaunchedEffect requestNetwork()
                val link = DevicePairingLan.localLink(context)
                if (link == null) {
                    stage = PairStage.Error(R.string.maple_device_pair_network)
                    return@LaunchedEffect
                }
                val lan = DevicePairingLan(self, link.address, link.prefixLength, DeviceRegistryRepository::addPairedDevice)
                val device = if (invite != null) lan.join(invite) else lan.host { invitation ->
                    showCode(invitation, CodeKind.LAN)
                }
                onPaired(device)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            stage = PairStage.Error(
                when (failure) {
                    is DevicePairingLan.Expired -> R.string.maple_device_pair_expired
                    is DevicePairingLan.SaveFailed -> R.string.maple_device_pair_save_failed
                    is DevicePairingLan.PeerNotConfirmed -> R.string.maple_device_pair_unconfirmed
                    is IllegalArgumentException -> R.string.maple_device_pair_failed
                    else -> R.string.maple_device_pair_connection_failed
                },
            )
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        MapleCrossfade(state = stage, contentAlignment = Alignment.Center) { current ->
            when (current) {
                PairStage.Loading -> MapleLoadingState(text = stringResource(R.string.maple_device_pair_wait))
                PairStage.Scan -> DeviceQrScanner(
                    modifier = Modifier.size(MapleDimens.QrCodeSize),
                    onCode = { if (stage == PairStage.Scan) input = it },
                    onError = { if (stage == PairStage.Scan) stage = PairStage.Error(R.string.maple_device_pair_camera_failed) },
                )
                is PairStage.Error -> MapleInlineError(message = stringResource(current.message))
                is PairStage.Code -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(current.kind.hint), style = MiuixTheme.textStyles.body1)
                    Image(
                        bitmap = current.image,
                        contentDescription = stringResource(R.string.maple_device_pair_qr_description),
                        modifier = Modifier.padding(vertical = MapleDimens.PageTopSpacing).size(MapleDimens.QrCodeSize),
                    )
                    Text(
                        text = stringResource(
                            R.string.maple_device_pair_invite_expiry,
                            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(current.expiry)),
                        ),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (current.kind == CodeKind.OFFLINE) {
                        MapleInlineButton(text = stringResource(R.string.maple_device_pair_accept_label), onClick = {
                            input = clipboard?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        })
                    }
                }
            }
        }
        val current = stage
        when {
            current is PairStage.Error -> {
                val needsCamera = current.message == R.string.maple_device_pair_camera_permission
                DialogActions(
                    confirmText = stringResource(if (needsCamera) R.string.state_ui_go_to_settings_1f2998 else R.string.maple_action_retry),
                    onCancel = onDismiss,
                    onConfirm = {
                        if (needsCamera) {
                            try {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
                                onDismiss()
                            } catch (_: ActivityNotFoundException) {
                                onRetry()
                            }
                        } else onRetry()
                    },
                )
            }
            current is PairStage.Code && current.kind != CodeKind.LAN -> DialogActions(
                cancelText = stringResource(R.string.maple_device_pair_close),
                confirmText = stringResource(R.string.maple_device_pair_copy),
                onCancel = onDismiss,
                onConfirm = {
                    val clip = ClipData.newPlainText(null, current.text)
                    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                    clipboard?.setPrimaryClip(clip) ?: return@DialogActions
                    Toast.makeText(context, R.string.maple_device_pair_copied, Toast.LENGTH_SHORT).show()
                },
            )
            else -> MapleInlineButton(text = stringResource(R.string.maple_device_pair_close), onClick = onDismiss)
        }
    }
}
