/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.proactive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import ai.xiaole.app.R
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import ai.xiaole.app.ui.MainActivity

/** 主动联系的系统通知投递；不向 QQ 或其他平台发送。 */
internal object CompanionProactiveNotifier {
    private const val CHANNEL = "xiaole_companion_contact"
    private const val BRAND_COLOR = 0xFF4285F4.toInt()

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.companion_proactive_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.companion_proactive_channel_desc)
            }
        )
    }

    fun notify(context: Context, owner: MemoryOwnerKey, candidate: ProactiveCandidate): Boolean {
        ensureChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.areNotificationsEnabled()) return false
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            owner.value.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND_COLOR)
            .setContentTitle(context.getString(R.string.companion_proactive_title))
            .setContentText(candidate.text)
            .setStyle(Notification.BigTextStyle().bigText(candidate.text.take(600)))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        return runCatching {
            manager.notify(notificationId(owner, candidate), notification)
            true
        }.getOrDefault(false)
    }

    private fun notificationId(owner: MemoryOwnerKey, candidate: ProactiveCandidate): Int =
        (owner.value.hashCode() * 31 + candidate.kind.ordinal) and 0x7FFFFFFF
}

internal class CompanionProactiveService(
    private val repository: CompanionRelationshipRepository,
    private val engine: CompanionProactiveEngine,
    private val enabled: Boolean = true,
    private val policy: ProactivePolicy = ProactivePolicy(),
    private val inAppDelivery: Boolean = true,
    private val voiceDelivery: Boolean = false,
) {
    suspend fun plan(owner: MemoryOwnerKey, now: Long = System.currentTimeMillis()): ProactiveDecision {
        if (!enabled) return ProactiveDecision.Skip("disabled")
        return engine.nextCandidate(owner, now, policy)
    }

    suspend fun deliver(context: Context, owner: MemoryOwnerKey, now: Long = System.currentTimeMillis()): ProactiveDecision {
        val decision = plan(owner, now)
        if (decision is ProactiveDecision.Send) {
            val candidate = decision.candidate
            val notified = CompanionProactiveNotifier.notify(context, owner, candidate)
            val inApp = if (inAppDelivery) {
                runCatching { CompanionInAppDelivery.deliver(context, owner, candidate, now) }
                    .getOrDefault(false)
            } else {
                false
            }
            val voiced = if (voiceDelivery) {
                CompanionVoiceDelivery.speak(context, candidate.text)
            } else {
                false
            }
            if (notified || inApp || voiced) {
                engine.recordDelivered(owner, candidate, now)
            } else {
                return ProactiveDecision.Skip("delivery_unavailable")
            }
        }
        return decision
    }

    suspend fun recentLogs(owner: MemoryOwnerKey) = engine.recentLogs(owner)

    companion object {
        private suspend fun buildContext(context: Context, owner: MemoryOwnerKey): ProactiveContext {
            val database = ai.xiaole.app.data.db.XiaoleDatabase.get(context)
            val conversations = database.conversationDao().conversationIdentities()
            var selected: ai.xiaole.app.data.db.ConversationIdentity? = null
            for (candidate in conversations) {
                val roleplayJson = database.conversationDao().roleplayJson(candidate.id)
                if (ai.xiaole.app.agent.memory.core.MemoryOwners.forRoleplayJson(roleplayJson) == owner) {
                    if (selected == null || candidate.updatedAt > selected.updatedAt) {
                        selected = candidate
                    }
                }
            }
            val conversation = selected ?: return ProactiveContext()
            val messages = database.conversationDao().memoryMessages(conversation.id)
            val last = messages.lastOrNull() ?: return ProactiveContext()
            return ProactiveContext(
                lastUserMessage = last.content.take(500),
                lastUserMessageAt = conversation.updatedAt,
                lastMessageWasUser = last.type == "user",
            )
        }

        fun get(context: Context): CompanionProactiveService {
            val repository = CompanionRelationshipRepository.get(context)
            val settings = ai.xiaole.app.data.repository.companion.CompanionProactiveSettingsRepository
                .get(context).get()
            return CompanionProactiveService(
                repository = repository,
                engine = CompanionProactiveEngine(
                    lifeRepository = ai.xiaole.app.data.repository.companion.CompanionLifeRepository.get(context),
                    relationshipRepository = repository,
                    contextProvider = { owner ->
                        buildContext(context.applicationContext, owner)
                    },
                ),
                enabled = settings.enabled,
                inAppDelivery = settings.inAppDelivery,
                voiceDelivery = settings.voiceDelivery,
                policy = ProactivePolicy(
                    quietStartHour = settings.quietStartHour,
                    quietEndHour = settings.quietEndHour,
                    minIntervalMs = settings.minIntervalHours * 60L * 60_000L,
                    dailyBudget = settings.dailyBudget,
                ),
            )
        }
    }
}
