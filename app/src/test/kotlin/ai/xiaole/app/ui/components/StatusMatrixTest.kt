package ai.xiaole.app.ui.components

import ai.xiaole.app.R
import ai.xiaole.app.ui.app.Ui2ColorTokens
import ai.xiaole.app.ui.app.Ui2Tokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * design_draft §9.4 状态矩阵契约：状态 / 形状 / content 令牌 / 常驻文字。
 * 三重标识要求：组内形状唯一（色弱用户仅凭形状可辨）；每个状态有常驻文字与精确令牌映射。
 */
class StatusMatrixTest {

    private val runKeys = RunStatusKey.entries
    private val evidenceKeys = EvidenceStatusKey.entries
    private val riskKeys = RiskLevelKey.entries
    private val healthKeys = HealthStatusKey.entries

    @Test
    fun runGroup_isThirteenStatesPlusStoppingOverlay() {
        assertEquals(14, runKeys.size)
        val overlay = runKeys.filter { StatusMatrix.of(it).overlay }
        assertEquals(listOf(RunStatusKey.STOPPING), overlay)
        assertEquals(13, runKeys.count { !StatusMatrix.of(it).overlay })
    }

    @Test
    fun runGroup_shapesAreUnique_withinGroup() {
        val shapes = runKeys.map { StatusMatrix.of(it).shape }
        assertEquals(shapes.size, shapes.toSet().size)
    }

    @Test
    fun evidenceRiskHealthGroups_shapesAreUnique_withinGroup() {
        for (keys in listOf(evidenceKeys.map { StatusMatrix.of(it) }, riskKeys.map { StatusMatrix.of(it) }, healthKeys.map { StatusMatrix.of(it) })) {
            val shapes = keys.map { it.shape }
            assertEquals(shapes.size, shapes.toSet().size)
        }
    }

    @Test
    fun everyStatus_hasNonZeroDistinctLabelWithinGroup() {
        for (keys in listOf(runKeys.map { StatusMatrix.of(it) }, evidenceKeys.map { StatusMatrix.of(it) }, riskKeys.map { StatusMatrix.of(it) }, healthKeys.map { StatusMatrix.of(it) })) {
            keys.forEach { assertNotEquals("${it.labelRes}", 0, it.labelRes) }
            val labels = keys.map { it.labelRes }
            assertEquals(labels.size, labels.toSet().size)
        }
    }

    @Test
    fun tokenMapping_matchesDesignTable() {
        // §9.4 逐行钉住（改动必须同步设计稿与本测试）
        assertEquals(listOf(StatusTokenRole.TEXT_SECONDARY), StatusMatrix.of(RunStatusKey.QUEUED).tokens)
        assertEquals(listOf(StatusTokenRole.PRIMARY_CONTENT), StatusMatrix.of(RunStatusKey.RUNNING).tokens)
        assertEquals(listOf(StatusTokenRole.WARNING), StatusMatrix.of(RunStatusKey.STOPPING).tokens)
        assertEquals(listOf(StatusTokenRole.WARNING), StatusMatrix.of(RunStatusKey.AWAITING_DECISION).tokens)
        assertEquals(listOf(StatusTokenRole.WARNING), StatusMatrix.of(RunStatusKey.AWAITING_PERMISSION).tokens)
        assertEquals(listOf(StatusTokenRole.TEXT_SECONDARY), StatusMatrix.of(RunStatusKey.PAUSED).tokens)
        assertEquals(listOf(StatusTokenRole.INFO), StatusMatrix.of(RunStatusKey.RETRYING).tokens)
        assertEquals(listOf(StatusTokenRole.SUCCESS), StatusMatrix.of(RunStatusKey.SUCCEEDED).tokens)
        assertEquals(listOf(StatusTokenRole.SUCCESS, StatusTokenRole.WARNING), StatusMatrix.of(RunStatusKey.PARTIAL).tokens)
        assertEquals(listOf(StatusTokenRole.DANGER), StatusMatrix.of(RunStatusKey.FAILED).tokens)
        assertEquals(listOf(StatusTokenRole.TEXT_SECONDARY), StatusMatrix.of(RunStatusKey.CANCELLED).tokens)
        assertEquals(listOf(StatusTokenRole.TEXT_SECONDARY), StatusMatrix.of(RunStatusKey.SKIPPED).tokens)
        assertEquals(listOf(StatusTokenRole.DANGER), StatusMatrix.of(RunStatusKey.INTERRUPTED).tokens)
        assertEquals(listOf(StatusTokenRole.WARNING), StatusMatrix.of(RunStatusKey.UNKNOWN_RESULT).tokens)

        assertEquals(listOf(StatusTokenRole.INFO), StatusMatrix.of(EvidenceStatusKey.VERIFIED).tokens)
        assertEquals(listOf(StatusTokenRole.TEXT_SECONDARY), StatusMatrix.of(EvidenceStatusKey.INFERRED).tokens)
        assertEquals(listOf(StatusTokenRole.WARNING), StatusMatrix.of(EvidenceStatusKey.UNSUPPORTED).tokens)
        assertEquals(listOf(StatusTokenRole.DANGER), StatusMatrix.of(EvidenceStatusKey.CONFLICT).tokens)

        assertEquals(listOf(StatusTokenRole.TEXT_SECONDARY), StatusMatrix.of(RiskLevelKey.LOW).tokens)
        assertEquals(listOf(StatusTokenRole.WARNING), StatusMatrix.of(RiskLevelKey.MEDIUM).tokens)
        assertEquals(listOf(StatusTokenRole.DANGER), StatusMatrix.of(RiskLevelKey.HIGH).tokens)

        assertEquals(listOf(StatusTokenRole.SUCCESS), StatusMatrix.of(HealthStatusKey.OK).tokens)
        assertEquals(listOf(StatusTokenRole.WARNING), StatusMatrix.of(HealthStatusKey.DEGRADED).tokens)
        assertEquals(listOf(StatusTokenRole.DANGER), StatusMatrix.of(HealthStatusKey.BROKEN).tokens)
    }

