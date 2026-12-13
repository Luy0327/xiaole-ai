package ai.xiaole.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import ai.xiaole.app.R
import ai.xiaole.app.ui.app.Ui2ColorTokens
import ai.xiaole.app.ui.model.PermissionStatusUi
import ai.xiaole.app.ui.model.RunStatusUi
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ai.xiaole.app.ui.design.Lumen
import top.yukonga.miuix.kmp.basic.ButtonDefaults

// All status text resolves through the same readable Lumen roles as page content.
val StatusSuccess: Color @Composable get() = Lumen.colors.statusContent.done
val StatusWarning: Color @Composable get() = Lumen.colors.statusContent.waiting
val StatusError: Color @Composable get() = Lumen.colors.statusContent.error
val StatusRunning: Color @Composable get() = Lumen.identityContent
val StatusIdle: Color @Composable get() = Lumen.colors.label2

@Composable
internal fun destructiveActionColors() = ButtonDefaults.textButtonColors(
    color = Lumen.colors.status.error.copy(alpha = 0.14f),
    textColor = Lumen.colors.statusContent.error,
)

// ── RunStatusUi 映射 ──────────────────────────────────────────────────

@Composable
fun RunStatusUi.color(): Color = when (this) {
    RunStatusUi.Running -> StatusRunning
    RunStatusUi.Success -> StatusSuccess
    RunStatusUi.Failed -> StatusError
    RunStatusUi.Cancelled -> StatusIdle
}

@Composable
fun RunStatusUi.label(): String = stringResource(when (this) {
    RunStatusUi.Running -> R.string.tool_status_running
    RunStatusUi.Success -> R.string.tool_status_success
    RunStatusUi.Failed -> R.string.tool_status_failed
    RunStatusUi.Cancelled -> R.string.status_cancelled
})

// ── PermissionStatusUi 映射 ───────────────────────────────────────────

@Composable
fun PermissionStatusUi.color(): Color = when (this) {
    PermissionStatusUi.Available -> StatusIdle
    PermissionStatusUi.Warning -> StatusWarning
    PermissionStatusUi.Missing -> StatusError
    PermissionStatusUi.Disabled -> StatusIdle
}

@Composable
fun PermissionStatusUi.label(): String = stringResource(when (this) {
    PermissionStatusUi.Available -> R.string.status_ready
    PermissionStatusUi.Warning -> R.string.status_needs_attention
    PermissionStatusUi.Missing -> R.string.status_unauthorized
    PermissionStatusUi.Disabled -> R.string.status_disabled
})

// ── §9.4 统一状态矩阵（design_draft R23：状态 / 形状 / content 令牌 / 常驻文字）──

/**
 * 状态形状（三重标识之一）。组内形状唯一——色弱用户仅凭形状即可区分，16dp 下可辨。
 * 实际绘制由组件按形状标识实现，本层只锁语义。
 */
enum class StatusShape {
    HOLLOW_CLOCK, RING_PROGRESS, STOP_BLOCK_ON_RING, HAND_CIRCLE, LOCK,
    PAUSE_BARS_CIRCLE, LOOP_ARROW, CHECK_CIRCLE, HALF_FILL_CHECK_CIRCLE,
    OCTAGON_EXCLAIM, SLASH_CIRCLE, SKIP_ARROW_CIRCLE, BROKEN_RING, QUESTION_CIRCLE,
    QUOTE_SOURCE_SQUARE, DASHED_CIRCLE, TRIANGLE_EXCLAIM, CROSS_ARROWS_CIRCLE,
    HOLLOW_SHIELD, HALF_SHIELD, SOLID_SHIELD_EXCLAIM,
    TRIANGLE, OCTAGON,
}

/** content 令牌角色：按当前六变体（Ui2ColorTokens）解析为具体颜色。 */
enum class StatusTokenRole {
    TEXT_SECONDARY, PRIMARY_CONTENT, WARNING, SUCCESS, DANGER, INFO;

    internal fun resolve(tokens: Ui2ColorTokens): Color = when (this) {
        TEXT_SECONDARY -> tokens.textSecondary
        PRIMARY_CONTENT -> tokens.primaryContent
        WARNING -> tokens.warning
        SUCCESS -> tokens.success
        DANGER -> tokens.danger
        INFO -> tokens.info
    }
}

/** 一个状态的完整呈现规格。components 只引用此规格，不自造形状/颜色/文案。 */
data class StatusSpec(
    val shape: StatusShape,
    val tokens: List<StatusTokenRole>,
    val labelRes: Int,
    /** 停止中是叠加在运行中/重试中上的正交标志（13+1）。 */
    val overlay: Boolean = false,
)

/** 运行态 13 + 停止中叠加标志 1。 */
enum class RunStatusKey {
    QUEUED, RUNNING, STOPPING, AWAITING_DECISION, AWAITING_PERMISSION,
    PAUSED, RETRYING, SUCCEEDED, PARTIAL, FAILED, CANCELLED, SKIPPED,
    INTERRUPTED, UNKNOWN_RESULT,
}

/** 证据态 4（结论/产出物标记）。 */
enum class EvidenceStatusKey { VERIFIED, INFERRED, UNSUPPORTED, CONFLICT }

/** 风险级 3（高风险不可逆时追加"不可撤销"文字，见 §5.3）。 */
enum class RiskLevelKey { LOW, MEDIUM, HIGH }

