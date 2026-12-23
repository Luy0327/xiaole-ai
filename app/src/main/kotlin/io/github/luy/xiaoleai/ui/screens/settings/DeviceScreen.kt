package io.github.luy.xiaoleai.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.DeviceCapability
import io.github.luy.xiaoleai.data.model.DeviceRole
import io.github.luy.xiaoleai.data.repository.DeviceRegistryRepository
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.preference.SwitchPreference

/** 设备：本机身份（主脑）与已配对设备的逐项授权。配对与网络传输后续接入。 */
@Composable
internal fun DeviceScreen(onBack: () -> Unit) {
    val state by DeviceRegistryRepository.state.collectAsStateWithLifecycle()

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
                            summary = if (device.revoked) {
                                stringResource(R.string.maple_device_role_revoked)
                            } else {
                                stringResource(R.string.maple_device_role_summary, roleLabel(device.role))
                            },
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
