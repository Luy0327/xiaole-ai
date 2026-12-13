/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.agent.memory.core.MemoryAtom
import ai.xiaole.app.agent.memory.core.MemoryAtomState
import ai.xiaole.app.agent.memory.core.MemoryEvidence
import ai.xiaole.app.agent.memory.core.MemoryFtsScore
import ai.xiaole.app.agent.memory.core.MemoryKeywordCandidate
import ai.xiaole.app.agent.memory.core.MemoryOperation
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.agent.memory.core.MemoryProposal
import ai.xiaole.app.agent.memory.core.RecalledMemory
import ai.xiaole.app.agent.memory.core.MemorySensitiveContent
import ai.xiaole.app.agent.memory.core.MemoryTokenizer
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemoryAtomEntity
import ai.xiaole.app.data.db.memory.MemoryAtomEvidenceEntity
import ai.xiaole.app.data.db.memory.MemoryAtomRevisionEntity
import ai.xiaole.app.data.db.memory.MemoryChangeEntity
import ai.xiaole.app.data.db.memory.MemoryFtsStore
import ai.xiaole.app.data.db.memory.MemoryInjectionLogEntity
import ai.xiaole.app.data.db.memory.MemoryOperationEntity
import ai.xiaole.app.data.db.memory.MemoryProposalEntity
import ai.xiaole.app.data.db.memory.MemorySourceEntity
import ai.xiaole.app.data.db.memory.ForgottenMemorySourceEntity
import ai.xiaole.app.data.db.memory.MemorySourceType
import android.content.Context
import androidx.room.withTransaction
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class MemoryAuditEntry(
    val text: String,
    val kind: String,
    val occurredAt: Long,
)

