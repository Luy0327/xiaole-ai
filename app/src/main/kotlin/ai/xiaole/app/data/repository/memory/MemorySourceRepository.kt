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
import ai.xiaole.app.data.db.memory.MemorySourceType
import ai.xiaole.app.data.db.memory.MemorySourceSyncStateEntity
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
    suspend fun ingestPage(
        expected: MemorySourceSyncStateEntity,
        page: MemorySourcePage,
    ): MemorySourcePageCommit? {
        require(expected.sourceType != MemorySourceType.XIAOLE_CONVERSATION.wire)
        require(page.records.size <= 50 && (page.nextCursor?.length ?: 0) <= 2_048)
        require(page.records.sumOf { it.content.toByteArray(Charsets.UTF_8).size.toLong() } <= 240 * 1024)
        require(page.records.all { it.sourceKey.isNotBlank() && it.sourceKey.length <= 256 })
        val dao = database.memoryDao()
        return database.withTransaction {
            if (!expected.enabled || dao.sourceSyncState(expected.ownerKey, expected.sourceType) != expected) {
                return@withTransaction null
            }
            var added = 0
            val now = clock()
            for (record in page.records) {
                val content = record.content.trim()
                if (content.isBlank() || content.length > 4_000 || MemorySensitiveContent.contains(content)) continue
                val key = sha256(record.sourceKey)
                if (dao.isSourceForgotten(expected.ownerKey, expected.sourceType, key)) continue
                val hash = sha256(content)
                val versions = dao.sourcesByIdentity(expected.ownerKey, expected.sourceType, key)
                if (versions.any { it.supersededAt == null && it.contentHash == hash }) continue
                dao.supersedeExternalSources(expected.ownerKey, expected.sourceType, key, now)
                val existing = versions.firstOrNull { it.contentHash == hash }
                if (existing != null) {
                    dao.reactivateSource(existing.sourceId)
                } else {
                    dao.insertSource(
                        MemorySourceEntity(
                            sourceId = "src-" + sha256("${expected.ownerKey}\u0000${expected.sourceType}\u0000$key\u0000$hash"),
                            ownerKey = expected.ownerKey,
                            sourceType = expected.sourceType,
                            sourceKey = key,
                            conversationId = null,
                            messageId = null,
                            speaker = "external",
                            content = content,
                            contentHash = hash,
                            occurredAt = record.occurredAt,
                            capturedAt = now,
                        ),
                    )
                }
                added++
            }
            val next = expected.copy(cursorJson = page.nextCursor, updatedAt = maxOf(now, expected.updatedAt + 1))
            dao.upsertSourceSyncState(next)
            MemorySourcePageCommit(next, added)
        }
    }

    suspend fun captureCompanionEvent(
        owner: MemoryOwnerKey,
        eventId: String,
        eventType: String,
        content: String,
        occurredAt: Long,
    ): String? {
        val ownerKey = MemoryOwners.storageKey(owner)
        if (ownerKey != MemoryOwnerKey.Assistant.value && !ownerKey.startsWith("character:")) return null
        if (ownerKey.startsWith("character:") && ownerKey.removePrefix("character:").isBlank()) return null
        if (eventId.isBlank() || eventType !in COMPANION_EVENT_TYPES) {
            return null
        }
        val normalizedContent = content.trim()
        if (
            normalizedContent.isBlank() ||
            normalizedContent.length > MAX_COMPANION_EVENT_CONTENT_LENGTH ||
            MemorySensitiveContent.contains(normalizedContent) ||
            containsDisallowedCompanionEventPayload(normalizedContent)
        ) {
            return null
        }

        val sourceType = MemorySourceType.COMPANION_EVENT.wire
        val sourceKey = sha256(eventId)
        val sourceId = "src-" + sha256("$ownerKey\u0000$sourceType\u0000$sourceKey")
        val contentHash = sha256(normalizedContent)
        val metadataJson = """{"event_type":"$eventType"}"""
        val dao = database.memoryDao()

        return database.withTransaction {
            if (dao.isSourceForgotten(ownerKey, sourceType, sourceKey)) return@withTransaction null

            val existingSources = dao.sourcesByIdentity(ownerKey, sourceType, sourceKey)
            if (existingSources.isNotEmpty()) {
                val existing = existingSources.singleOrNull() ?: return@withTransaction null
                val isIdentical =
                    existing.sourceId == sourceId &&
                        existing.speaker == COMPANION_EVENT_SPEAKER &&
                        existing.content == normalizedContent &&
                        existing.contentHash == contentHash &&
                        existing.occurredAt == occurredAt &&
                        existing.metadataJson == metadataJson
                return@withTransaction existing.sourceId.takeIf { isIdentical && existing.supersededAt == null }
            }

            dao.insertSource(
                MemorySourceEntity(
                    sourceId = sourceId,
                    ownerKey = ownerKey,
                    sourceType = sourceType,
                    sourceKey = sourceKey,
                    conversationId = null,
                    messageId = null,
                    speaker = COMPANION_EVENT_SPEAKER,
                    content = normalizedContent,
                    contentHash = contentHash,
                    occurredAt = occurredAt,
                    capturedAt = clock(),
                    metadataJson = metadataJson,
                ),
            )
            sourceId
        }
    }

    suspend fun recentCompanionEvents(owner: MemoryOwnerKey, limit: Int = 100): List<MemorySourceEntity> {
        if (owner.value.isBlank()) return emptyList()
        return database.memoryDao().recentCompanionEvents(owner.value, limit.coerceIn(1, 500))
    }

    suspend fun companionEvents(owner: MemoryOwnerKey): List<MemorySourceEntity> =
        if (owner.value.isBlank()) emptyList() else database.memoryDao().companionEvents(owner.value)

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
                    sourceType = MemorySourceType.XIAOLE_CONVERSATION.wire,
                    sourceKey = conversationSourceKey(conversationId, message.id),
                    conversationId = conversationId,
                    messageId = message.id,
                    speaker = message.type,
                    content = content,
                    contentHash = hash,
                    occurredAt = now,
                    capturedAt = now,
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
            sourceType = MemorySourceType.XIAOLE_CONVERSATION.wire,
            sourceKey = conversationSourceKey(conversationId, message.id),
            conversationId = conversationId,
            messageId = messageId,
            speaker = message.type,
            content = message.content,
            contentHash = hash,
            occurredAt = now,
            capturedAt = now,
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
        private const val MAX_COMPANION_EVENT_CONTENT_LENGTH = 4_000
        private const val COMPANION_EVENT_SPEAKER = "companion_event"
        private val COMPANION_EVENT_DISALLOWED_PAYLOAD_PATTERNS = listOf(
            Regex(
                """(?is)(?:\{\s*(?:["'][^"']+["']\s*:|[A-Za-z_][\w-]*\s*:|\})|\[\s*(?:\]|["']|\{|\[|-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?\s*(?:,|\])|(?:true|false|null)\s*(?:,|\])))""",
            ),
            Regex(
                """(?i)\b(?:exact|precise|specific)[\s_-]*(?:location|address)\b|\b(?:latitude|longitude|coordinates?|gps)\b|(?:精确位置|详细位置|当前位置|地址|门牌号|经纬度|坐标)""",
            ),
            Regex(
                """(?i)(?<![0-9.])[+-]?\d{1,3}\.\d{3,}\s*[,，]\s*[+-]?\d{1,3}\.\d{3,}(?![0-9.])""",
            ),
            Regex(
                """(?i)\b\d{1,6}\s+(?:[\w.'-]+\s+){0,5}(?:street|st\.?|avenue|ave\.?|road|rd\.?|boulevard|blvd\.?|lane|ln\.?|drive|dr\.?|court|ct\.?|way|highway|hwy\.?)\b|[\u4e00-\u9fff]{2,}(?:省|市|区|县|镇|乡|街道|路|街|巷|弄)[\u4e00-\u9fff0-9A-Za-z -]{0,24}\d{1,6}(?:号|栋|幢|单元|室)?""",
            ),
            Regex(
                """(?i)["']?(?:latitude|longitude|lat|lon|gps|coordinates?|location|address|device[_ -]?(?:id|name|model|serial)|android[_ -]?id|imei|battery[_ -]?(?:percent|level)|sensor[_ -]?data|health[_ -]?(?:data|payload)|heart[_ -]?rate(?:[_ -]?bpm)?|blood[_ -]?(?:pressure|glucose|oxygen)|spo2|body[_ -]?temperature|screen(?:shot)?|window[_ -]?(?:title|text)|notification[_ -]?(?:title|body)|clipboard|image(?:[_ -]?(?:uri|url|bytes|data|base64|payload))?|audio(?:[_ -]?(?:uri|url|bytes|data|base64|payload|transcript))?|精确位置|详细位置|当前位置|地址|门牌号|经纬度|坐标|心率|血压|血糖|血氧|体温)["']?\s*:\s*""",
            ),
            Regex("""(?i)data:(?:image|audio|video)/[a-z0-9.+-]+"""),
            Regex("""(?i)\bbase64\s*[:=]"""),
        )
        private val COMPANION_EVENT_TYPES = setOf(
            "plan_completed",
            "journal",
            "diary",
            "dream",
            "anniversary",
            "relationship_change",
            "together",
            "game",
            "milestone",
            "creative_progress",
            "creative_project_created",
            "creative_milestone",
            "memory_correction",
        )

        private fun containsDisallowedCompanionEventPayload(content: String): Boolean =
            COMPANION_EVENT_DISALLOWED_PAYLOAD_PATTERNS.any { it.containsMatchIn(content) }

        private fun conversationSourceKey(conversationId: String, messageId: String): String =
            "${conversationId.toByteArray(Charsets.UTF_8).size}:$conversationId$messageId"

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
