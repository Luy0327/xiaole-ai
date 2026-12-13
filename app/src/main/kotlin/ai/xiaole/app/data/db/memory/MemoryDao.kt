/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.db.memory

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert

@Dao
internal interface MemoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSource(source: MemorySourceEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSourceIgnore(source: MemorySourceEntity): Long

    @Query("SELECT * FROM memory_sources WHERE source_id = :sourceId")
    suspend fun source(sourceId: String): MemorySourceEntity?

    @Query("SELECT * FROM memory_sources WHERE source_id IN (:sourceIds)")
    suspend fun sourcesByIds(sourceIds: List<String>): List<MemorySourceEntity>

    @Query("SELECT * FROM memory_sources WHERE owner_key = :ownerKey AND source_type = :sourceType AND source_key = :sourceKey")
    suspend fun sourcesByIdentity(ownerKey: String, sourceType: String, sourceKey: String): List<MemorySourceEntity>

    @Query("SELECT * FROM memory_sources WHERE owner_key = :ownerKey AND source_type = :sourceType AND superseded_at IS NULL ORDER BY captured_at DESC, source_id LIMIT :limit")
    suspend fun recentExternalSources(ownerKey: String, sourceType: String, limit: Int): List<MemorySourceEntity>

    @Query("SELECT * FROM memory_sources WHERE owner_key = :ownerKey AND source_type = 'companion_event' AND superseded_at IS NULL ORDER BY occurred_at DESC, captured_at DESC LIMIT :limit")
    suspend fun recentCompanionEvents(ownerKey: String, limit: Int): List<MemorySourceEntity>

    @Query("SELECT * FROM memory_sources WHERE owner_key = :ownerKey AND source_type = 'companion_event' AND superseded_at IS NULL")
    suspend fun companionEvents(ownerKey: String): List<MemorySourceEntity>

    @Query("SELECT * FROM memory_sources WHERE owner_key = :ownerKey AND source_type = :sourceType AND superseded_at IS NULL AND extracted_at IS NULL ORDER BY captured_at, source_id LIMIT :limit")
    suspend fun pendingExternalSources(ownerKey: String, sourceType: String, limit: Int): List<MemorySourceEntity>

    @Query("UPDATE memory_sources SET extracted_at = :at WHERE source_id IN (:ids) AND superseded_at IS NULL")
    suspend fun markSourcesExtracted(ids: List<String>, at: Long)

    @Query("SELECT * FROM memory_sources WHERE owner_key = :ownerKey AND source_type = :sourceType LIMIT :limit")
    suspend fun externalSourcesForRemoval(ownerKey: String, sourceType: String, limit: Int): List<MemorySourceEntity>

    @Query("UPDATE memory_sources SET superseded_at = :at WHERE owner_key = :ownerKey AND source_type = :sourceType AND source_key = :sourceKey AND superseded_at IS NULL")
    suspend fun supersedeExternalSources(ownerKey: String, sourceType: String, sourceKey: String, at: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM memory_forgotten_sources WHERE owner_key = :ownerKey AND source_type = :sourceType AND source_key = :sourceKey)")
    suspend fun isSourceForgotten(ownerKey: String, sourceType: String, sourceKey: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun rememberForgottenSources(rows: List<ForgottenMemorySourceEntity>)

    @Query("SELECT * FROM memory_source_sync_state WHERE owner_key = :ownerKey AND source_type = :sourceType")
    suspend fun sourceSyncState(ownerKey: String, sourceType: String): MemorySourceSyncStateEntity?

    @Upsert
    suspend fun upsertSourceSyncState(state: MemorySourceSyncStateEntity)

    @Query(
        "SELECT * FROM memory_sources WHERE owner_key = :ownerKey AND conversation_id = :conversationId " +
            "AND source_type = 'xiaole_conversation' AND message_id = :messageId AND superseded_at IS NULL"
    )
    suspend fun activeSourcesForMessage(ownerKey: String, conversationId: String, messageId: String): List<MemorySourceEntity>

    @Query("SELECT * FROM memory_sources WHERE source_type = 'xiaole_conversation' AND conversation_id = :conversationId ORDER BY occurred_at ASC")
    suspend fun sourcesForConversation(conversationId: String): List<MemorySourceEntity>

    @Query(
        "SELECT s.* FROM memory_sources s WHERE s.source_type = 'xiaole_conversation' AND (" +
            "NOT EXISTS (SELECT 1 FROM conversations c WHERE c.id = s.conversation_id) OR " +
            "NOT EXISTS (SELECT 1 FROM conversation_messages m " +
            "WHERE m.id = s.message_id AND m.conversation_id = s.conversation_id))"
    )
    suspend fun orphanSources(): List<MemorySourceEntity>

    @Query("DELETE FROM memory_sources WHERE source_id IN (:sourceIds)")
    suspend fun deleteSources(sourceIds: List<String>): Int

    @Query(
        "UPDATE memory_sources SET superseded_at = :at " +
            "WHERE owner_key = :ownerKey AND conversation_id = :conversationId " +
            "AND source_type = 'xiaole_conversation' AND message_id = :messageId AND superseded_at IS NULL"
    )
    suspend fun supersedeSources(ownerKey: String, conversationId: String, messageId: String, at: Long)

    @Query("UPDATE memory_sources SET superseded_at = NULL WHERE source_id = :sourceId")
    suspend fun reactivateSource(sourceId: String)

    @Query(
        "SELECT source_id FROM memory_sources WHERE owner_key = :ownerKey " +
            "AND source_type = 'xiaole_conversation' AND message_id IN (:messageIds) AND superseded_at IS NULL"
    )
    suspend fun sourceIdsForMessages(ownerKey: String, messageIds: List<String>): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAtom(atom: MemoryAtomEntity)

    @Update
    suspend fun updateAtom(atom: MemoryAtomEntity)

    @Query("SELECT * FROM memory_atoms WHERE owner_key = :ownerKey AND atom_id = :atomId")
    suspend fun atom(ownerKey: String, atomId: String): MemoryAtomEntity?

    @Query("SELECT * FROM memory_atoms WHERE atom_id = :atomId")
    suspend fun atomById(atomId: String): MemoryAtomEntity?

    @Query(
        "SELECT * FROM memory_atoms WHERE owner_key = :ownerKey AND state = 'active' " +
            "ORDER BY pinned DESC, importance DESC, updated_at DESC"
    )
    suspend fun activeAtoms(ownerKey: String): List<MemoryAtomEntity>

    @Query("SELECT DISTINCT owner_key FROM memory_atoms WHERE state = 'active'")
    suspend fun activeMemoryOwners(): List<String>

    @Query(
        "SELECT * FROM memory_atoms WHERE owner_key = :ownerKey AND canonical_key = :canonicalKey " +
            "AND state = 'active' ORDER BY confidence DESC, updated_at DESC LIMIT 1"
    )
    suspend fun activeByCanonicalKey(ownerKey: String, canonicalKey: String): MemoryAtomEntity?

    @Query(
        "SELECT * FROM memory_atoms WHERE owner_key = :ownerKey AND fact_key = :factKey " +
            "AND state = 'active' LIMIT 1"
    )
    suspend fun activeFact(ownerKey: String, factKey: String): MemoryAtomEntity?

    @Upsert
    suspend fun upsertEmbedding(embedding: MemoryEmbeddingEntity)

    @Upsert
    suspend fun upsertEmbeddings(embeddings: List<MemoryEmbeddingEntity>)

    @Query(
        "SELECT * FROM memory_embeddings WHERE owner_key = :ownerKey AND atom_id = :atomId " +
            "AND revision = :revision AND model_id = :modelId"
    )
    suspend fun embedding(ownerKey: String, atomId: String, revision: Int, modelId: String): MemoryEmbeddingEntity?

    @Query("SELECT * FROM memory_embeddings WHERE owner_key = :ownerKey AND model_id = :modelId AND atom_id IN (:atomIds)")
    suspend fun embeddingsForAtoms(ownerKey: String, modelId: String, atomIds: List<String>): List<MemoryEmbeddingEntity>

    @Query("SELECT * FROM memory_embeddings WHERE owner_key = :ownerKey AND model_id = :modelId")
    suspend fun embeddingsForOwner(ownerKey: String, modelId: String): List<MemoryEmbeddingEntity>

    @Query("DELETE FROM memory_embeddings WHERE model_id = :modelId")
    suspend fun deleteEmbeddingsForModel(modelId: String)

    @Query("DELETE FROM memory_embeddings WHERE owner_key = :ownerKey AND model_id = :modelId")
    suspend fun deleteEmbeddingsForOwner(ownerKey: String, modelId: String)

    @Query("DELETE FROM memory_embeddings WHERE owner_key = :ownerKey AND model_id = :modelId AND atom_id NOT IN (:atomIds)")
    suspend fun deleteEmbeddingsForOwnerExceptAtoms(ownerKey: String, modelId: String, atomIds: List<String>)

    @Query("DELETE FROM memory_embeddings WHERE owner_key = :ownerKey AND atom_id = :atomId")
    suspend fun deleteEmbeddingsForAtom(ownerKey: String, atomId: String)

    @Query("DELETE FROM memory_embeddings WHERE owner_key = :ownerKey AND atom_id = :atomId AND revision != :revision")
    suspend fun deleteStaleEmbeddings(ownerKey: String, atomId: String, revision: Int)

    @Query("SELECT COALESCE(MAX(sequence), 0) FROM memory_changes WHERE owner_key = :ownerKey")
    suspend fun memoryRevision(ownerKey: String): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRevision(revision: MemoryAtomRevisionEntity)

    @Query("UPDATE memory_atom_revisions SET state = :state WHERE atom_id = :atomId AND revision = :revision")
    suspend fun updateRevisionState(atomId: String, revision: Int, state: String)

    @Query("SELECT * FROM memory_atom_revisions WHERE atom_id = :atomId AND revision = :revision")
    suspend fun revision(atomId: String, revision: Int): MemoryAtomRevisionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEvidence(evidence: List<MemoryAtomEvidenceEntity>)

    @Query(
        "SELECT * FROM memory_atom_evidence WHERE atom_id = :atomId AND revision = :revision " +
            "ORDER BY source_id, span_start"
    )
    suspend fun evidence(atomId: String, revision: Int): List<MemoryAtomEvidenceEntity>

    @Query("SELECT * FROM memory_atom_evidence WHERE atom_id = :atomId AND revision = :revision ORDER BY source_id, span_start")
    suspend fun reflectEvidence(atomId: String, revision: Int): List<MemoryAtomEvidenceEntity>

    @Query("SELECT * FROM memory_sources WHERE conversation_id = :conversationId AND source_type = 'xiaole_conversation' AND message_id = :messageId AND superseded_at IS NULL")
    suspend fun currentConversationSources(conversationId: String, messageId: String): List<MemorySourceEntity>

    @Query("SELECT DISTINCT atom_id FROM memory_atom_evidence WHERE source_id IN (:sourceIds)")
    suspend fun atomIdsForSources(sourceIds: List<String>): List<String>

    @Query("DELETE FROM memory_atom_evidence WHERE source_id IN (:sourceIds)")
    suspend fun deleteEvidenceForSources(sourceIds: List<String>): Int

    @Query("SELECT COUNT(*) FROM memory_atom_evidence WHERE atom_id = :atomId")
    suspend fun evidenceCount(atomId: String): Int

    @Query("SELECT * FROM memory_proposals WHERE owner_key = :ownerKey")
    suspend fun proposalsForOwner(ownerKey: String): List<MemoryProposalEntity>

    @Query("DELETE FROM memory_proposals WHERE owner_key = :ownerKey AND proposal_id IN (:ids)")
    suspend fun deleteProposals(ownerKey: String, ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProposal(proposal: MemoryProposalEntity)

    @Query(
        "SELECT * FROM memory_proposals WHERE owner_key = :ownerKey AND state = 'pending' " +
            "ORDER BY created_at DESC"
    )
    suspend fun pendingProposals(ownerKey: String): List<MemoryProposalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInjectionLog(rows: List<MemoryInjectionLogEntity>)

    @Query(
        "SELECT * FROM memory_injection_log WHERE owner_key = :ownerKey " +
            "ORDER BY injected_at DESC LIMIT :limit"
    )
    suspend fun recentInjections(ownerKey: String, limit: Int): List<MemoryInjectionLogEntity>

    @Query(
        "SELECT COUNT(*) FROM memory_injection_log WHERE owner_key = :ownerKey " +
            "AND injected_at >= :since"
    )
    suspend fun injectionCountSince(ownerKey: String, since: Long): Int

    @Query(
        "SELECT * FROM memory_changes WHERE owner_key = :ownerKey " +
            "ORDER BY sequence DESC LIMIT :limit"
    )
    suspend fun recentChanges(ownerKey: String, limit: Int): List<MemoryChangeEntity>

    @Query("DELETE FROM memory_injection_log WHERE owner_key = :ownerKey")
    suspend fun clearInjections(ownerKey: String): Int

    @Query(
        "UPDATE memory_proposals SET state = :state " +
            "WHERE proposal_id = :proposalId AND owner_key = :ownerKey"
    )
    suspend fun updateProposalState(ownerKey: String, proposalId: String, state: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertChange(change: MemoryChangeEntity)

    @Query("SELECT * FROM memory_operations WHERE operation_id = :operationId")
    suspend fun operation(operationId: String): MemoryOperationEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOperation(operation: MemoryOperationEntity): Long

    @Update
    suspend fun updateOperation(operation: MemoryOperationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPerson(person: MemoryPersonEntity)

    @Query("SELECT * FROM memory_people WHERE owner_key = :ownerKey AND user_id = :userId")
    suspend fun person(ownerKey: String, userId: String = "local"): MemoryPersonEntity?

    @Query("SELECT * FROM memory_people WHERE owner_key = :ownerKey ORDER BY weight DESC, updated_at DESC")
    suspend fun people(ownerKey: String): List<MemoryPersonEntity>

    @Query("DELETE FROM memory_people WHERE owner_key = :ownerKey AND user_id = :userId")
    suspend fun deletePerson(ownerKey: String, userId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSummary(summary: MemorySummaryEntity)

    @Query("SELECT * FROM memory_summaries WHERE summary_id = :summaryId")
    suspend fun summary(summaryId: String): MemorySummaryEntity?

    @Query(
        "SELECT * FROM memory_summaries WHERE owner_key = :ownerKey AND conversation_id = :conversationId " +
            "ORDER BY window_end DESC"
    )
    suspend fun summaries(ownerKey: String, conversationId: String): List<MemorySummaryEntity>

    @Query(
        "SELECT * FROM memory_summaries WHERE owner_key = :ownerKey " +
            "ORDER BY window_end DESC LIMIT :limit"
    )
    suspend fun summariesForOwner(ownerKey: String, limit: Int): List<MemorySummaryEntity>

    @Query(
        "SELECT * FROM memory_summaries WHERE owner_key = :ownerKey AND state = 'pending' " +
            "ORDER BY window_end ASC LIMIT :limit"
    )
    suspend fun pendingSummaries(ownerKey: String, limit: Int = 16): List<MemorySummaryEntity>
}
