/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.assertions

import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.AgentMemoryRepository
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import ai.xiaole.app.data.repository.memory.MemoryMaintenanceRepository
import android.content.Context
import android.os.Build
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal object MemorySummaryAutomation {
    private const val PREFS = "memory_summary_automation"
    private const val LAST_DAY = "last_day"
    private const val MAX_CONVERSATIONS = 4

    fun launchDaily(context: Context) {
        // Robolectric 测试会反复删除并重建数据库；后台整理写库会与前台事务抢占锁。
        if (Build.FINGERPRINT == "robolectric") return
        val appContext = context.applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            runCatching { runDaily(appContext) }.onFailure { failure ->
                AndroidAgentLogger.warnThrottled("memory_summary_daily_failed") {
                    "Daily memory summary failed: type=${failure.safeLogType()}"
                }
            }
        }
    }

    internal suspend fun runDaily(context: Context, today: LocalDate = LocalDate.now()) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastDay = prefs.getString(LAST_DAY, null)
        if (!shouldRun(today.toString(), lastDay)) return
        if (!AgentMemoryRepository.isEnabled()) return
        val model = RuntimeConfigRepository.currentRuntimeConfig()?.model.orEmpty()
        if (model.isBlank()) return
        prefs.edit().putString(LAST_DAY, today.toString()).apply()
        val database = XiaoleDatabase.get(context)
        val conversations = database.conversationDao()
            .conversationIdentities()
            .sortedByDescending { it.updatedAt }
            .take(MAX_CONVERSATIONS)
        val summaries = MemorySummaryService.get(context)
        for (conversation in conversations) {
            val roleplayJson = database.conversationDao().roleplayJson(conversation.id)
            val owner = MemoryOwners.forRoleplayJson(roleplayJson)
            runCatching { summaries.summarizeConversation(owner, conversation.id, model) }
                .onFailure { failure ->
                    AndroidAgentLogger.warnThrottled("memory_summary_conversation_failed") {
                        "Memory summary failed: type=${failure.safeLogType()}"
                    }
                }
            runCatching { MemoryMaintenanceRepository.get(context).decay(owner) }
                .onFailure { failure ->
                    AndroidAgentLogger.warnThrottled("memory_maintenance_failed") {
                        "Memory decay failed: type=${failure.safeLogType()}"
                    }
                }
        }
    }

    internal fun shouldRun(today: String, lastDay: String?): Boolean = lastDay != today
}
