package ai.xiaole.app.ui.screens.diagnostics

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.R
import ai.xiaole.app.agent.device.RootAccessState
import ai.xiaole.app.agent.rootworker.RootWorkerStatus
import ai.xiaole.app.ui.app.LocalUi2ColorTokens
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.design.LumenLegacySection
import ai.xiaole.app.ui.design.LumenSectionLabel
import ai.xiaole.app.ui.design.LumenSpring
import ai.xiaole.app.ui.design.RollingNumber
import ai.xiaole.app.ui.design.enterSpec
import ai.xiaole.app.ui.model.DiagnosticItemUi
import ai.xiaole.app.ui.model.DiagnosticStatus
import ai.xiaole.app.ui.model.PermissionHealthItemUi
import ai.xiaole.app.ui.model.buildSystemDiagnostics
import ai.xiaole.app.ui.state.description
import ai.xiaole.app.ui.state.rememberDeviceCapabilities
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 系统健康（改造方案 §1.4）：取代 Permissions / SystemDiagnostics / SystemEnhance 三页。
 * 顶部健康环汇总「正常 / 需处理 / 不可用」，下分权限、Root 与执行器、系统增强、应用信息。
 */
@Composable
internal fun SystemHealthScreen(
    permissions: List<PermissionHealthItemUi>,
    root: RootAccessState,
    worker: RootWorkerStatus?,
    appVersion: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenPermission: (String) -> Unit,
    onRequestRoot: () -> Unit,
) {
    val context = LocalContext.current
    val capabilities = rememberDeviceCapabilities()
    val diagnostics = buildSystemDiagnostics(
        permissions = permissions,
        rootStatus = root.status,
        rootReasonCode = root.reasonCode,
        rootChecking = root.isChecking,
        worker = worker,
    )
    val permissionItems = diagnostics.filter { it.id.startsWith("permission:") }
    val rootItems = diagnostics.filter { it.id == "root" || it.id == "worker" }
    val showWorkerUnavailableNote = rootItems.firstOrNull { it.id == "worker" }?.showWorkerUnavailableNote == true
    val canRequestRoot = capabilities.root.suPresent && !capabilities.root.isGranted

    ScaffoldPage(
        title = stringResource(R.string.system_health_title),
        onBack = onBack,
    ) {
        item(key = "summary") {
            HealthSummary(diagnostics, onRefresh)
        }

        item(key = "permissions-title") { LumenSectionLabel(stringResource(R.string.ui2_diagnostics_permissions)) }
        items(permissionItems.size, key = { permissionItems[it].id }) { index ->
            val item = permissionItems[index]
            DiagnosticRow(item = item, onClick = { onOpenPermission(item.id.removePrefix("permission:")) })
        }

        item(key = "root-title") { LumenSectionLabel(stringResource(R.string.ui2_diagnostics_root_worker)) }
        items(rootItems.size, key = { rootItems[it].id }) { index ->
            val item = rootItems[index]
            DiagnosticRow(
                item = item,
                title = if (item.titleResource != 0) stringResource(item.titleResource) else item.title,
                onClick = null,
            )
        }
        item(key = "root-access") {
            LumenLegacySection(modifier = Modifier.padding(horizontal = 12.dp).padding(vertical = 4.dp)) {
                BasicComponent(
                    title = "Root",
                    summary = capabilities.root.description(context),
                    endActions = {
                        TextButton(
                            text = stringResource(
                                if (canRequestRoot) R.string.capability_root_request else R.string.capability_root_refresh,
                            ),
                            enabled = !capabilities.root.isChecking,
                            minWidth = 0.dp,
                            minHeight = 32.dp,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            onClick = if (canRequestRoot) onRequestRoot else onRefresh,
                        )
                    },
                )
                BasicComponent(
                    title = stringResource(R.string.capability_xposed_service),
                    summary = stringResource(
                        if (capabilities.xposedConnected) R.string.capability_xposed_connected
                        else R.string.capability_xposed_disconnected,
                    ),
                )
                BasicComponent(
                    title = stringResource(R.string.capability_xposed_help),
                    summary = stringResource(R.string.capability_xposed_help_summary),
                )
            }
        }
        if (showWorkerUnavailableNote) {
            item(key = "worker-note") {
                Text(
                    text = stringResource(R.string.ui2_diagnostics_worker_unknown),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        item(key = "features") {
            LumenSectionLabel(stringResource(R.string.capability_enhancements))
            LumenLegacySection(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                FeatureRow(R.string.capability_root_device, R.string.capability_root_device_summary)
                FeatureRow(R.string.capability_root_data, R.string.capability_root_data_summary)
                FeatureRow(R.string.capability_root_linux, R.string.capability_root_linux_summary)
                FeatureRow(R.string.capability_hook_google, R.string.capability_hook_google_summary)
                FeatureRow(R.string.capability_hook_accessibility, R.string.capability_hook_accessibility_summary)
            }
        }

        item(key = "app") {
            LumenSectionLabel(stringResource(R.string.ui2_diagnostics_app))
            LumenLegacySection(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                BasicComponent(title = stringResource(R.string.ui_about_version_title), summary = appVersion)
            }
        }
    }
}

@Composable
private fun FeatureRow(title: Int, summary: Int) {
    BasicComponent(title = stringResource(title), summary = stringResource(summary))
}

private enum class HealthBucket { Ready, NeedsAction, Unavailable }

private fun DiagnosticStatus.bucket(): HealthBucket = when (this) {
    DiagnosticStatus.READY -> HealthBucket.Ready
    DiagnosticStatus.MISSING, DiagnosticStatus.WARNING -> HealthBucket.NeedsAction
    DiagnosticStatus.DISABLED, DiagnosticStatus.CHECKING, DiagnosticStatus.UNKNOWN -> HealthBucket.Unavailable
}

/** 健康环：三段弧依次生长（M20），计数数字滚动；文字图例保证不只靠颜色识别。 */
@Composable
private fun HealthSummary(items: List<DiagnosticItemUi>, onRefresh: () -> Unit) {
    val tokens = LocalUi2ColorTokens.current
    val counts = HealthBucket.entries.associateWith { b -> items.count { it.status.bucket() == b } }
    val total = items.size.coerceAtLeast(1)
    val colors = mapOf(
        HealthBucket.Ready to tokens.success,
        HealthBucket.NeedsAction to tokens.warning,
        HealthBucket.Unavailable to tokens.textSecondary,
    )
    val labels = mapOf(
        HealthBucket.Ready to stringResource(R.string.system_health_ready),
        HealthBucket.NeedsAction to stringResource(R.string.system_health_needs_action),
        HealthBucket.Unavailable to stringResource(R.string.system_health_unavailable),
    )
    val growth = remember { Animatable(0f) }
    val growSpec = enterSpec<Float>(LumenSpring.Gentle)
    LaunchedEffect(Unit) { growth.animateTo(1f, growSpec) }
    val description = HealthBucket.entries.joinToString { "${labels[it]} ${counts[it]}" }

    LumenLegacySection(modifier = Modifier.padding(horizontal = 12.dp).padding(top = 8.dp, bottom = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp).semantics { contentDescription = description },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(88.dp)) {
                    val stroke = 8.dp.toPx()
                    val gap = if (counts.values.count { it > 0 } > 1) 6f else 0f
                    var start = -90f
                    drawArc(
                        color = tokens.stateSelected,
                        startAngle = 0f, sweepAngle = 360f, useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke),
                    )
                    HealthBucket.entries.forEach { bucket ->
                        val sweep = 360f * (counts.getValue(bucket).toFloat() / total) * growth.value
                        if (sweep > 0f) {
                            drawArc(
                                color = colors.getValue(bucket),
                                startAngle = start + gap / 2,
                                sweepAngle = (sweep - gap).coerceAtLeast(0.5f),
                                useCenter = false,
                                topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                                size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                                style = Stroke(stroke, cap = StrokeCap.Round),
                            )
                        }
                        start += sweep
                    }
                }
                RollingNumber(counts.getValue(HealthBucket.Ready), fontSize = 22.sp)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HealthBucket.entries.forEach { bucket ->
                    LegendRow(colors.getValue(bucket), labels.getValue(bucket), counts.getValue(bucket))
                }
            }
        }
        TextButton(
            text = stringResource(R.string.ui2_diagnostics_refresh),
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp),
        )
    }
}

