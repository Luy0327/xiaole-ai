/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.proactive

import android.content.Context
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import java.util.UUID

/** 主动联系的 App 内投递：把候选作为角色消息写进该 owner 的最近会话。 */
internal object CompanionInAppDelivery {
    suspend fun deliver(
        context: Context,
        owner: MemoryOwnerKey,
        candidate: ProactiveCandidate,
        now: Long = System.currentTimeMillis(),
    ): Boolean = deliver(XiaoleDatabase.get(context.applicationContext), owner, candidate, now)

    suspend fun deliver(
        database: XiaoleDatabase,
        owner: MemoryOwnerKey,
        candidate: ProactiveCandidate,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val conversations = database.conversationDao().conversationIdentities()
        var selected: ai.xiaole.app.data.db.ConversationIdentity? = null
        for (conversation in conversations) {
            val roleplayJson = database.conversationDao().roleplayJson(conversation.id)
            if (MemoryOwners.forRoleplayJson(roleplayJson) != owner) continue
            if (selected == null || conversation.updatedAt > selected.updatedAt) {
                selected = conversation
            }
        }
        val target = selected ?: return false
        val index = database.conversationDao().nextMessageIndex(target.id)
        database.conversationDao().insertMessages(
            listOf(
                ConversationMessageEntity(
                    id = "proactive-" + UUID.randomUUID(),
                    conversationId = target.id,
                    sortIndex = index,
                    type = "assistant",
                    content = candidate.text.take(600),
                ),
            ),
        )
        database.conversationDao().touchConversation(target.id, now)
        return true
    }
}

/** 主动联系的语音投递：只在用户显式开启时使用现有语音体系。 */
internal object CompanionVoiceDelivery {
    fun speak(context: Context, text: String): Boolean = runCatching {
        val intent = ai.xiaole.app.agent.companion.expression.CompanionExpression.ttsIntent(text)
        if (!intent.speak) return false
        val controller = ai.xiaole.app.agent.voice.tts.SpeechPlaybackController(
            context.applicationContext,
            kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate,
            ),
        )
        controller.speak("proactive-" + UUID.randomUUID(), intent.segments.joinToString("\n"))
        true
    }.getOrDefault(false)
}
