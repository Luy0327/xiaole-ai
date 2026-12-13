package ai.xiaole.app.ui.screens.terminal

import ai.xiaole.app.R
import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.linux.AndroidToolchainComponent
import ai.xiaole.app.agent.terminal.linux.AndroidToolchainInstaller
import ai.xiaole.app.agent.terminal.linux.AndroidToolchainManifest
import ai.xiaole.app.agent.terminal.linux.CapabilityCheck
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.design.LumenDialogActions
import android.os.Build
import android.system.Os
import android.system.OsConstants
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun AndroidToolchainSection(
    distribution: LinuxDistribution,
    checks: List<CapabilityCheck>,
    enabled: Boolean,
    onSelect: (AndroidToolchainComponent) -> Unit,
) {
    val pages = remember { Os.sysconf(OsConstants._SC_PAGESIZE) }
    val build = checks.find { it.id == "android_build" }
    val native = checks.find { it.id == "android_native" }
    for (component in AndroidToolchainComponent.entries) {
        val isNative = component == AndroidToolchainComponent.NATIVE
        val check = if (isNative) native else build
        val reason = when {
            distribution != LinuxDistribution.DEBIAN -> R.string.env_debian_required
            !AndroidToolchainManifest.supports(component, distribution, Build.SUPPORTED_ABIS.first(), pages) -> R.string.env_unsupported
            isNative && native == null && build?.state != "PASSED" -> R.string.env_build_required
            !isNative && native != null -> R.string.env_repair_native
            else -> null
        }
        ArrowPreference(
            title = stringResource(if (isNative) R.string.env_ndk else R.string.env_build),
            summary = listOfNotNull(check?.state, stringResource(reason ?: if (check == null) R.string.linux_install else R.string.env_repair)).joinToString(" · "),
            enabled = enabled && reason == null,
            onClick = { onSelect(component) },
        )
    }
}

@Composable
internal fun AndroidToolchainConsent(
    component: AndroidToolchainComponent?,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onAccept: (AndroidToolchainComponent) -> Unit,
) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val selected = component ?: AndroidToolchainComponent.BUILD
    GlassDialog(
        show = component != null,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(if (selected == AndroidToolchainComponent.NATIVE) R.string.env_ndk else R.string.env_build),
        summary = stringResource(R.string.env_install_info,
            Formatter.formatShortFileSize(context, AndroidToolchainManifest.artifacts(selected).sumOf { it.sizeBytes }),
            Formatter.formatShortFileSize(context, AndroidToolchainInstaller.requiredBytes(selected)),
        ),
        onDismissRequest = onDismiss,
    ) {
        TextButton(text = stringResource(R.string.env_license), onClick = {
            uri.openUri("https://developer.android.com/studio/terms")
        })
        LumenDialogActions(
            confirmText = stringResource(R.string.env_accept), confirmEnabled = enabled && component != null,
            onCancel = onDismiss, onConfirm = { component?.let(onAccept) },
        )
    }
}
