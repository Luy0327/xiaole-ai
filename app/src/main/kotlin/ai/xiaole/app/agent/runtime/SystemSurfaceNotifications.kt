package ai.xiaole.app.agent.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import ai.xiaole.app.R
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.ui.MainActivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** 发布已落盘的待确认通知，并在裁决后撤销。 */
internal object PendingDecisionNotificationCenter {
    const val EXTRA_DECISION_ID = "ai.xiaole.app.extra.DECISION_ID"
    private const val CHANNEL = "xiaole_ui2_decisions"
    private const val BRAND_COLOR = 0xFF4285F4.toInt()
    private val ledger = DecisionNotificationLedger()
    private val active = LinkedHashMap<String, PendingDecisionNotice>()
    private val mutableChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val changes = mutableChanges.asSharedFlow()

    @Synchronized
    fun publish(context: Context, notice: PendingDecisionNotice) {
        present(context, active.values.filterNot { it.decisionId == notice.decisionId } + notice)
        mutableChanges.tryEmit(Unit)
    }

    @Synchronized
    fun restore(context: Context, readNotices: () -> List<PendingDecisionNotice>) {
        present(context, readNotices())
    }

    @Synchronized
    fun present(context: Context, notices: List<PendingDecisionNotice>): List<NotificationDelivery> {
        ensureChannel(context)
        val plan = ledger.reconcile(notices)
        plan.cancelIds.forEach { cancel(context, it) }
        active.clear()
        notices.forEach { active[it.decisionId] = it }
        val deliveries = plan.publish.map { notice -> notice to deliver(context, notice) }
        // 系统拒绝/失败不把通知记为已发布；D12 兜底的同时，下次同步仍可重试。
        ledger.forget(deliveries.filter { it.second != NotificationDelivery.DELIVERED }.map { it.first.decisionId })
        return deliveries.map { it.second }
    }

    @Synchronized
    fun resolve(context: Context, decisionId: String) {
        active.remove(decisionId)
        ledger.reconcile(active.values.toList()).cancelIds.forEach { cancel(context, it) }
        mutableChanges.tryEmit(Unit)
    }

    @Synchronized
    fun resetForTest() {
        ledger.forget(active.keys.toList())
        active.clear()
    }

    private fun deliver(context: Context, notice: PendingDecisionNotice): NotificationDelivery {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return NotificationDelivery.FAILED
        if (!manager.areNotificationsEnabled()) return NotificationDelivery.NOTIFICATIONS_DISABLED
        val ui = DecisionNotificationProjection.project(notice)
        val open = PendingIntent.getActivity(
            context,
            notificationIdFor(notice.decisionId),
            decisionIntent(context, notice),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = buildString {
            append(resolveText(context, ui.body))
            ui.riskNotice?.let { risk ->
                append('\n')
                append(resolveText(context, risk))
            }
        }
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND_COLOR)
            .setContentTitle(resolveText(context, ui.title))
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body.take(600)))
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(null, resolveText(context, ui.actionLabel), open).build(),
            )
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        return runCatching {
            manager.notify(notificationIdFor(notice.decisionId), notification)
            NotificationDelivery.DELIVERED
        }.getOrElse { failure ->
            AndroidAgentLogger.warn("UI2 decision notify failed: type=${failure.safeLogType()}")
            NotificationDelivery.FAILED
        }
    }

    private fun cancel(context: Context, decisionId: String) {
        context.getSystemService(NotificationManager::class.java)?.cancel(notificationIdFor(decisionId))
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.ui2_system_s02_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.ui2_system_s02_channel_desc)
            },
        )
    }

    /** 所有渲染面共用 P32 深链；conversationId 仍保留，供返回与对话内联定位。 */
    private fun decisionIntent(context: Context, notice: PendingDecisionNotice): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_DECISION)
            .putExtra(MainActivity.EXTRA_DECISION_ID, notice.decisionId)
            .putExtra(MainActivity.EXTRA_DECISION_TASK_ID, notice.taskId)
            .putExtra(MainActivity.EXTRA_DECISION_RUN_ID, notice.runId)
            .putExtra(MainActivity.EXTRA_CONVERSATION_ID, notice.conversationId.orEmpty())
            .apply {
                putExtra(EXTRA_DECISION_ID, notice.decisionId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }

    private fun notificationIdFor(decisionId: String): Int = 41_000 + (decisionId.hashCode() and 0x0FFF)

    private fun resolveText(context: Context, text: SurfaceText): String = when (text) {
        is SurfaceText.Literal -> text.value
        is SurfaceText.Resource -> context.getString(systemSurfaceStringRes(text.key), *text.args.asSurfaceFormatArgs())
    }
}

internal enum class NotificationDelivery { DELIVERED, NOTIFICATIONS_DISABLED, FAILED }

/**
 * D12 的实时状态入口：只读取系统通知开关与 AgentExecutionService 的真实前台租约。
 * 对话状态区可使用这个投影显示通知兜底提示。
 */
internal object SystemSurfaceFallbackSignal {
    fun current(context: Context): FallbackBarUi = NotificationFallbackProjection.project(
        notificationsEnabled = context.getSystemService(NotificationManager::class.java)
            ?.areNotificationsEnabled() ?: false,
        executionActive = AgentExecutionService.isExecutionActive(),
        s05Dismissed = AgentExecutionService.isS05Dismissed(),
    )
}
