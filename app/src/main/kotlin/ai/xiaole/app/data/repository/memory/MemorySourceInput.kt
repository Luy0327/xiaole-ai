package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.data.db.memory.MemorySourceSyncStateEntity

internal data class MemorySourceInput(
    val sourceKey: String,
    val content: String,
    val occurredAt: Long?,
)

internal data class MemorySourcePage(
    val records: List<MemorySourceInput>,
    val nextCursor: String?,
)

internal data class MemorySourcePageCommit(val state: MemorySourceSyncStateEntity, val added: Int)
