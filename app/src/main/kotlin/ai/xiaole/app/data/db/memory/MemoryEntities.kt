/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.db.memory

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

internal enum class MemorySourceType(val wire: String) {
    XIAOLE_CONVERSATION("xiaole_conversation"),
    XIAOBU_MEMORY("xiaobu_memory"),
    XIAOBU_ORDER("xiaobu_order"),
    XIAOBU_PLACE("xiaobu_place"),
    COMPANION_EVENT("companion_event"),
}

@Entity(
    tableName = "memory_sources",
    indices = [
        Index(value = ["owner_key", "source_type", "source_key", "content_hash"], unique = true),
        Index(value = ["conversation_id", "message_id"]),
        Index(value = ["owner_key", "occurred_at"]),
    ],
)
internal data class MemorySourceEntity(
    @PrimaryKey
    @ColumnInfo(name = "source_id") val sourceId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(name = "source_key") val sourceKey: String,
    @ColumnInfo(name = "conversation_id") val conversationId: String?,
    @ColumnInfo(name = "message_id") val messageId: String?,
    val speaker: String,
    val content: String,
    @ColumnInfo(name = "content_hash") val contentHash: String,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long?,
    @ColumnInfo(name = "captured_at") val capturedAt: Long,
    @ColumnInfo(name = "extracted_at") val extractedAt: Long? = null,
    @ColumnInfo(name = "superseded_at") val supersededAt: Long? = null,
    @ColumnInfo(name = "metadata_json") val metadataJson: String = "{}",
)

@Entity(tableName = "memory_forgotten_sources", primaryKeys = ["owner_key", "source_type", "source_key"])
internal data class ForgottenMemorySourceEntity(
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(name = "source_key") val sourceKey: String,
)

@Entity(tableName = "memory_source_sync_state", primaryKeys = ["owner_key", "source_type"])
internal data class MemorySourceSyncStateEntity(
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(defaultValue = "0") val enabled: Boolean = false,
    @ColumnInfo(name = "auto_accept", defaultValue = "0") val autoAccept: Boolean = false,
    @ColumnInfo(name = "cursor_json") val cursorJson: String? = null,
    @ColumnInfo(name = "last_sync_at") val lastSyncAt: Long? = null,
    val status: String = "idle",
    @ColumnInfo(name = "error_code") val errorCode: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "memory_atoms",
    indices = [
        Index(value = ["owner_key", "state"]),
        Index(value = ["owner_key", "fact_key"]),
        Index(value = ["owner_key", "active_single_key"], unique = true),
        Index(value = ["owner_key", "pinned", "importance"]),
    ],
)
internal data class MemoryAtomEntity(
    @PrimaryKey
    @ColumnInfo(name = "atom_id") val atomId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    val namespace: String = "personal",
    val subject: String,
    val predicate: String,
    @ColumnInfo(name = "object_text") val objectText: String,
    val representation: String,
    @ColumnInfo(name = "qualifiers_json") val qualifiersJson: String = "{}",
    val polarity: String = "positive",
    val retention: String = "durable",
    val confidence: Double,
    val importance: Int,
    val state: String,
    val revision: Int,
    @ColumnInfo(name = "single_value") val singleValue: Boolean,
    @ColumnInfo(name = "fact_key") val factKey: String?,
    @ColumnInfo(name = "active_single_key") val activeSingleKey: String?,
    @ColumnInfo(name = "valid_from") val validFrom: Long?,
    @ColumnInfo(name = "valid_to") val validTo: Long?,
    val pinned: Boolean,
    @ColumnInfo(name = "search_text") val searchText: String,
    @ColumnInfo(name = "last_recalled_at") val lastRecalledAt: Long? = null,
    @ColumnInfo(name = "recall_count") val recallCount: Int = 0,
    @ColumnInfo(name = "memory_kind", defaultValue = "'fact'") val memoryKind: String = "fact",
    @ColumnInfo(name = "dimension", defaultValue = "''") val dimension: String = "",
    @ColumnInfo(name = "canonical_key", defaultValue = "''") val canonicalKey: String = "",
    @ColumnInfo(name = "salience", defaultValue = "0.5") val salience: Double = 0.5,
    @ColumnInfo(name = "sensitivity", defaultValue = "'private'") val sensitivity: String = "private",
    @ColumnInfo(name = "durability", defaultValue = "'normal'") val durability: String = "normal",
    @ColumnInfo(name = "reinforcement_score", defaultValue = "0") val reinforcementScore: Double = 0.0,
    @ColumnInfo(name = "injection_count", defaultValue = "0") val injectionCount: Int = 0,
    @ColumnInfo(name = "last_injected_at") val lastInjectedAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "memory_people",
    indices = [
        Index(value = ["owner_key", "user_id"], unique = true),
        Index(value = ["owner_key", "weight"]),
    ],
)
internal data class MemoryPersonEntity(
    @PrimaryKey
    @ColumnInfo(name = "person_id") val personId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "user_id") val userId: String = "local",
    @ColumnInfo(name = "display_name") val displayName: String = "",
    @ColumnInfo(name = "address_name") val addressName: String = "",
    @ColumnInfo(name = "relation_label") val relationLabel: String = "",
    val note: String = "",
    @ColumnInfo(name = "weight", defaultValue = "0") val weight: Int = 0,
    @ColumnInfo(name = "weight_band", defaultValue = "'stranger'") val weightBand: String = "stranger",
    @ColumnInfo(name = "weight_source", defaultValue = "'auto'") val weightSource: String = "auto",
    @ColumnInfo(name = "weight_base", defaultValue = "0") val weightBase: Double = 0.0,
    @ColumnInfo(name = "weight_correction", defaultValue = "0") val weightCorrection: Int = 0,
    @ColumnInfo(name = "weight_components_json", defaultValue = "'{}'") val weightComponentsJson: String = "{}",
    @ColumnInfo(name = "metadata_json", defaultValue = "'{}'") val metadataJson: String = "{}",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "memory_summaries",
    indices = [
        Index(value = ["owner_key", "conversation_id", "window_end"]),
        Index(value = ["owner_key", "state"]),
    ],
)
internal data class MemorySummaryEntity(
    @PrimaryKey
    @ColumnInfo(name = "summary_id") val summaryId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "conversation_id") val conversationId: String,
    @ColumnInfo(name = "window_start") val windowStart: Long,
    @ColumnInfo(name = "window_end") val windowEnd: Long,
    @ColumnInfo(name = "state", defaultValue = "'pending'") val state: String = "pending",
    @ColumnInfo(name = "content", defaultValue = "''") val content: String = "",
    @ColumnInfo(name = "assertions_json", defaultValue = "'[]'") val assertionsJson: String = "[]",
    @ColumnInfo(name = "model", defaultValue = "''") val model: String = "",
    @ColumnInfo(name = "error_code", defaultValue = "''") val errorCode: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "memory_atom_revisions",
    primaryKeys = ["atom_id", "revision"],
)
internal data class MemoryAtomRevisionEntity(
    @ColumnInfo(name = "atom_id") val atomId: String,
    val revision: Int,
    val state: String,
    @ColumnInfo(name = "record_json") val recordJson: String,
    @ColumnInfo(name = "source_json") val sourceJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "memory_atom_evidence",
    primaryKeys = ["atom_id", "revision", "source_id", "span_start", "span_end"],
    indices = [Index(value = ["source_id"])],
)
internal data class MemoryAtomEvidenceEntity(
    @ColumnInfo(name = "atom_id") val atomId: String,
    val revision: Int,
    @ColumnInfo(name = "source_id") val sourceId: String,
    @ColumnInfo(name = "span_start") val spanStart: Int,
    @ColumnInfo(name = "span_end") val spanEnd: Int,
    @ColumnInfo(name = "span_hash") val spanHash: String,
    val speaker: String,
)