    @Test
    fun tokenRoles_resolveToDocumentedColorTokens() {
        val t: Ui2ColorTokens = Ui2Tokens.WarmLight
        assertEquals(t.textSecondary, StatusTokenRole.TEXT_SECONDARY.resolve(t))
        assertEquals(t.primaryContent, StatusTokenRole.PRIMARY_CONTENT.resolve(t))
        assertEquals(t.warning, StatusTokenRole.WARNING.resolve(t))
        assertEquals(t.success, StatusTokenRole.SUCCESS.resolve(t))
        assertEquals(t.danger, StatusTokenRole.DANGER.resolve(t))
        assertEquals(t.info, StatusTokenRole.INFO.resolve(t))
    }

    @Test
    fun documentedShapes_matchDesignTable() {
        assertEquals(StatusShape.HOLLOW_CLOCK, StatusMatrix.of(RunStatusKey.QUEUED).shape)
        assertEquals(StatusShape.RING_PROGRESS, StatusMatrix.of(RunStatusKey.RUNNING).shape)
        assertEquals(StatusShape.STOP_BLOCK_ON_RING, StatusMatrix.of(RunStatusKey.STOPPING).shape)
        assertEquals(StatusShape.HAND_CIRCLE, StatusMatrix.of(RunStatusKey.AWAITING_DECISION).shape)
        assertEquals(StatusShape.LOCK, StatusMatrix.of(RunStatusKey.AWAITING_PERMISSION).shape)
        assertEquals(StatusShape.PAUSE_BARS_CIRCLE, StatusMatrix.of(RunStatusKey.PAUSED).shape)
        assertEquals(StatusShape.LOOP_ARROW, StatusMatrix.of(RunStatusKey.RETRYING).shape)
        assertEquals(StatusShape.CHECK_CIRCLE, StatusMatrix.of(RunStatusKey.SUCCEEDED).shape)
        assertEquals(StatusShape.HALF_FILL_CHECK_CIRCLE, StatusMatrix.of(RunStatusKey.PARTIAL).shape)
        assertEquals(StatusShape.OCTAGON_EXCLAIM, StatusMatrix.of(RunStatusKey.FAILED).shape)
        assertEquals(StatusShape.SLASH_CIRCLE, StatusMatrix.of(RunStatusKey.CANCELLED).shape)
        assertEquals(StatusShape.SKIP_ARROW_CIRCLE, StatusMatrix.of(RunStatusKey.SKIPPED).shape)
        assertEquals(StatusShape.BROKEN_RING, StatusMatrix.of(RunStatusKey.INTERRUPTED).shape)
        assertEquals(StatusShape.QUESTION_CIRCLE, StatusMatrix.of(RunStatusKey.UNKNOWN_RESULT).shape)

        assertEquals(StatusShape.QUOTE_SOURCE_SQUARE, StatusMatrix.of(EvidenceStatusKey.VERIFIED).shape)
        assertEquals(StatusShape.DASHED_CIRCLE, StatusMatrix.of(EvidenceStatusKey.INFERRED).shape)
        assertEquals(StatusShape.TRIANGLE_EXCLAIM, StatusMatrix.of(EvidenceStatusKey.UNSUPPORTED).shape)
        assertEquals(StatusShape.CROSS_ARROWS_CIRCLE, StatusMatrix.of(EvidenceStatusKey.CONFLICT).shape)

        assertEquals(StatusShape.HOLLOW_SHIELD, StatusMatrix.of(RiskLevelKey.LOW).shape)
        assertEquals(StatusShape.HALF_SHIELD, StatusMatrix.of(RiskLevelKey.MEDIUM).shape)
        assertEquals(StatusShape.SOLID_SHIELD_EXCLAIM, StatusMatrix.of(RiskLevelKey.HIGH).shape)

        assertEquals(StatusShape.CHECK_CIRCLE, StatusMatrix.of(HealthStatusKey.OK).shape)
        assertEquals(StatusShape.TRIANGLE, StatusMatrix.of(HealthStatusKey.DEGRADED).shape)
        assertEquals(StatusShape.OCTAGON_EXCLAIM, StatusMatrix.of(HealthStatusKey.BROKEN).shape)
    }

    @Test
    fun labels_matchDocumentedPersistentText() {
        assertEquals(R.string.run_status_queued, StatusMatrix.of(RunStatusKey.QUEUED).labelRes)
        assertEquals(R.string.run_status_awaiting_decision, StatusMatrix.of(RunStatusKey.AWAITING_DECISION).labelRes)
        assertEquals(R.string.run_status_unknown_result, StatusMatrix.of(RunStatusKey.UNKNOWN_RESULT).labelRes)
        assertEquals(R.string.run_status_skipped, StatusMatrix.of(RunStatusKey.SKIPPED).labelRes)
        assertEquals(R.string.evidence_status_unsupported, StatusMatrix.of(EvidenceStatusKey.UNSUPPORTED).labelRes)
        assertEquals(R.string.risk_level_high, StatusMatrix.of(RiskLevelKey.HIGH).labelRes)
        assertEquals(R.string.health_status_ok, StatusMatrix.of(HealthStatusKey.OK).labelRes)
    }
}
