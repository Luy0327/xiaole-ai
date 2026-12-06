/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.people.MemoryPerson
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemoryPersonEntity

internal class MemoryPersonRepository(
    private val database: XiaoleDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun get(owner: MemoryOwnerKey, userId: String = "local"): MemoryPerson? =
        database.memoryDao().person(owner.value, userId)?.toDomain()

    suspend fun ensureDefault(owner: MemoryOwnerKey, userId: String = "local"): MemoryPerson {
        get(owner, userId)?.let { return it }
        val now = clock()
        val person = MemoryPerson(
            personId = personId(owner, userId),
            owner = owner,
            userId = userId,
            updatedAt = now,
        )
        database.memoryDao().upsertPerson(person.toEntity(now, now))
        return person
    }

    suspend fun people(owner: MemoryOwnerKey): List<MemoryPerson> =
        database.memoryDao().people(owner.value).map { it.toDomain() }

    /** 把 source 人物合并进 target：target 字段优先，source 只补空位。 */
    suspend fun merge(
        owner: MemoryOwnerKey,
        sourceUserId: String,
        targetUserId: String = "local",
    ): MemoryPerson? {
        if (sourceUserId == targetUserId) return get(owner, targetUserId)
        val source = get(owner, sourceUserId) ?: return get(owner, targetUserId)
        val target = ensureDefault(owner, targetUserId)
        val merged = target.copy(
            displayName = target.displayName.ifBlank { source.displayName },
            addressName = target.addressName.ifBlank { source.addressName },
            relationLabel = target.relationLabel.ifBlank { source.relationLabel },
            note = listOf(target.note, source.note)
                .filter { it.isNotBlank() }
                .joinToString("\n")
                .take(2_000),
            weight = maxOf(target.weight, source.weight),
            weightBand = if (target.weight >= source.weight) target.weightBand else source.weightBand,
            weightSource = "manual",
        )
        val stored = upsert(merged)
        database.memoryDao().deletePerson(owner.value, sourceUserId)
        return stored
    }

    suspend fun upsert(person: MemoryPerson): MemoryPerson {
        val now = clock()
        val stored = person.copy(
            personId = person.personId.ifBlank { personId(person.owner, person.userId) },
            updatedAt = now,
        )
        val createdAt = database.memoryDao().person(person.owner.value, person.userId)?.createdAt ?: now
        database.memoryDao().upsertPerson(stored.toEntity(now, createdAt))
        return stored
    }

    private fun MemoryPersonEntity.toDomain(): MemoryPerson = MemoryPerson(
        personId = personId,
        owner = MemoryOwnerKey(ownerKey),
        userId = userId,
        displayName = displayName,
        addressName = addressName,
        relationLabel = relationLabel,
        note = note,
        weight = weight,
        weightBand = weightBand,
        weightSource = weightSource,
        updatedAt = updatedAt,
    )

    private fun MemoryPerson.toEntity(now: Long, createdAt: Long): MemoryPersonEntity = MemoryPersonEntity(
        personId = personId,
        ownerKey = owner.value,
        userId = userId,
        displayName = displayName,
        addressName = addressName,
        relationLabel = relationLabel,
        note = note,
        weight = weight.coerceIn(0, 100),
        weightBand = weightBand,
        weightSource = weightSource,
        createdAt = createdAt,
        updatedAt = now,
    )

    private fun personId(owner: MemoryOwnerKey, userId: String): String =
        "person-" + MemorySourceRepository.sha256("${owner.value}\u0000$userId")

    companion object {
        fun get(context: android.content.Context): MemoryPersonRepository =
            MemoryPersonRepository(XiaoleDatabase.get(context.applicationContext))
    }
}