/** 健康态 3（权限/网络/Root 等降级信号）。 */
enum class HealthStatusKey { OK, DEGRADED, BROKEN }

/** §9.4 矩阵唯一出处。逐行与设计稿表保持一致，改动必须同步 StatusMatrixTest。 */
object StatusMatrix {

    fun of(key: RunStatusKey): StatusSpec = when (key) {
        RunStatusKey.QUEUED -> StatusSpec(StatusShape.HOLLOW_CLOCK, listOf(StatusTokenRole.TEXT_SECONDARY), R.string.run_status_queued)
        RunStatusKey.RUNNING -> StatusSpec(StatusShape.RING_PROGRESS, listOf(StatusTokenRole.PRIMARY_CONTENT), R.string.run_status_running)
        RunStatusKey.STOPPING -> StatusSpec(StatusShape.STOP_BLOCK_ON_RING, listOf(StatusTokenRole.WARNING), R.string.run_status_stopping, overlay = true)
        RunStatusKey.AWAITING_DECISION -> StatusSpec(StatusShape.HAND_CIRCLE, listOf(StatusTokenRole.WARNING), R.string.run_status_awaiting_decision)
        RunStatusKey.AWAITING_PERMISSION -> StatusSpec(StatusShape.LOCK, listOf(StatusTokenRole.WARNING), R.string.run_status_awaiting_permission)
        RunStatusKey.PAUSED -> StatusSpec(StatusShape.PAUSE_BARS_CIRCLE, listOf(StatusTokenRole.TEXT_SECONDARY), R.string.run_status_paused)
        RunStatusKey.RETRYING -> StatusSpec(StatusShape.LOOP_ARROW, listOf(StatusTokenRole.INFO), R.string.run_status_retrying)
        RunStatusKey.SUCCEEDED -> StatusSpec(StatusShape.CHECK_CIRCLE, listOf(StatusTokenRole.SUCCESS), R.string.run_status_succeeded)
        RunStatusKey.PARTIAL -> StatusSpec(StatusShape.HALF_FILL_CHECK_CIRCLE, listOf(StatusTokenRole.SUCCESS, StatusTokenRole.WARNING), R.string.run_status_partial)
        RunStatusKey.FAILED -> StatusSpec(StatusShape.OCTAGON_EXCLAIM, listOf(StatusTokenRole.DANGER), R.string.run_status_failed)
        RunStatusKey.CANCELLED -> StatusSpec(StatusShape.SLASH_CIRCLE, listOf(StatusTokenRole.TEXT_SECONDARY), R.string.run_status_cancelled)
        RunStatusKey.SKIPPED -> StatusSpec(StatusShape.SKIP_ARROW_CIRCLE, listOf(StatusTokenRole.TEXT_SECONDARY), R.string.run_status_skipped)
        RunStatusKey.INTERRUPTED -> StatusSpec(StatusShape.BROKEN_RING, listOf(StatusTokenRole.DANGER), R.string.run_status_interrupted)
        RunStatusKey.UNKNOWN_RESULT -> StatusSpec(StatusShape.QUESTION_CIRCLE, listOf(StatusTokenRole.WARNING), R.string.run_status_unknown_result)
    }

    fun of(key: EvidenceStatusKey): StatusSpec = when (key) {
        EvidenceStatusKey.VERIFIED -> StatusSpec(StatusShape.QUOTE_SOURCE_SQUARE, listOf(StatusTokenRole.INFO), R.string.evidence_status_verified)
        EvidenceStatusKey.INFERRED -> StatusSpec(StatusShape.DASHED_CIRCLE, listOf(StatusTokenRole.TEXT_SECONDARY), R.string.evidence_status_inferred)
        EvidenceStatusKey.UNSUPPORTED -> StatusSpec(StatusShape.TRIANGLE_EXCLAIM, listOf(StatusTokenRole.WARNING), R.string.evidence_status_unsupported)
        EvidenceStatusKey.CONFLICT -> StatusSpec(StatusShape.CROSS_ARROWS_CIRCLE, listOf(StatusTokenRole.DANGER), R.string.evidence_status_conflict)
    }

    fun of(key: RiskLevelKey): StatusSpec = when (key) {
        RiskLevelKey.LOW -> StatusSpec(StatusShape.HOLLOW_SHIELD, listOf(StatusTokenRole.TEXT_SECONDARY), R.string.risk_level_low)
        RiskLevelKey.MEDIUM -> StatusSpec(StatusShape.HALF_SHIELD, listOf(StatusTokenRole.WARNING), R.string.risk_level_medium)
        RiskLevelKey.HIGH -> StatusSpec(StatusShape.SOLID_SHIELD_EXCLAIM, listOf(StatusTokenRole.DANGER), R.string.risk_level_high)
    }

    fun of(key: HealthStatusKey): StatusSpec = when (key) {
        HealthStatusKey.OK -> StatusSpec(StatusShape.CHECK_CIRCLE, listOf(StatusTokenRole.SUCCESS), R.string.health_status_ok)
        HealthStatusKey.DEGRADED -> StatusSpec(StatusShape.TRIANGLE, listOf(StatusTokenRole.WARNING), R.string.health_status_degraded)
        HealthStatusKey.BROKEN -> StatusSpec(StatusShape.OCTAGON_EXCLAIM, listOf(StatusTokenRole.DANGER), R.string.health_status_broken)
    }
}
