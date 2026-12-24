package io.github.luy.xiaoleai.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.device.DevicePairingCodec
import io.github.luy.xiaoleai.data.model.DeviceCapability
import io.github.luy.xiaoleai.data.model.DeviceRole
import io.github.luy.xiaoleai.data.repository.DeviceRegistryRepository
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MaplePrimaryButton
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.components.qrCodeImage
import io.github.luy.xiaoleai.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DateFormat
import java.util.Date

/** 设备：本机身份（主脑）、离线配对码邀请与确认、已配对设备的逐项授权。 */
@Composable
internal fun DeviceScreen(onBack: () -> Unit) {
    val state by DeviceRegistryRepository.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var inviteCode by remember { mutableStateOf<String?>(null) }
    var acceptCode by remember { mutableStateOf("") }
    var pairingError by remember { mutableStateOf<String?>(null) }
    val inviteImage = remember(inviteCode) { inviteCode?.let { qrCodeImage(it) } }
    val inviteExpiryLabel = remember(inviteCode) {
        (inviteCode?.let { DevicePairingCodec.decode(it) } as? DevicePairingCodec.Invite)
            ?.expiresAtMs
            ?.let { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) }
    }
    val inviteFailedText = stringResource(R.string.maple_device_pair_invite_failed)
    val pairCopiedText = stringResource(R.string.maple_device_pair_copied)
    val pairFailedText = stringResource(R.string.maple_device_pair_failed)

    ScaffoldPage(
        title = stringResource(R.string.maple_device_route_title),
        onBack = onBack,
    ) {
        val current = state
        if (current == null) {
            item(key = "device_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_task_loading))
            }
        } else {
            settingsGroup(key = "device_self", titleRes = R.string.maple_device_self_title) {
                BasicComponent(
                    title = current.selfName,
                    summary = stringResource(R.string.maple_device_role_summary, stringResource(R.string.maple_device_role_primary)),
                )
            }
            settingsGroup(key = "device_pair", titleRes = R.string.maple_device_pair_title) {
                MaplePrimaryButton(
                    text = stringResource(R.string.maple_device_pair_invite_button),
                    onClick = {
                        inviteCode = DeviceRegistryRepository.createInvite()
                        pairingError = if (inviteCode == null) {
                            inviteFailedText
                        } else {
                            null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (inviteCode != null) {
                    Text(
                        text = stringResource(R.string.maple_device_pair_invite_hint),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(
                            horizontal = MapleDimens.CardContentPadding,
                            vertical = MapleDimens.PageTopSpacing,
                        ),
                    )
                    inviteImage?.let { image ->
                        Image(
                            bitmap = image,
                            contentDescription = stringResource(R.string.maple_device_pair_qr_description),
                            modifier = Modifier
                                .size(MapleDimens.QrCodeSize)
                                .padding(horizontal = MapleDimens.CardContentPadding),
                        )
                    }
                    Text(
                        text = inviteCode.orEmpty(),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(horizontal = MapleDimens.CardContentPadding),
                    )
                    inviteExpiryLabel?.let { expiry ->
                        Text(
                            text = stringResource(R.string.maple_device_pair_invite_expiry, expiry),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = MapleDimens.CardContentPadding),
                        )
                    }
                    MapleInlineButton(
                        text = stringResource(R.string.maple_device_pair_copy),
                        onClick = {
                            clipboard.setText(AnnotatedString(inviteCode.orEmpty()))
                            Toast.makeText(
                                context,
                                pairCopiedText,
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        modifier = Modifier.padding(horizontal = MapleDimens.CardContentPadding),
                    )
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MapleDimens.CardContentPadding, vertical = MapleDimens.PageTopSpacing),
                    colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface),
                ) {
                    Text(
                        text = stringResource(R.string.maple_device_pair_accept_label),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(MapleDimens.CardContentPadding),
                    )
                    if (acceptCode.isEmpty()) {
                        Text(
                            text = stringResource(R.string.maple_device_pair_accept_placeholder),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(
                                horizontal = MapleDimens.CardContentPadding,
                                vertical = MapleDimens.PageTopSpacing,
                            ),
                        )
                    }
                    BasicTextField(
                        state = rememberDraftTextFieldState(acceptCode) { acceptCode = it },
                        textStyle = MiuixTheme.textStyles.footnote2.copy(
                            color = MiuixTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            // Lazy 列表条目高度无上限；上限截断后内部滚动在有限高度内测量。
                            .heightIn(min = MapleDimens.TextAreaMinHeight, max = 160.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = MapleDimens.CardContentPadding, vertical = MapleDimens.PageTopSpacing),
                    )
                }
                MaplePrimaryButton(
                    text = stringResource(R.string.maple_device_pair_complete_button),
                    enabled = acceptCode.isNotBlank(),
                    onClick = {
                        val ok = DeviceRegistryRepository.completePairing(acceptCode)
                        if (ok) {
                            acceptCode = ""
                            pairingError = null
                            Toast.makeText(context, R.string.maple_device_pair_success, Toast.LENGTH_SHORT).show()
                        } else {
                            pairingError = pairFailedText
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                MapleInlineError(
                    message = pairingError,
                    modifier = Modifier.padding(top = MapleDimens.IconEndPadding),
                )
            }
            if (current.pairedDevices.isEmpty()) {
                item(key = "device_empty") {
                    ListEmptyState(
                        title = stringResource(R.string.maple_device_empty_title),
                        summary = stringResource(R.string.maple_device_empty_summary),
                    )
                }
            } else {
                settingsGroup(key = "device_paired", titleRes = R.string.maple_device_paired_title) {
                    current.pairedDevices.forEach { device ->
                        BasicComponent(
                            title = device.name,
                            summary = buildList {
                                add(
                                    if (device.revoked) {
                                        stringResource(R.string.maple_device_role_revoked)
                                    } else {
                                        stringResource(R.string.maple_device_role_summary, roleLabel(device.role))
                                    },
                                )
                                add(
                                    device.lastSeenAtMs?.let { seen ->
                                        stringResource(
                                            R.string.maple_device_last_seen,
                                            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(seen)),
                                        )
                                    } ?: stringResource(R.string.maple_device_never_seen),
                                )
                            }.joinToString(" · "),
                        )
                        DeviceCapability.entries.forEach { capability ->
                            SwitchPreference(
                                title = capabilityLabel(capability),
                                checked = device.allows(capability),
                                enabled = !device.revoked,
                                onCheckedChange = { checked ->
                                    DeviceRegistryRepository.setCapability(device.id, capability, checked)
                                },
                            )
                        }
                        if (!device.revoked) {
                            MapleArrowPreference(
                                title = stringResource(R.string.maple_device_revoke),
                                onClick = { DeviceRegistryRepository.revoke(device.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun roleLabel(role: DeviceRole): String = when (role) {
    DeviceRole.PRIMARY -> stringResource(R.string.maple_device_role_primary)
    DeviceRole.LINK -> stringResource(R.string.maple_device_role_link)
    DeviceRole.DESKTOP -> stringResource(R.string.maple_device_role_desktop)
}

@Composable
private fun capabilityLabel(capability: DeviceCapability): String = when (capability) {
    DeviceCapability.FILES -> stringResource(R.string.maple_device_cap_files)
    DeviceCapability.SHARE -> stringResource(R.string.maple_device_cap_share)
    DeviceCapability.NOTIFICATIONS -> stringResource(R.string.maple_device_cap_notifications)
    DeviceCapability.APP_CONTROL -> stringResource(R.string.maple_device_cap_app_control)
}
