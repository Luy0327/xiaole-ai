/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.life

import android.content.Context
import android.os.Build
import ai.xiaole.app.agent.companion.proactive.CompanionProactiveService
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository
import ai.xiaole.app.data.repository.companion.CompanionProactiveSettingsRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * App 启动时最多每天一次的角色生活整理与主动联系尝试。
 *
 * 日记需要 Provider；主动联系不需要，只受本地闸门限制。两者都按最近会话
 * 解析角色 owner，且只处理角色会话，不改动默认助手的普通聊天。
 */
internal object CompanionLifeAutomation {
    private const val PREFS = "companion_life_automation"
    private const val LAST_JOURNAL_DAY = "last_journal_day"
    private const val MAX_JOURNAL_ROLES = 2
    private const val RECENT_MESSAGE_LIMIT = 6

    fun launchDaily(context: Context) {
        // Robolectric 测试会删除并重建数据库；后台写库会与前台事务抢锁。
        if (Build.FINGERPRINT == "robolectric") return
        val appContext = context.applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            runCatching { runDaily(appContext) }.onFailure { failure ->
                AndroidAgentLogger.warnThrottled("companion_life_daily_failed") {
                    "Daily companion life failed: type=${failure.safeLogType()}"
                }
            }
        }
    }

    internal suspend fun runDaily(context: Context, now: Long = System.currentTimeMillis()) {
        val database = XiaoleDatabase.get(context)
        val conversations = database.conversationDao()
            .conversationIdentities()
            .sortedByDescending { it.updatedAt }

        deliverOneProactive(context, database, conversations, now)
        writeDailyJournals(context, database, conversations, now)
    }

    /** 周期闹钟触发：只按最近会话尝试一次主动联系，不做日记整理。 */
    internal suspend fun deliverProactiveOnce(context: Context, now: Long = System.currentTimeMillis()) {
        val database = XiaoleDatabase.get(context)
        val conversations = database.conversationDao()
            .conversationIdentities()
            .sortedByDescending { it.updatedAt }
        deliverOneProactive(context, database, conversations, now)
    }

    private suspend fun deliverOneProactive(
        context: Context,
        database: XiaoleDatabase,
        conversations: List<ai.xiaole.app.data.db.ConversationIdentity>,
        now: Long,
    ) {
        val settings = CompanionProactiveSettingsRepository.get(context).get()
        if (!settings.enabled) return
        val latest = conversations.firstOrNull() ?: return
        val owner = ownerFor(database, latest.id)
        runCatching {
            CompanionProactiveService.get(context).deliver(context, owner, now)
        }.onFailure { failure ->
            AndroidAgentLogger.warnThrottled("companion_proactive_daily_failed") {
                "Proactive contact failed: type=${failure.safeLogType()}"
            }
        }
    }

    private suspend fun writeDailyJournals(
        context: Context,
        database: XiaoleDatabase,
        conversations: List<ai.xiaole.app.data.db.ConversationIdentity>,
        now: Long,
    ) {
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault()).toString()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(LAST_JOURNAL_DAY, null) == today) return
        val model = RuntimeConfigRepository.currentRuntimeConfig()?.model.orEmpty()
        if (model.isBlank()) return

        val journalService = CompanionJournalService.get(context)
        val lifeRepository = CompanionLifeRepository.get(context)
        val roleOwners = mutableListOf<MemoryOwnerKey>()
        for (conversation in conversations) {
            val owner = ownerFor(database, conversation.id)
            if (owner != MemoryOwnerKey.Assistant && owner !in roleOwners) {
                roleOwners.add(owner)
            }
            if (roleOwners.size >= MAX_JOURNAL_ROLES) break
        }
        prefs.edit().putString(LAST_JOURNAL_DAY, today).apply()
        if (roleOwners.isEmpty()) return

        val lifeService = CompanionLifeService(lifeRepository)
        for (owner in roleOwners) {
            runCatching {
                val snapshot = lifeService.ensureToday(owner, now)
                val recent = recentConversationText(database, conversations, owner)
                journalService.writeJournal(owner, snapshot, recent)
            }.onFailure { failure ->
                AndroidAgentLogger.warnThrottled("companion_journal_daily_failed") {
                    "Daily journal failed: type=${failure.safeLogType()}"
                }
            }
        }
    }

    private suspend fun recentConversationText(
        database: XiaoleDatabase,
        conversations: List<ai.xiaole.app.data.db.ConversationIdentity>,
        owner: MemoryOwnerKey,
    ): String {
        val conversationId = conversations.firstOrNull { ownerFor(database, it.id) == owner }?.id
            ?: return ""
        val messages = database.conversationDao().memoryMessages(conversationId)
            .takeLast(RECENT_MESSAGE_LIMIT)
        return messages.joinToString("\n") { message ->
            val speaker = if (message.type == "user") "用户" else "角色"
            "$speaker：${message.content.take(200)}"
        }
    }

    private suspend fun ownerFor(database: XiaoleDatabase, conversationId: String): MemoryOwnerKey =
        MemoryOwners.forRoleplayJson(database.conversationDao().roleplayJson(conversationId))
}