@Composable
private fun LegendRow(color: Color, label: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(50)))
        Spacer(Modifier.width(8.dp))
        Text(label, modifier = Modifier.weight(1f), color = MiuixTheme.colorScheme.onSurface)
        RollingNumber(count)
    }
}

@Composable
private fun DiagnosticRow(item: DiagnosticItemUi, title: String = item.title, onClick: (() -> Unit)?) {
    val statusText = stringResource(item.status.labelResource())
    LumenLegacySection(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        BasicComponent(
            title = title,
            summary = buildString {
                val detail = if (item.detailResource != 0) {
                    if (item.detailFormatArgs.isEmpty()) stringResource(item.detailResource)
                    else stringResource(item.detailResource, *item.detailFormatArgs.toTypedArray())
                } else item.detail
                if (detail.isNotBlank()) append(detail)
                item.reasonCode?.let { if (isNotEmpty()) append(" · "); append(it) }
            }.ifBlank { null },
            onClick = onClick,
            endActions = { StatusPill(item.status, statusText) },
        )
    }
}

/** 状态三重编码：色点 + 文字 + 颜色。 */
@Composable
private fun StatusPill(status: DiagnosticStatus, text: String) {
    val color = status.color()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(color, RoundedCornerShape(50)))
        Spacer(Modifier.width(4.dp))
        Text(text, color = color, fontSize = MiuixTheme.textStyles.body2.fontSize)
    }
}

private fun DiagnosticStatus.labelResource(): Int = when (this) {
    DiagnosticStatus.READY -> R.string.ui2_diagnostics_ready
    DiagnosticStatus.MISSING -> R.string.ui2_diagnostics_missing
    DiagnosticStatus.WARNING -> R.string.ui2_diagnostics_warning
    DiagnosticStatus.DISABLED -> R.string.ui2_diagnostics_disabled
    DiagnosticStatus.CHECKING -> R.string.ui2_diagnostics_checking
    DiagnosticStatus.UNKNOWN -> R.string.ui2_diagnostics_unknown
}

@Composable
private fun DiagnosticStatus.color(): Color {
    val tokens = LocalUi2ColorTokens.current
    return when (this) {
        DiagnosticStatus.READY -> tokens.success
        DiagnosticStatus.MISSING, DiagnosticStatus.WARNING -> tokens.warning
        DiagnosticStatus.DISABLED, DiagnosticStatus.CHECKING, DiagnosticStatus.UNKNOWN -> tokens.textSecondary
    }
}
