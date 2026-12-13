package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.agent.memory.core.MemoryAtom
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.agent.memory.core.MemoryTokenizer
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemorySourceEntity
import ai.xiaole.app.data.db.memory.MemorySourceType
import androidx.room.withTransaction
import java.security.MessageDigest
import org.json.JSONObject

internal class MemoryReflectCandidateRepository(
    private val database: XiaoleDatabase,
    private val memory: MemoryRepository,
    private val sources: MemorySourceRepository,
    private val policy: CompanionMemoryPolicyRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun candidates(
        owner: MemoryOwnerKey,
        query: String,
        remoteEventsConsented: Boolean,
        providerLocal: Boolean,
    ): ReflectCandidateSnapshot {
        policy.maintain(owner, sources, memory, clock())
        val consent = remoteEventsConsented && policy.isRemoteReflectEventsEnabled(owner)
        val active = memory.activeAtoms(owner)
            .filter { it.confidence >= MIN_CONFIDENCE && it.isValidAt(clock()) && it.memoryKind == "fact" }
        val dao = database.memoryDao()
        val facts = active.mapNotNull { atom ->
            val evidence = dao.reflectEvidence(atom.atomId, atom.revision)
            val evidenceSources = dao.sourcesByIds(evidence.map { it.sourceId }.distinct())
            if (!hasCurrentEvidence(atom, evidenceSources)) return@mapNotNull null
            val currentConversationSources = currentConversationSources(owner, evidenceSources)
            val hasEventEvidence = evidenceSources.any { it.sourceType == MemorySourceType.COMPANION_EVENT.wire }
            val hasDirectUserEvidence = evidenceSources.isNotEmpty() && evidenceSources.all {
                it in currentConversationSources && it.ownerKey == MemoryOwners.storageKey(owner) && it.speaker == "user"
            }
            if (hasEventEvidence) return@mapNotNull null
            if (!providerLocal && !hasDirectUserEvidence) return@mapNotNull null
            ReflectFactCandidate(ReflectRef.Fact(atom.atomId, atom.revision), atom.representation, atom.updatedAt)
        }.filter { it.text.isNotBlank() && (query.isBlank() || matchesQuery(query, it.text)) }.take(MAX_FACTS)

        val events = if (!providerLocal && !consent) emptyList() else sources.recentCompanionEvents(owner, EVENT_SCAN_LIMIT)
            .asSequence()
            .filter { event -> eventAllowed(owner, event, clock()) }
            .filter { event -> query.isBlank() || matchesQuery(query, event.content) }
            .map { event -> event.toCandidate() }
            .take(MAX_EVENTS)
            .toList()

        val snapshotFingerprint = fingerprint(owner, facts.map { it.ref }, events.map { it.ref }, consent, providerLocal)
        return ReflectCandidateSnapshot(owner, facts, events, consent, providerLocal, snapshotFingerprint)
    }

    suspend fun revalidate(snapshot: ReflectCandidateSnapshot, refs: Set<ReflectRef>): Set<ReflectRef> = database.withTransaction {
        if (snapshot.owner != MemoryOwnerKey(snapshot.owner.value)) return@withTransaction emptySet()
        val snapshotRefs = (snapshot.facts.map { it.ref } + snapshot.events.map { it.ref }).toSet()
        val now = clock()
        val currentConsent = policy.isRemoteReflectEventsEnabled(snapshot.owner)
        val valid = linkedSetOf<ReflectRef>()
        val dao = database.memoryDao()
        refs.forEach { ref ->
            if (ref !in snapshotRefs) return@forEach
            when (ref) {
                is ReflectRef.Fact -> {
                    val atomEntity = dao.atom(MemoryOwners.storageKey(snapshot.owner), ref.atomId) ?: return@forEach
                    if (atomEntity.revision != ref.revision || atomEntity.state != "active" || atomEntity.memoryKind != "fact") return@forEach
                    val atom = memory.atom(snapshot.owner, ref.atomId) ?: return@forEach
                    if (!atom.isValidAt(now)) return@forEach
                    val evidence = dao.reflectEvidence(ref.atomId, ref.revision)
                    val evidenceSources = dao.sourcesByIds(evidence.map { it.sourceId }.distinct())
                    if (!hasCurrentEvidence(atom, evidenceSources)) return@forEach
                    val currentConversationSources = currentConversationSources(snapshot.owner, evidenceSources)
                    val hasEvent = evidenceSources.any { it.sourceType == MemorySourceType.COMPANION_EVENT.wire }
                    val directUser = evidenceSources.isNotEmpty() && evidenceSources.all {
                        it in currentConversationSources && it.ownerKey == MemoryOwners.storageKey(snapshot.owner) && it.speaker == "user"
                    }
                    if (hasEvent || !snapshot.providerLocal && !directUser) return@forEach
                    valid += ref
                }
                is ReflectRef.Event -> {
                    if (!snapshot.providerLocal && !currentConsent) return@forEach
                    val source = dao.source(ref.sourceId) ?: return@forEach
                    if (source.sourceType != ref.sourceType || source.sourceKey != ref.sourceKey || source.contentHash != ref.versionHash) return@forEach
                    if (eventAllowed(snapshot.owner, source, now)) valid += ref
                }
            }
        }
        valid
    }

    private fun eventAllowed(owner: MemoryOwnerKey, source: MemorySourceEntity, now: Long): Boolean {
        if (source.ownerKey != MemoryOwners.storageKey(owner) || source.sourceType != MemorySourceType.COMPANION_EVENT.wire || source.supersededAt != null) return false
        val eventType = eventType(source) ?: return false
        val domain = CompanionMemoryDomain.fromEventType(eventType) ?: return false
        if (domain != CompanionMemoryDomain.CORRECTION && !policy.isEventEnabled(owner, domain)) return false
        return (source.occurredAt ?: source.capturedAt) >= now - domain.retentionDays * MILLIS_PER_DAY
    }

    private fun MemorySourceEntity.toCandidate(): ReflectEventCandidate {
        val eventType = requireNotNull(eventType(this))
        return ReflectEventCandidate(
            ref = ReflectRef.Event(sourceId, sourceType, sourceKey, contentHash),
            text = content,
            eventType = eventType,
            occurredAt = occurredAt,
        )
    }

    private fun eventType(source: MemorySourceEntity): String? =
        runCatching { JSONObject(source.metadataJson).optString("event_type").takeIf(String::isNotBlank) }.getOrNull()

    private fun hasCurrentEvidence(atom: MemoryAtom, rows: List<MemorySourceEntity>): Boolean =
        rows.isNotEmpty() && rows.all { it.ownerKey == MemoryOwners.storageKey(atom.owner) && it.supersededAt == null }

    private suspend fun currentConversationSources(owner: MemoryOwnerKey, evidenceSources: List<MemorySourceEntity>): Set<MemorySourceEntity> {
        val dao = database.memoryDao()
        val conversations = evidenceSources.asSequence()
            .filter { it.sourceType == MemorySourceType.XIAOLE_CONVERSATION.wire }
            .mapNotNull { source -> source.conversationId?.let { it to source.messageId } }
            .distinct()
            .toList()
        return conversations.flatMap { (conversationId, messageId) ->
            if (messageId == null) return@flatMap emptyList()
            val currentOwner = ai.xiaole.app.agent.memory.core.MemoryOwners.forRoleplayJson(
                database.conversationDao().roleplayJson(conversationId),
            )
            if (MemoryOwners.storageKey(currentOwner) != MemoryOwners.storageKey(owner)) return@flatMap emptyList()
            val rows = dao.currentConversationSources(conversationId, messageId)
            val liveMessage = database.conversationDao().memoryMessages(conversationId)
                .firstOrNull { it.id == messageId }?.content
            rows.filter { it.ownerKey == MemoryOwners.storageKey(owner) && it.content == liveMessage }
        }.toSet()
    }

    private fun matchesQuery(query: String, text: String): Boolean {
        val terms = MemoryTokenizer.tokens(query).toSet()
        return terms.isEmpty() || MemoryTokenizer.tokens(text).any { it in terms }
    }

    private fun fingerprint(owner: MemoryOwnerKey, facts: List<ReflectRef.Fact>, events: List<ReflectRef.Event>, consent: Boolean, local: Boolean): String {
        val input = buildString {
            append(owner.value).append('|').append(consent).append('|').append(local)
            facts.forEach { append('|').append(it.atomId).append(':').append(it.revision) }
            events.forEach { append('|').append(it.sourceId).append(':').append(it.versionHash) }
        }
        return MessageDigest.getInstance("SHA-256").digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun MemoryAtom.isValidAt(now: Long): Boolean = validFrom?.let { it <= now } != false && validTo?.let { it > now } != false

    companion object {
        private const val MIN_CONFIDENCE = 0.65
        private const val MAX_FACTS = 24
        private const val MAX_EVENTS = 24
        private const val EVENT_SCAN_LIMIT = 500
        private const val MILLIS_PER_DAY = 86_400_000L
    }
}
