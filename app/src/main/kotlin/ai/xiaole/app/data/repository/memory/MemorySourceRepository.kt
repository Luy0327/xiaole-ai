/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.agent.memory.core.MemorySensitiveContent
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemorySourceEntity
import android.content.Context
import androidx.room.withTransaction
import java.security.MessageDigest

/**
 * 按会话增量扫描 conversation_messages，把用户/助手正文变成可追溯来源。
 * 编辑会追加新来源并 supersede 旧来源，不原地改正文。
 */
internal class MemorySourceRepository(
    private val database: XiaoleDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun ownerForConversation(conversationId: String): MemoryOwnerKey? =
        database.conversationDao().roleplayJson(conversationId)
            ?.let(MemoryOwners::forRoleplayJson)

    suspend fun captureConversation(conversationId: String): Int {
        val roleplayJson = database.conversationDao().roleplayJson(conversationId) ?: return 0
        val owner = MemoryOwners.forRoleplayJson(roleplayJson)
        val messages = database.conversationDao().memoryMessages(conversationId)
        if (messages.isEmpty()) return 0
        val existing = database.memoryDao()
            .sourcesForConversation(conversationId)
            .groupBy { it.messageId }
        var added = 0
        database.withTransaction {
            for (message in messages) {
                val content = message.content
                if (content.isBlank() || MemorySensitiveContent.contains(content)) continue
                val hash = sha256(content)
                val ownerKey = MemoryOwners.storageKey(owner)
                val candidates = existing[message.id].orEmpty().filter { it.ownerKey == ownerKey }
                val active = candidates.firstOrNull { it.supersededAt == null }
                if (active?.contentHash == hash) continue
                val now = clock()
                if (active != null) {
                    database.memoryDao().supersedeSources(ownerKey, conversationId, message.id, now)
                }
                val existingSameContent = candidates.firstOrNull { it.contentHash == hash }
                if (existingSameContent != null) {
                    database.memoryDao().reactivateSource(existingSameContent.sourceId)
                    added++
                    continue
                }
                val source = MemorySourceEntity(
                    sourceId = sourceId(owner, conversationId, message.id, hash),
                    ownerKey = ownerKey,
                    conversationId = conversationId,
                    messageId = message.id,
                    speaker = message.type,
                    content = content,
                    contentHash = hash,
                    occurredAt = now,
                )
                val rowId = database.memoryDao().insertSourceIgnore(source)
                if (rowId != -1L) {
                    added++
                } else {
                    database.memoryDao().reactivateSource(source.sourceId)
                    added++
                }
            }
        }
        return added
    }

    suspend fun captureMessage(conversationId: String, messageId: String): String? {
        val roleplayJson = database.conversationDao().roleplayJson(conversationId) ?: return null
        val owner = MemoryOwners.forRoleplayJson(roleplayJson)
        val message = database.conversationDao().memoryMessages(conversationId)
            .firstOrNull { it.id == messageId } ?: return null
        if (message.content.isBlank() || MemorySensitiveContent.contains(message.content)) return null
        val hash = sha256(message.content)
        val ownerKey = MemoryOwners.storageKey(owner)
        val now = clock()
        val active = database.memoryDao().activeSourcesForMessage(ownerKey, conversationId, messageId)
        active.firstOrNull { it.contentHash == hash }?.let { return it.sourceId }
        if (active.isNotEmpty()) {
            database.memoryDao().supersedeSources(ownerKey, conversationId, messageId, now)
        }
        val source = MemorySourceEntity(
            sourceId = sourceId(owner, conversationId, messageId, hash),
            ownerKey = ownerKey,
            conversationId = conversationId,
            messageId = messageId,
            speaker = message.type,
            content = message.content,
            contentHash = hash,
            occurredAt = now,
        )
        val rowId = database.memoryDao().insertSourceIgnore(source)
        if (rowId == -1L) {
            database.memoryDao().reactivateSource(source.sourceId)
        }
        return source.sourceId
    }

    suspend fun captureLatestUserMessage(conversationId: String): String? {
        val latest = database.conversationDao().latestMemoryUserMessage(conversationId) ?: return null
        return captureMessage(conversationId, latest.id)
    }

    suspend fun readSource(owner: MemoryOwnerKey, sourceId: String): MemorySourceEntity? {
        val source = database.memoryDao().source(sourceId) ?: return null
        return source.takeIf { it.ownerKey == MemoryOwners.storageKey(owner) }
    }

    suspend fun sourceIds(owner: MemoryOwnerKey, messageIds: List<String>): List<String> {
        if (messageIds.isEmpty()) return emptyList()
        return database.memoryDao()
            .sourceIdsForMessages(MemoryOwners.storageKey(owner), messageIds)
    }

    companion object {
        fun get(context: Context): MemorySourceRepository =
            MemorySourceRepository(XiaoleDatabase.get(context.applicationContext))

        internal fun sourceId(
            owner: MemoryOwnerKey,
            conversationId: String,
            messageId: String,
            contentHash: String,
        ): String = "src-" + sha256("${owner.value}\u0000$conversationId\u0000$messageId\u0000$contentHash")

        internal fun sha256(value: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