@Entity(
    tableName = "memory_proposals",
    indices = [Index(value = ["owner_key", "state"])],
)
internal data class MemoryProposalEntity(
    @PrimaryKey
    @ColumnInfo(name = "proposal_id") val proposalId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "source_id") val sourceId: String?,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    val confidence: Double,
    val state: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "memory_operations")
internal data class MemoryOperationEntity(
    @PrimaryKey
    @ColumnInfo(name = "operation_id") val operationId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "payload_hash") val payloadHash: String,
    val state: String,
    @ColumnInfo(name = "result_json") val resultJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "memory_changes",
    indices = [Index(value = ["owner_key", "sequence"])],
)
internal data class MemoryChangeEntity(
    @PrimaryKey(autoGenerate = true)
    val sequence: Long = 0,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "atom_id") val atomId: String,
    val revision: Int,
    val kind: String,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
)

internal data class MemoryFtsMatch(
    @ColumnInfo(name = "atom_id") val atomId: String,
    val info: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MemoryFtsMatch) return false
        return atomId == other.atomId && info.contentEquals(other.info)
    }

    override fun hashCode(): Int = 31 * atomId.hashCode() + info.contentHashCode()
}

/** 每轮结构化记忆注入的轻量日志，用于解释“她为什么提起这件事”。 */
@Entity(
    tableName = "memory_injection_log",
    indices = [
        Index(value = ["owner_key", "injected_at"]),
        Index(value = ["atom_id"]),
    ],
)
internal data class MemoryInjectionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "conversation_id") val conversationId: String,
    @ColumnInfo(name = "atom_id") val atomId: String,
    val revision: Int,
    val kind: String,
    val query: String,
    val score: Double,
    @ColumnInfo(name = "injected_at") val injectedAt: Long,
)
