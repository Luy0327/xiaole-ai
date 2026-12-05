package ai.xiaole.app.ui.screens.dashboard

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.R
import ai.xiaole.app.agent.device.RootAccessState
import ai.xiaole.app.agent.device.RootAccessStatus
import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.linux.LinuxEnvironmentPaths
import top.yukonga.miuix.kmp.basic.Text

internal enum class DashboardCapability { READY, CHECKING, ACTION_REQUIRED, UNAVAILABLE }

internal fun dashboardActiveTaskCount(
    chatRunning: Boolean,
    terminalSessionsRunning: Int,
    detachedTasksRunning: Int,
): Int = (if (chatRunning) 1 else 0) +
    terminalSessionsRunning.coerceAtLeast(0) +
    detachedTasksRunning.coerceAtLeast(0)

internal fun dashboardRootCapability(status: RootAccessStatus): DashboardCapability = when (status) {
    RootAccessStatus.GRANTED -> DashboardCapability.READY
    RootAccessStatus.UNKNOWN -> DashboardCapability.CHECKING
    RootAccessStatus.UNAVAILABLE -> DashboardCapability.UNAVAILABLE
    RootAccessStatus.NOT_GRANTED,
    RootAccessStatus.DENIED,
    RootAccessStatus.TIMED_OUT,
    -> DashboardCapability.ACTION_REQUIRED
}

private data class DashboardSnapshot(
    val deviceName: String,
    val abi: String,
    val androidVersion: String,
    val root: DashboardCapability,
    val linuxReady: Boolean,
    val permissionAttention: Int,
    val activeTasks: Int,
)

@Composable
internal fun DashboardScreen(
    rootState: RootAccessState,
    permissionAttention: Int,
    activeTasks: Int,
    onOpenChat: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenRoot: () -> Unit,
    onRunCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val snapshot = remember(rootState.status, permissionAttention, activeTasks) {
        DashboardSnapshot(
            deviceName = listOf(Build.MANUFACTURER, Build.MODEL)
                .filter { it.isNotBlank() }
                .joinToString(" "),
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
            androidVersion = "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}",
            root = dashboardRootCapability(rootState.status),
            linuxReady = LinuxDistribution.entries.any { distribution ->
                LinuxEnvironmentPaths.rootfsReady(
                    LinuxEnvironmentPaths.rootfsDir(context, distribution).path,
                )
            },
            permissionAttention = permissionAttention,
            activeTasks = activeTasks,
        )
    }
    var checkGeneration by rememberSaveable { mutableIntStateOf(0) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF06111F), Color(0xFF081A2D), Color(0xFF050B14)),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.dashboard_title),
                color = Color(0xFFEAF7FF),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.dashboard_subtitle),
                color = Color(0xFF8FB3C9),
                fontSize = 14.sp,
            )
            GlassCard {
                SectionLabel(stringResource(R.string.dashboard_device))
                Spacer(Modifier.height(6.dp))
                Text(snapshot.deviceName, color = Color(0xFFF2FBFF), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(snapshot.androidVersion, color = Color(0xFF8FB3C9), fontSize = 13.sp)
                Text(snapshot.abi, color = Color(0xFF52D6FF), fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CapabilityCard(
                    title = stringResource(R.string.dashboard_root),
                    value = rootCapabilityLabel(snapshot.root),
                    capability = snapshot.root,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenRoot,
                )
                CapabilityCard(
                    title = stringResource(R.string.dashboard_linux),
                    value = stringResource(
                        if (snapshot.linuxReady) R.string.dashboard_linux_ready else R.string.dashboard_linux_missing,
                    ),
                    capability = if (snapshot.linuxReady) DashboardCapability.READY else DashboardCapability.UNAVAILABLE,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenTerminal,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CapabilityCard(
                    title = stringResource(R.string.dashboard_permissions),
                    value = if (snapshot.permissionAttention == 0) {
                        stringResource(R.string.dashboard_permission_ok)
                    } else {
                        stringResource(R.string.dashboard_permission_attention, snapshot.permissionAttention)
                    },
                    capability = if (snapshot.permissionAttention == 0) {
                        DashboardCapability.READY
                    } else {
                        DashboardCapability.ACTION_REQUIRED
                    },
                    modifier = Modifier.weight(1f),
                    onClick = onOpenPermissions,
                )
                CapabilityCard(
                    title = stringResource(R.string.dashboard_tasks),
                    value = if (snapshot.activeTasks == 0) {
                        stringResource(R.string.dashboard_no_active_tasks)
                    } else {
                        stringResource(R.string.dashboard_active_tasks, snapshot.activeTasks)
                    },
                    capability = if (snapshot.activeTasks == 0) {
                        DashboardCapability.READY
                    } else {
                        DashboardCapability.CHECKING
                    },
                    modifier = Modifier.weight(1f),
                    onClick = onOpenChat,
                )
            }
            GlassCard {
                SectionLabel(stringResource(R.string.dashboard_quick_actions))
                Spacer(Modifier.height(10.dp))
                ActionRow(stringResource(R.string.dashboard_open_chat), onOpenChat)
                ActionRow(stringResource(R.string.dashboard_open_terminal), onOpenTerminal)
                ActionRow(stringResource(R.string.dashboard_run_check), {
                    onRunCheck()
                    checkGeneration++
                })
                Text(
                    text = stringResource(R.string.dashboard_last_check) + " · " +
                        if (checkGeneration > 0) stringResource(R.string.dashboard_checked_now) else "—",
                    color = Color(0xFF6F95AA),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun rootCapabilityLabel(capability: DashboardCapability): String = stringResource(
    when (capability) {
        DashboardCapability.READY -> R.string.dashboard_root_ready
        DashboardCapability.CHECKING -> R.string.dashboard_root_checking
        DashboardCapability.ACTION_REQUIRED -> R.string.dashboard_root_denied
        DashboardCapability.UNAVAILABLE -> R.string.dashboard_root_unavailable
    },
)

@Composable
private fun GlassCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x99102035))
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Color(0xFF52D6FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun CapabilityCard(
    title: String,
    value: String,
    capability: DashboardCapability,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val accent = when (capability) {
        DashboardCapability.READY -> Color(0xFF39E6C2)
        DashboardCapability.CHECKING -> Color(0xFF52D6FF)
        DashboardCapability.ACTION_REQUIRED -> Color(0xFFFFC857)
        DashboardCapability.UNAVAILABLE -> Color(0xFFFF8095)
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x99102035))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(title, color = Color(0xFF8FB3C9), fontSize = 12.sp)
        Text(value, color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Box(
            modifier = Modifier
                .fillMaxWidth(0.35f)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent),
        )
    }
}

@Composable
private fun ActionRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color(0xFFE8F7FF), fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text("›", color = Color(0xFF52D6FF), fontSize = 20.sp)
    }
}
