package ai.xiaole.app.data.repository.memory

import android.content.Context
import android.util.Log
import ai.xiaole.app.agent.memory.core.MemoryEvidence
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.db.XiaoleDatabase

internal class CompanionMemoryEventRepository(
    private val memory: MemoryRepository,
    private val sources: MemorySourceRepository,
    private val eventAllowed: suspend (MemoryOwnerKey, String) -> Boolean = { _, _ -> true },
) {
    suspend fun record(
        owner: MemoryOwnerKey,
        eventId: String,
        eventType: String,
        content: String,
        occurredAt: Long,
        importance: Int = 30,
    ): MemoryWriteResult? {
        if (!eventAllowed(owner, eventType)) return null
        if (eventId.isBlank() || eventId.length > MAX_OPERATION_KEY_CHARS - OPERATION_KEY_PREFIX.length) {
            return null
        }
        val normalizedContent = content.trim()
        val sourceId = sources.captureCompanionEvent(owner, eventId, eventType, normalizedContent, occurredAt)
            ?: return null

        return memory.write(
            MemoryWriteRequest(
                owner = owner,
                subject = "character",
                predicate = eventType,
                objectText = normalizedContent,
                representation = normalizedContent,
                confidence = 1.0,
                importance = importance.coerceIn(0, 100),
                operationKey = OPERATION_KEY_PREFIX + eventId,
                sourceIds = listOf(sourceId),
                memoryKind = "experience",
                dimension = eventType,
                evidence = listOf(MemoryEvidence(sourceId, 0, normalizedContent.length)),
            ),
        )
    }

    companion object {
        private const val OPERATION_KEY_PREFIX = "companion-event:"
        private const val MAX_OPERATION_KEY_CHARS = 512
        private const val TAG = "CompanionMemoryEventRepository"

        /** 不写任何记忆的索引器，用作领域仓库的 fail-closed 默认值。 */
        internal val NO_INDEXING: suspend (MemoryOwnerKey, String, String, String, Long, Int) -> Unit =
            { _, _, _, _, _, _ -> }

        fun get(context: Context): CompanionMemoryEventRepository {
            val app = context.applicationContext
            val policy = CompanionMemoryPolicyRepository(app)
            return fromDatabase(XiaoleDatabase.get(app), policy::allows)
        }

        internal fun fromDatabase(
            database: XiaoleDatabase,
            eventAllowed: suspend (MemoryOwnerKey, String) -> Boolean = { _, _ -> true },
        ): CompanionMemoryEventRepository {
            val sources = MemorySourceRepository(database)
            return CompanionMemoryEventRepository(MemoryRepository(database, sources), sources, eventAllowed)
        }

        internal fun indexer(
            database: XiaoleDatabase,
            eventAllowed: suspend (MemoryOwnerKey, String) -> Boolean = { _, _ -> true },
        ): suspend (MemoryOwnerKey, String, String, String, Long, Int) -> Unit {
            val repository = fromDatabase(database, eventAllowed)
            return { owner, eventId, eventType, content, occurredAt, importance ->
                when (val result = repository.record(owner, eventId, eventType, content, occurredAt, importance)) {
                    null -> Log.d(TAG, "Companion event not indexed (type=${eventType.take(48)}): disallowed, not consented, or invalid")
                    is MemoryWriteResult.Rejected -> Log.w(TAG, "Companion event memory write rejected (${result.code})")
                    else -> Unit
                }
            }
        }
    }
}