internal class MemoryRepository(
    private val database: XiaoleDatabase,
    private val sources: MemorySourceRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.memoryDao()
    private val fts = MemoryFtsStore(database)

    suspend fun write(
        request: MemoryWriteRequest,
        canCommit: suspend () -> Boolean = { true },
    ): MemoryWriteResult {
        val invalid = validate(request)
        if (invalid != null) return invalid
        val operationKey = request.operationKey.ifBlank { UUID.randomUUID().toString() }
        val operationId = operationId(request.owner, operationKey)
        val payloadHash = payloadHash(request)
        replayWrite(operationId, payloadHash, request.owner)?.let { return it }
        val sourceIds = request.sourceIds.distinct()
        val sourceRows = dao.sourcesByIds(sourceIds)
        if (sourceRows.size != sourceIds.size) {
            return MemoryWriteResult.Rejected("MEMORY_SOURCE_UNAVAILABLE", "记忆来源不存在或已被清理")
        }
        if (sourceRows.any { it.ownerKey != MemoryOwners.storageKey(request.owner) }) {
            return MemoryWriteResult.Rejected("MEMORY_SOURCE_MISMATCH", "记忆来源不属于当前角色")
        }
        if (sourceRows.any { it.supersededAt != null }) {
            return MemoryWriteResult.Rejected("MEMORY_SOURCE_SUPERSEDED", "记忆来源已被编辑或替换")
        }
        val sourcesById = sourceRows.associateBy { it.sourceId }
        if (request.evidence.any { span ->
                val length = sourcesById[span.sourceId]?.content?.length ?: 0
                span.start < 0 || span.end <= span.start || span.end > length
            } || request.evidence.isNotEmpty() && request.evidence.map { it.sourceId }.toSet() != sourceIds.toSet()
        ) {
            return MemoryWriteResult.Rejected("MEMORY_EVIDENCE_INVALID", "记忆证据片段无效")
        }
        if (request.requireProposal || request.confidence < MIN_CONFIDENCE) {
            return database.withTransaction {
                if (!canCommit()) return@withTransaction sourceDisabled()
                replayWrite(operationId, payloadHash, request.owner)?.let { return@withTransaction it }
                if (dao.sourcesByIds(sourceIds) != sourceRows) {
                    return@withTransaction MemoryWriteResult.Rejected("MEMORY_SOURCE_UNAVAILABLE", "记忆来源已变化")
                }
                val proposal = proposalFor(request, sourceIds.first())
                val result = JSONObject()
                    .put("state", "pending")
                    .put("proposal_id", proposal.proposalId)
                val inserted = dao.insertOperation(
                    operationEntity(
                        operationId = operationId,
                        owner = request.owner,
                        payloadHash = payloadHash,
                        state = "pending",
                        resultJson = result.toString(),
                    ),
                )
                if (inserted == -1L) {
                    return@withTransaction replayWrite(operationId, payloadHash, request.owner)
                        ?: MemoryWriteResult.Rejected("MEMORY_OPERATION_UNKNOWN", "原记忆操作状态无法确认")
                }
                dao.insertProposal(proposal)
                MemoryWriteResult.Pending(proposal.proposalId)
            }
        }
        return database.withTransaction {
            if (!canCommit()) return@withTransaction sourceDisabled()
            replayWrite(operationId, payloadHash, request.owner)?.let { return@withTransaction it }
            if (dao.sourcesByIds(sourceIds) != sourceRows) {
                return@withTransaction MemoryWriteResult.Rejected("MEMORY_SOURCE_UNAVAILABLE", "记忆来源已变化")
            }
            val running = operationEntity(operationId, request.owner, payloadHash, "running", "{}")
            if (dao.insertOperation(running) == -1L) {
                return@withTransaction replayWrite(operationId, payloadHash, request.owner)
                    ?: MemoryWriteResult.Rejected("MEMORY_OPERATION_UNKNOWN", "原记忆操作状态无法确认")
            }
            val now = clock()
            val equivalent = request.canonicalKey.takeIf {
                it.isNotBlank() && request.operation == MemoryOperation.ADD && request.evidence.isNotEmpty()
            }?.let { dao.activeByCanonicalKey(request.owner.value, it) }?.takeIf {
                it.subject == request.subject.trim() && it.predicate == request.predicate.trim() &&
                    it.objectText == request.objectText.trim()
            }
            val target = equivalent?.let(TargetResult::Found) ?: resolveTarget(request)
            if (target is TargetResult.Conflict) {
                val rejected = MemoryWriteResult.Rejected(target.code, target.message)
                saveOperationResult(running, "rejected", rejectedResult(rejected))
                return@withTransaction rejected
            }
            val existing = (target as? TargetResult.Found)?.atom
            val atomId = existing?.atomId ?: "atom-${UUID.randomUUID()}"
            val revision = (existing?.revision ?: 0) + 1
            val singleValue = if (request.operation == MemoryOperation.CORRECT && existing != null) {
                existing.singleValue
            } else {
                request.singleValue
            }
            val factKey = if (request.operation == MemoryOperation.CORRECT && existing != null) {
                existing.factKey
            } else {
                request.factKey?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank)
                    ?: if (singleValue) deriveFactKey(request) else null
            }
            val activeSingleKey = if (singleValue) factKey else null
            val importance = if (request.operation == MemoryOperation.CORRECT && existing != null) {
                existing.importance
            } else {
                request.importance.coerceIn(0, 100)
            }
            val pinned = if (request.operation == MemoryOperation.CORRECT && existing != null) {
                existing.pinned
            } else {
                request.pinned
            }
            val atom = if (equivalent != null) equivalent.copy(revision = revision, updatedAt = now) else MemoryAtomEntity(
                atomId = atomId,
                ownerKey = MemoryOwners.storageKey(request.owner),
                subject = request.subject.trim(),
                predicate = request.predicate.trim(),
                objectText = request.objectText.trim(),
                representation = request.representation.trim(),
                confidence = request.confidence,
                importance = importance,
                state = MemoryAtomState.ACTIVE.name.lowercase(),
                revision = revision,
                singleValue = singleValue,
                factKey = factKey,
                activeSingleKey = activeSingleKey,
                validFrom = null,
                validTo = null,
                pinned = pinned,
                searchText = searchText(request),
                memoryKind = request.memoryKind,
                dimension = request.dimension,
                canonicalKey = request.canonicalKey,
                salience = request.salience.coerceIn(0.0, 1.0),
                sensitivity = request.sensitivity,
                durability = request.durability,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            if (existing != null) {
                dao.insertRevision(revisionEntity(existing, now))
                dao.updateRevisionState(
                    atomId = existing.atomId,
                    revision = existing.revision,
                    state = MemoryAtomState.SUPERSEDED.name.lowercase(),
                )
                dao.updateAtom(atom)
                dao.deleteStaleEmbeddings(atom.ownerKey, atom.atomId, atom.revision)
            } else {
                dao.insertAtom(atom)
            }
            dao.insertRevision(revisionEntity(atom, now))
            val spans = request.evidence.ifEmpty {
                sourceRows.map { MemoryEvidence(it.sourceId, 0, it.content.length) }
            }
            val inheritedEvidence = if (equivalent != null) dao.evidence(atomId, equivalent.revision)
                .map { it.copy(revision = revision) } else emptyList()
            dao.insertEvidence(
                (inheritedEvidence + spans.map { span ->
                    val source = sourcesById.getValue(span.sourceId)
                    MemoryAtomEvidenceEntity(
                        atomId = atomId,
                        revision = revision,
                        sourceId = source.sourceId,
                        spanStart = span.start,
                        spanEnd = span.end,
                        spanHash = MemorySourceRepository.sha256(source.content.substring(span.start, span.end)),
                        speaker = source.speaker,
                    )
                }).distinct(),
            )
            dao.insertChange(
                MemoryChangeEntity(
                    ownerKey = atom.ownerKey,
                    atomId = atomId,
                    revision = revision,
                    kind = request.operation.name.lowercase(),
                    occurredAt = now,
                ),
            )
            fts.delete(atomId)
            fts.insert(atomId, atom.searchText)
            val committed = MemoryWriteResult.Committed(atom.toDomain())
            saveOperationResult(
                running,
                "committed",
                JSONObject().put("atom_id", atom.atomId).put("revision", atom.revision).toString(),
            )
            committed
        }
    }

    private fun sourceDisabled() = MemoryWriteResult.Rejected("MEMORY_SOURCE_DISABLED", "记忆来源已停用")

    suspend fun forget(
        owner: MemoryOwnerKey,
        atomId: String,
        expectedRevision: Int,
        operationKey: String = "",
    ): Boolean {
        if (operationKey.length > MAX_OPERATION_KEY_CHARS) return false
        val key = operationKey.ifBlank { UUID.randomUUID().toString() }
        val operationId = "memory-forget-" + MemorySourceRepository.sha256("${owner.value}\u0000$key")
        val payloadHash = MemorySourceRepository.sha256("${owner.value}\u0000$atomId\u0000$expectedRevision")
        replayForget(operationId, payloadHash)?.let { return it }
        return database.withTransaction {
            replayForget(operationId, payloadHash)?.let { return@withTransaction it }
            val running = operationEntity(operationId, owner, payloadHash, "running", "{}")
            if (dao.insertOperation(running) == -1L) {
                return@withTransaction replayForget(operationId, payloadHash) ?: false
            }
            val atom = dao.atom(MemoryOwners.storageKey(owner), atomId)
            if (atom == null || atom.revision != expectedRevision || atom.state != MemoryAtomState.ACTIVE.name.lowercase()) {
                saveOperationResult(
                    running,
                    "rejected",
                    rejectedResult(MemoryWriteResult.Rejected("MEMORY_CONFLICT", "记忆不存在或版本已变化")),
                )
                return@withTransaction false
            }
            retract(atom, clock())
            saveOperationResult(running, "committed", JSONObject().put("state", "retracted").toString())
            true
        }
    }

    suspend fun atom(owner: MemoryOwnerKey, atomId: String): MemoryAtom? =
        dao.atom(MemoryOwners.storageKey(owner), atomId)?.toDomain()

    suspend fun activeAtoms(owner: MemoryOwnerKey): List<MemoryAtom> =
        dao.activeAtoms(MemoryOwners.storageKey(owner)).map { it.toDomain() }

    suspend fun activeSnapshot(owner: MemoryOwnerKey): Pair<Long, List<MemoryAtom>> = database.withTransaction {
        revision(owner) to activeAtoms(owner)
    }

    suspend fun revision(owner: MemoryOwnerKey): Long =
        dao.memoryRevision(MemoryOwners.storageKey(owner))

    suspend fun searchCandidates(
        owner: MemoryOwnerKey,
        expression: String,
        limit: Int = 50,
    ): List<MemoryKeywordCandidate> {
        if (expression.isBlank()) return emptyList()
        return fts.search(expression, limit).mapNotNull { match ->
            val atom = dao.atom(MemoryOwners.storageKey(owner), match.atomId) ?: return@mapNotNull null
            if (atom.state != MemoryAtomState.ACTIVE.name.lowercase()) return@mapNotNull null
            MemoryKeywordCandidate(atom.toDomain(), MemoryFtsScore.score(match.info))
        }
    }

    suspend fun evidence(owner: MemoryOwnerKey, atomId: String, revision: Int): List<MemoryEvidence> {
        val atom = dao.atom(MemoryOwners.storageKey(owner), atomId) ?: return emptyList()
        if (atom.revision < revision) return emptyList()
        return dao.evidence(atomId, revision).map {
            MemoryEvidence(it.sourceId, it.spanStart, it.spanEnd)
        }
    }

    suspend fun activeAtomByCanonicalKey(owner: MemoryOwnerKey, canonicalKey: String): MemoryAtom? {
        if (canonicalKey.isBlank()) return null
        return database.memoryDao()
            .activeByCanonicalKey(MemoryOwners.storageKey(owner), canonicalKey)
            ?.toDomain()
    }

    suspend fun recordInjections(
        owner: MemoryOwnerKey,
        conversationId: String,
        query: String,
        core: List<RecalledMemory>,
        relevant: List<RecalledMemory>,
        now: Long = clock(),
    ) {
        val rows = buildList {
            core.forEach { item ->
                add(injectionRow(owner, conversationId, query, item, "core", now))
            }
            relevant.forEach { item ->
                add(injectionRow(owner, conversationId, query, item, "relevant", now))
            }
        }
        if (rows.isNotEmpty()) database.memoryDao().insertInjectionLog(rows)
    }

    private fun injectionRow(
        owner: MemoryOwnerKey,
        conversationId: String,
        query: String,
        item: RecalledMemory,
        kind: String,
        now: Long,
    ) = MemoryInjectionLogEntity(
        ownerKey = MemoryOwners.storageKey(owner),
        conversationId = conversationId.take(256),
        atomId = item.atomId,
        revision = item.revision,
        kind = kind,
        query = query.take(240),
        score = item.score,
        injectedAt = now,
    )

    suspend fun recentInjections(owner: MemoryOwnerKey, limit: Int = 20): List<MemoryAuditEntry> =
        database.memoryDao().recentInjections(owner.value, limit.coerceIn(1, 100)).mapNotNull { row ->
            val atom = database.memoryDao().atom(owner.value, row.atomId) ?: return@mapNotNull null
            MemoryAuditEntry(atom.representation, row.kind, row.injectedAt)
        }

    suspend fun recentChanges(owner: MemoryOwnerKey, limit: Int = 20): List<MemoryAuditEntry> =
        database.memoryDao().recentChanges(owner.value, limit.coerceIn(1, 100)).mapNotNull { row ->
            val atom = database.memoryDao().atom(owner.value, row.atomId) ?: return@mapNotNull null
            MemoryAuditEntry(atom.representation, row.kind, row.occurredAt)
        }

    suspend fun injectionCountSince(owner: MemoryOwnerKey, since: Long): Int =
        database.memoryDao().injectionCountSince(owner.value, since)

    suspend fun clearInjections(owner: MemoryOwnerKey): Int =
        database.memoryDao().clearInjections(owner.value)

    suspend fun pendingProposals(owner: MemoryOwnerKey): List<MemoryProposal> =
        dao.pendingProposals(MemoryOwners.storageKey(owner)).map {
            MemoryProposal(it.proposalId, MemoryOwnerKey(it.ownerKey), it.payloadJson, it.confidence, it.createdAt)
        }

    suspend fun forgetExternalSource(owner: MemoryOwnerKey, sourceId: String): Int = database.withTransaction {
        val source = dao.source(sourceId) ?: return@withTransaction 0
        if (source.ownerKey != owner.value || source.sourceType == MemorySourceType.XIAOLE_CONVERSATION.wire) {
            return@withTransaction 0
        }
        removeExternalSources(owner, dao.sourcesByIdentity(owner.value, source.sourceType, source.sourceKey))
    }

    suspend fun forgetCompanionEvents(owner: MemoryOwnerKey, eventTypes: Set<String>): Int = database.withTransaction {
        if (eventTypes.isEmpty()) return@withTransaction 0
        val sources = dao.companionEvents(owner.value).filter { source ->
            runCatching { JSONObject(source.metadataJson).optString("event_type") in eventTypes }
                .getOrDefault(false)
        }
        if (sources.isEmpty()) return@withTransaction 0
        val affectedAtoms = mutableSetOf<String>()
        val removed = deleteExternalEvidence(owner, sources, affectedAtoms)
        reviseAtomsAfterSourceRemoval(owner, affectedAtoms)
        removed
    }

    suspend fun forgetAdapter(owner: MemoryOwnerKey, types: Set<MemorySourceType>): Int = database.withTransaction {
        require(MemorySourceType.XIAOLE_CONVERSATION !in types)
        val affectedAtoms = mutableSetOf<String>()
        var removed = 0
        for (type in types) {
            dao.sourceSyncState(owner.value, type.wire)?.let { state ->
                dao.upsertSourceSyncState(state.copy(enabled = false, status = "idle", errorCode = null))
            }
            while (true) {
                val sources = dao.externalSourcesForRemoval(owner.value, type.wire, 100)
                if (sources.isEmpty()) break
                removed += deleteExternalEvidence(owner, sources, affectedAtoms)
            }
        }
        reviseAtomsAfterSourceRemoval(owner, affectedAtoms)
        removed
    }

    private suspend fun removeExternalSources(owner: MemoryOwnerKey, sources: List<MemorySourceEntity>): Int {
        val affectedAtoms = mutableSetOf<String>()
        val removed = deleteExternalEvidence(owner, sources, affectedAtoms)
        reviseAtomsAfterSourceRemoval(owner, affectedAtoms)
        return removed
    }

    private suspend fun deleteExternalEvidence(
        owner: MemoryOwnerKey,
        sources: List<MemorySourceEntity>,
        affectedAtoms: MutableSet<String>,
    ): Int {
        val ids = sources.mapTo(mutableSetOf()) { it.sourceId }
        dao.rememberForgottenSources(sources.map {
            ForgottenMemorySourceEntity(it.ownerKey, it.sourceType, it.sourceKey)
        }.distinct())
        val atomIds = ids.chunked(100).flatMap { dao.atomIdsForSources(it) }.distinct()
        for (atomId in atomIds) {
            val atom = dao.atom(owner.value, atomId) ?: continue
            if (atom.state == "active" && dao.evidence(atomId, atom.revision).any { it.sourceId in ids }) {
                affectedAtoms += atomId
            }
        }
        val proposalIds = dao.proposalsForOwner(owner.value).filter { proposal ->
            val evidence = runCatching { JSONObject(proposal.payloadJson).optJSONArray("source_ids") }.getOrNull()
            proposal.sourceId in ids || evidence != null &&
                (0 until evidence.length()).any { evidence.optString(it) in ids }
        }.map { it.proposalId }
        proposalIds.chunked(100).forEach { dao.deleteProposals(owner.value, it) }
        ids.chunked(100).forEach {
            dao.deleteEvidenceForSources(it)
            dao.deleteSources(it)
        }
        return ids.size
    }

    private suspend fun reviseAtomsAfterSourceRemoval(owner: MemoryOwnerKey, affectedAtoms: Set<String>) {
        for (atomId in affectedAtoms) {
            val atom = dao.atom(owner.value, atomId) ?: continue
            val now = clock()
            val evidence = dao.evidence(atom.atomId, atom.revision).filter {
                dao.source(it.sourceId)?.let { source -> source.supersededAt == null } == true
            }
            if (evidence.isEmpty()) {
                retract(atom, now)
            } else {
                val revised = atom.copy(revision = atom.revision + 1, updatedAt = now)
                dao.updateRevisionState(atom.atomId, atom.revision, "superseded")
                dao.updateAtom(revised)
                dao.deleteStaleEmbeddings(owner.value, revised.atomId, revised.revision)
                dao.insertRevision(revisionEntity(revised, now))
                dao.insertEvidence(evidence.map { it.copy(revision = revised.revision) })
                dao.insertChange(MemoryChangeEntity(ownerKey = owner.value, atomId = atom.atomId,
                    revision = revised.revision, kind = "evidence_removed", occurredAt = now))
            }
        }
    }

    suspend fun retractOrphaned(owner: MemoryOwnerKey, deletedSourceIds: Set<String>): Int {
        if (deletedSourceIds.isEmpty()) return 0
        val ids = dao.atomIdsForSources(deletedSourceIds.toList())
        var count = 0
        database.withTransaction {
            dao.deleteEvidenceForSources(deletedSourceIds.toList())
            for (id in ids) {
                val atom = dao.atom(MemoryOwners.storageKey(owner), id) ?: continue
                if (atom.state != MemoryAtomState.ACTIVE.name.lowercase()) continue
                if (dao.evidenceCount(id) > 0) continue
                retract(atom, clock())
                count++
            }
        }
        return count
    }

    suspend fun cleanupDeletedConversations(): Int {
        val orphans = dao.orphanSources()
        if (orphans.isEmpty()) return 0
        val sourceIds = orphans.map { it.sourceId }
        val atomIds = dao.atomIdsForSources(sourceIds)
        var count = 0
        database.withTransaction {
            dao.deleteEvidenceForSources(sourceIds)
            dao.deleteSources(sourceIds)
            for (atomId in atomIds) {
                val atom = dao.atomById(atomId) ?: continue
                if (atom.state != MemoryAtomState.ACTIVE.name.lowercase()) continue
                if (dao.evidenceCount(atomId) > 0) continue
                retract(atom, clock())
                count++
            }
        }
        return count
    }

    private suspend fun replayWrite(
        operationId: String,
        payloadHash: String,
        owner: MemoryOwnerKey,
    ): MemoryWriteResult? {
        val row = dao.operation(operationId) ?: return null
        if (row.payloadHash != payloadHash) {
            return MemoryWriteResult.Rejected(
                "MEMORY_OPERATION_CONFLICT",
                "同一操作标识不能用于不同记忆内容",
            )
        }
        val result = runCatching { JSONObject(row.resultJson) }.getOrNull() ?: JSONObject()
        return when (row.state) {
            "committed" -> {
                val atomId = result.optString("atom_id")
                val revision = result.optInt("revision", 0)
                if (atomId.isBlank() || revision <= 0) {
                    MemoryWriteResult.Rejected("MEMORY_OPERATION_UNKNOWN", "原记忆操作回执不完整")
                } else {
                    MemoryWriteResult.Replayed(atomId, revision)
                }
            }
            "pending" -> result.optString("proposal_id")
                .takeIf(String::isNotBlank)
                ?.let(MemoryWriteResult::Pending)
                ?: MemoryWriteResult.Rejected("MEMORY_OPERATION_UNKNOWN", "待确认提案回执不完整")
            "rejected" -> MemoryWriteResult.Rejected(
                result.optString("code", "MEMORY_OPERATION_REJECTED"),
                result.optString("message", "记忆操作被拒绝"),
            )
            else -> MemoryWriteResult.Rejected("MEMORY_OPERATION_UNKNOWN", "原记忆操作状态无法确认")
        }
    }

    private suspend fun replayForget(operationId: String, payloadHash: String): Boolean? {
        val row = dao.operation(operationId) ?: return null
        if (row.payloadHash != payloadHash) return false
        return when (row.state) {
            "committed" -> true
            "rejected" -> false
            else -> false
        }
    }

    private fun operationId(owner: MemoryOwnerKey, operationKey: String): String =
        "memory-write-" + MemorySourceRepository.sha256("${owner.value}\u0000$operationKey")

    private fun payloadHash(request: MemoryWriteRequest): String =
        MemorySourceRepository.sha256(
            JSONObject()
                .put("owner", request.owner.value)
                .put("subject", request.subject)
                .put("predicate", request.predicate)
                .put("object", request.objectText)
                .put("representation", request.representation)
                .put("confidence", request.confidence)
                .put("importance", request.importance)
                .put("single_value", request.singleValue)
                .put("fact_key", request.factKey)
                .put("operation", request.operation.name)
                .put("target_atom_id", request.targetAtomId)
                .put("expected_revision", request.expectedRevision)
                .put("source_ids", JSONArray(request.sourceIds.distinct().sorted()))
                .put("pinned", request.pinned)
                .apply { if (request.requireProposal) put("require_proposal", true) }
                .apply { if (request.evidence.isNotEmpty()) put("evidence", evidenceJson(request.evidence)) }
                .toString(),
        )

    private fun operationEntity(
        operationId: String,
        owner: MemoryOwnerKey,
        payloadHash: String,
        state: String,
        resultJson: String,
    ): MemoryOperationEntity {
        val now = clock()
        return MemoryOperationEntity(
            operationId = operationId,
            ownerKey = MemoryOwners.storageKey(owner),
            payloadHash = payloadHash,
            state = state,
            resultJson = resultJson,
            createdAt = now,
            updatedAt = now,
        )
    }

    private suspend fun saveOperationResult(
        original: MemoryOperationEntity,
        state: String,
        resultJson: String,
    ) {
        dao.updateOperation(original.copy(state = state, resultJson = resultJson, updatedAt = clock()))
    }

    private fun rejectedResult(result: MemoryWriteResult.Rejected): String =
        JSONObject().put("code", result.code).put("message", result.message).toString()

    private suspend fun resolveTarget(request: MemoryWriteRequest): TargetResult {
        val ownerKey = MemoryOwners.storageKey(request.owner)
        if (request.operation == MemoryOperation.CORRECT) {
            val id = request.targetAtomId
                ?: return TargetResult.Conflict("MEMORY_CONFLICT", "纠正记忆需要 target_atom_id")
            val revision = request.expectedRevision
                ?: return TargetResult.Conflict("MEMORY_CONFLICT", "纠正记忆需要 expected_revision")
            val atom = dao.atom(ownerKey, id)
                ?: return TargetResult.Conflict("MEMORY_CONFLICT", "目标记忆不存在")
            if (atom.state != MemoryAtomState.ACTIVE.name.lowercase()) {
                return TargetResult.Conflict("MEMORY_CONFLICT", "目标记忆已撤回或失效，不能直接恢复")
            }
            if (atom.revision != revision) {
                return TargetResult.Conflict("MEMORY_CONFLICT", "记忆已变化，请先读取最新 revision")
            }
            if (atom.subject != request.subject.trim() || atom.predicate != request.predicate.trim()) {
                return TargetResult.Conflict("MEMORY_TARGET_MISMATCH", "纠正必须保留原 subject 和 predicate")
            }
            val requestedFactKey = request.factKey?.trim()?.lowercase(Locale.ROOT)
            if (requestedFactKey != null && requestedFactKey != atom.factKey) {
                return TargetResult.Conflict("MEMORY_TARGET_MISMATCH", "纠正不能更换原 fact_key")
            }
            return TargetResult.Found(atom)
        }
        if (request.operation == MemoryOperation.ADD && (request.singleValue || request.factKey != null)) {
            val factKey = request.factKey?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank)
                ?: deriveFactKey(request)
            val atom = dao.activeFact(ownerKey, factKey)
            if (atom != null) {
                return TargetResult.Conflict(
                    "MEMORY_FACT_CONFLICT",
                    "单值事实已存在；请先读取当前 revision，再显式纠正该事实",
                )
            }
        }
        return TargetResult.None
    }

    private suspend fun retract(atom: MemoryAtomEntity, now: Long) {
        val updated = atom.copy(
            state = MemoryAtomState.RETRACTED.name.lowercase(),
            revision = atom.revision + 1,
            activeSingleKey = null,
            updatedAt = now,
        )
        dao.updateAtom(updated)
        dao.deleteEmbeddingsForAtom(updated.ownerKey, updated.atomId)
        dao.insertRevision(revisionEntity(updated, now))
        dao.insertChange(
            MemoryChangeEntity(
                ownerKey = updated.ownerKey,
                atomId = updated.atomId,
                revision = updated.revision,
                kind = "retract",
                occurredAt = now,
            ),
        )
        fts.delete(updated.atomId)
    }

    private fun validate(request: MemoryWriteRequest): MemoryWriteResult.Rejected? {
        val owner = request.owner.value
        if (owner.isBlank()) return MemoryWriteResult.Rejected("MEMORY_OWNER_INVALID", "记忆归属无效")
        if (request.subject.isBlank() || request.predicate.isBlank() ||
            request.objectText.isBlank() || request.representation.isBlank()
        ) {
            return MemoryWriteResult.Rejected("MEMORY_FIELD_REQUIRED", "记忆字段不完整")
        }
        if (request.subject.length > 512 || request.predicate.length > 512 ||
            request.objectText.length > 4096 || request.representation.length > 8192
        ) {
            return MemoryWriteResult.Rejected("MEMORY_FIELD_TOO_LARGE", "记忆字段超出长度限制")
        }
        if (request.sourceIds.size > 32) {
            return MemoryWriteResult.Rejected("MEMORY_EVIDENCE_LIMIT", "单条记忆最多绑定 32 个来源")
        }
        if (request.confidence !in 0.0..1.0) {
            return MemoryWriteResult.Rejected("MEMORY_CONFIDENCE_INVALID", "记忆置信度必须在 0 到 1 之间")
        }
        if (request.operation !in setOf(MemoryOperation.ADD, MemoryOperation.CORRECT)) {
            return MemoryWriteResult.Rejected("MEMORY_OPERATION_INVALID", "写入操作只支持 add 或 correct")
        }
        if (request.operationKey.length > MAX_OPERATION_KEY_CHARS) {
            return MemoryWriteResult.Rejected("MEMORY_OPERATION_KEY_INVALID", "记忆操作标识超出长度限制")
        }
        val text = listOf(request.subject, request.predicate, request.objectText, request.representation)
            .joinToString(" ")
        if (MemorySensitiveContent.contains(text)) {
            return MemoryWriteResult.Rejected("SENSITIVE_MEMORY", "不保存密码、验证码、密钥或证件信息")
        }
        if (request.sourceIds.isEmpty()) {
            return MemoryWriteResult.Rejected("MEMORY_SOURCE_REQUIRED", "记忆必须绑定来源")
        }
        return null
    }

    suspend fun acceptProposal(owner: MemoryOwnerKey, proposalId: String): MemoryWriteResult {
        val row = database.memoryDao().pendingProposals(owner.value)
            .firstOrNull { it.proposalId == proposalId }
            ?: return MemoryWriteResult.Rejected("MEMORY_PROPOSAL_NOT_FOUND", "待确认记忆不存在或已处理")
        val payload = runCatching { JSONObject(row.payloadJson) }.getOrNull()
            ?: return MemoryWriteResult.Rejected("MEMORY_PROPOSAL_INVALID", "待确认记忆内容损坏")
        val sources = payload.optJSONArray("source_ids")
            ?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) } }
            .orEmpty()
        if (sources.isEmpty()) {
            return MemoryWriteResult.Rejected("MEMORY_PROPOSAL_SOURCE_MISSING", "待确认记忆没有可用来源")
        }
        val result = write(
            MemoryWriteRequest(
                owner = owner,
                subject = payload.optString("subject"),
                predicate = payload.optString("predicate"),
                objectText = payload.optString("object"),
                representation = payload.optString("representation"),
                confidence = 1.0,
                importance = 60,
                singleValue = payload.optBoolean("single_value", false),
                factKey = payload.optString("fact_key").takeIf(String::isNotBlank),
                operationKey = "proposal:$proposalId",
                sourceIds = sources,
                memoryKind = payload.optString("memory_kind", "fact"),
                dimension = payload.optString("dimension"),
                canonicalKey = payload.optString("canonical_key"),
                evidence = payload.optJSONArray("evidence")?.let { array ->
                    (0 until array.length()).map { index ->
                        val item = array.getJSONObject(index)
                        MemoryEvidence(item.getString("source_id"), item.getInt("start"), item.getInt("end"))
                    }
                }.orEmpty(),
            ),
        )
        if (result is MemoryWriteResult.Committed || result is MemoryWriteResult.Replayed) {
            database.memoryDao().updateProposalState(owner.value, proposalId, "accepted")
        }
        return result
    }

    suspend fun rejectProposal(owner: MemoryOwnerKey, proposalId: String): Boolean =
        database.memoryDao().updateProposalState(owner.value, proposalId, "rejected") > 0

    private fun proposalFor(request: MemoryWriteRequest, sourceId: String): MemoryProposalEntity {
        val now = clock()
        val payload = JSONObject()
            .put("subject", request.subject)
            .put("predicate", request.predicate)
            .put("object", request.objectText)
            .put("representation", request.representation)
            .put("confidence", request.confidence)
            .put("single_value", request.singleValue)
            .put("fact_key", request.factKey)
            .put("memory_kind", request.memoryKind)
            .put("dimension", request.dimension)
            .put("canonical_key", request.canonicalKey)
            .put("source_ids", JSONArray(request.sourceIds.distinct()))
            .put("evidence", evidenceJson(request.evidence))
        return MemoryProposalEntity(
            proposalId = "proposal-${UUID.randomUUID()}",
            ownerKey = MemoryOwners.storageKey(request.owner),
            sourceId = sourceId,
            payloadJson = payload.toString(),
            confidence = request.confidence,
            state = "pending",
            createdAt = now,
        )
    }

    private fun evidenceJson(evidence: List<MemoryEvidence>): JSONArray = JSONArray().apply {
        for (span in evidence) {
            put(JSONObject().put("source_id", span.sourceId).put("start", span.start).put("end", span.end))
        }
    }

    private fun revisionEntity(atom: MemoryAtomEntity, now: Long): MemoryAtomRevisionEntity {
        val record = JSONObject()
            .put("atom_id", atom.atomId)
            .put("subject", atom.subject)
            .put("predicate", atom.predicate)
            .put("object", atom.objectText)
            .put("representation", atom.representation)
            .put("confidence", atom.confidence)
            .put("importance", atom.importance)
            .put("state", atom.state)
            .put("revision", atom.revision)
            .put("single_value", atom.singleValue)
            .put("fact_key", atom.factKey)
            .put("pinned", atom.pinned)
        return MemoryAtomRevisionEntity(
            atomId = atom.atomId,
            revision = atom.revision,
            state = atom.state,
            recordJson = record.toString(),
            sourceJson = "[]",
            createdAt = now,
        )
    }

    private fun searchText(request: MemoryWriteRequest): String = MemoryTokenizer.indexText(
        listOf(request.subject, request.predicate, request.dimension, request.objectText, request.representation)
            .joinToString(" "),
    )

    private fun deriveFactKey(request: MemoryWriteRequest): String =
        "${request.subject.trim()}.${request.dimension.ifBlank { request.predicate }.trim()}".lowercase()

    private fun MemoryAtomEntity.toDomain(): MemoryAtom = MemoryAtom(
        atomId = atomId,
        owner = MemoryOwnerKey(ownerKey),
        subject = subject,
        predicate = predicate,
        objectText = objectText,
        representation = representation,
        confidence = confidence,
        importance = importance,
        pinned = pinned,
        state = MemoryAtomState.valueOf(state.uppercase()),
        revision = revision,
        factKey = factKey,
        validFrom = validFrom,
        validTo = validTo,
        createdAt = createdAt,
        updatedAt = updatedAt,
        memoryKind = memoryKind,
        dimension = dimension,
        canonicalKey = canonicalKey,
        salience = salience,
        sensitivity = sensitivity,
        durability = durability,
        reinforcementScore = reinforcementScore,
        injectionCount = injectionCount,
        lastInjectedAt = lastInjectedAt,
    )

    private sealed interface TargetResult {
        data class Found(val atom: MemoryAtomEntity) : TargetResult
        data class Conflict(val code: String, val message: String) : TargetResult
        data object None : TargetResult
    }

    companion object {
        private const val MIN_CONFIDENCE = 0.65
        private const val MAX_OPERATION_KEY_CHARS = 512

        fun get(context: Context): MemoryRepository {
            val appContext = context.applicationContext
            val database = XiaoleDatabase.get(appContext)
            return MemoryRepository(database, MemorySourceRepository.get(appContext))
        }
    }
}
