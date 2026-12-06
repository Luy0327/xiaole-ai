/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.companion

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.companion.CompanionAnniversaryEntity
import ai.xiaole.app.data.db.companion.CompanionProactiveLogEntity
import ai.xiaole.app.data.db.companion.CompanionRelationshipEntity
import java.time.LocalDate
import java.time.Month
import java.util.UUID

internal data class CompanionRelationship(
    val owner: MemoryOwnerKey,
    val nickname: String = "",
    val userBirthday: String = "",
    val relationLabel: String = "",
    val interaction: String = "",
    val extra: String = "",
    val boundary: String = "",
    val weight: Int = 0,
    val revision: Int = 0,
    val updatedAt: Long = 0L,
) {
    val isBlank: Boolean get() =
        nickname.isBlank() && userBirthday.isBlank() && relationLabel.isBlank() &&
            interaction.isBlank() && extra.isBlank() && boundary.isBlank() && weight == 0
}

internal data class CompanionAnniversary(
    val anniversaryId: String,
    val owner: MemoryOwnerKey,
    val label: String,
    val month: Int,
    val day: Int,
    val confidence: Double,
    val evidence: String,
    val createdAt: Long,
)

internal enum class AnniversaryAddResult { ADDED, DUPLICATE, LIMIT_REACHED, INVALID }

internal class CompanionRelationshipRepository(
    private val database: XiaoleDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.companionRelationshipDao()

    suspend fun get(owner: MemoryOwnerKey): CompanionRelationship? =
        dao.relationship(owner.value)?.toDomain()

    suspend fun save(
        relationship: CompanionRelationship,
        growth: CompanionGrowthRepository? = null,
    ): CompanionRelationship {
        val previous = get(relationship.owner)
        val clean = relationship.copy(
            nickname = relationship.nickname.trim().take(FIELD_LIMITS.getValue("nickname")),
            userBirthday = relationship.userBirthday.trim().take(FIELD_LIMITS.getValue("user_birthday")),
            relationLabel = relationship.relationLabel.trim().take(FIELD_LIMITS.getValue("relation_label")),
            interaction = relationship.interaction.trim().take(FIELD_LIMITS.getValue("interaction")),
            extra = relationship.extra.trim().take(FIELD_LIMITS.getValue("extra")),
            boundary = relationship.boundary.trim().take(FIELD_LIMITS.getValue("boundary")),
            weight = relationship.weight.coerceIn(0, 100),
            revision = relationship.revision + 1,
            updatedAt = clock(),
        )
        val total = clean.nickname.length + clean.userBirthday.length + clean.relationLabel.length +
            clean.interaction.length + clean.extra.length + clean.boundary.length
        require(total <= TOTAL_CHAR_LIMIT) { "relationship_profile_too_long" }
        dao.upsertRelationship(clean.toEntity())
        recordChange(previous, clean, growth)
        return clean
    }

    private suspend fun recordChange(
        previous: CompanionRelationship?,
        current: CompanionRelationship,
        growth: CompanionGrowthRepository?,
    ) {
        val repository = growth ?: return
        val changes = buildList {
            if (previous == null || previous.relationLabel != current.relationLabel) {
                val label = current.relationLabel.ifBlank { "未命名" }
                add("关系：$label")
            }
            if (previous == null || previous.boundary != current.boundary) {
                val boundary = current.boundary.ifBlank { "未设置" }
                add("边界：${boundary.take(60)}")
            }
            if (previous == null || previous.weight != current.weight) {
                add("分量：${current.weight}")
            }
        }
        if (changes.isEmpty()) return
        repository.add(
            owner = current.owner,
            kind = CompanionGrowthRepository.KIND_RELATIONSHIP,
            summary = changes.joinToString("；").take(400),
            importance = 40,
        )
    }

    suspend fun anniversaries(owner: MemoryOwnerKey): List<CompanionAnniversary> =
        dao.anniversaries(owner.value).map { it.toDomain() }

    suspend fun anniversariesToday(owner: MemoryOwnerKey, today: LocalDate): List<CompanionAnniversary> =
        dao.anniversariesOn(owner.value, today.monthValue, today.dayOfMonth).map { it.toDomain() }

    suspend fun upcomingAnniversaries(
        owner: MemoryOwnerKey,
        today: LocalDate,
        withinDays: Int = 30,
    ): List<CompanionAnniversary> {
        val end = today.plusDays(withinDays.toLong())
        return anniversaries(owner).filter { anniversary ->
            val next = nextOccurrence(anniversary, today)
            !next.isBefore(today) && !next.isAfter(end)
        }.sortedBy { nextOccurrence(it, today) }
    }

    suspend fun addAnniversary(
        owner: MemoryOwnerKey,
        label: String,
        month: Int,
        day: Int,
        confidence: Double,
        evidence: String,
    ): AnniversaryAddResult {
        val cleanLabel = label.trim().replace(Regex("\\s+"), " ")
        val cleanEvidence = evidence.trim()
        if (cleanLabel.length !in MIN_LABEL..MAX_LABEL || cleanEvidence.isEmpty()) {
            return AnniversaryAddResult.INVALID
        }
        if (confidence < MIN_CONFIDENCE || confidence > 1.0) return AnniversaryAddResult.INVALID
        if (month !in 1..12 || day !in 1..daysInMonth(month)) return AnniversaryAddResult.INVALID
        if (dao.findAnniversary(owner.value, cleanLabel, month, day) != null) {
            return AnniversaryAddResult.DUPLICATE
        }
        if (dao.anniversaryCount(owner.value) >= MAX_ANNIVERSARIES) {
            return AnniversaryAddResult.LIMIT_REACHED
        }
        val row = CompanionAnniversaryEntity(
            anniversaryId = "anniversary-" + UUID.randomUUID(),
            ownerKey = owner.value,
            label = cleanLabel,
            month = month,
            day = day,
            confidence = confidence,
            evidence = cleanEvidence.take(MAX_EVIDENCE),
            createdAt = clock(),
        )
        dao.insertAnniversary(row)
        return AnniversaryAddResult.ADDED
    }

    suspend fun deliveredLogs(owner: MemoryOwnerKey, limit: Int = 20): List<CompanionProactiveLogEntity> =
        dao.deliveredLogs(owner.value, limit)

    suspend fun deliveredCountSince(owner: MemoryOwnerKey, since: Long): Int =
        dao.deliveredCountSince(owner.value, since)

    suspend fun recentLogs(owner: MemoryOwnerKey, limit: Int = 20): List<CompanionProactiveLogEntity> =
        dao.recentLogs(owner.value, limit)

    suspend fun recordProactiveLog(row: CompanionProactiveLogEntity) {
        dao.insertProactiveLog(row)
    }

    private fun nextOccurrence(anniversary: CompanionAnniversary, today: LocalDate): LocalDate {
        val thisYear = runCatching {
            LocalDate.of(today.year, anniversary.month, anniversary.day)
        }.getOrElse { LocalDate.of(today.year, anniversary.month, 28) }
        return if (thisYear.isBefore(today)) {
            runCatching { LocalDate.of(today.year + 1, anniversary.month, anniversary.day) }
                .getOrElse { LocalDate.of(today.year + 1, anniversary.month, 28) }
        } else {
            thisYear
        }
    }

    private fun daysInMonth(month: Int): Int = Month.of(month).length(false)

    private fun CompanionRelationshipEntity.toDomain() = CompanionRelationship(
        owner = MemoryOwnerKey(ownerKey),
        nickname = nickname,
        userBirthday = userBirthday,
        relationLabel = relationLabel,
        interaction = interaction,
        extra = extra,
        boundary = boundary,
        weight = weight,
        revision = revision,
        updatedAt = updatedAt,
    )

    private fun CompanionRelationship.toEntity() = CompanionRelationshipEntity(
        ownerKey = owner.value,
        nickname = nickname,
        userBirthday = userBirthday,
        relationLabel = relationLabel,
        interaction = interaction,
        extra = extra,
        boundary = boundary,
        weight = weight,
        revision = revision,
        updatedAt = updatedAt,
    )

    private fun CompanionAnniversaryEntity.toDomain() = CompanionAnniversary(
        anniversaryId = anniversaryId,
        owner = MemoryOwnerKey(ownerKey),
        label = label,
        month = month,
        day = day,
        confidence = confidence,
        evidence = evidence,
        createdAt = createdAt,
    )

    companion object {
        const val TOTAL_CHAR_LIMIT = 3_000
        const val MAX_ANNIVERSARIES = 24
        const val MIN_CONFIDENCE = 0.8
        const val MIN_LABEL = 2
        const val MAX_LABEL = 48
        private const val MAX_EVIDENCE = 320

        internal val FIELD_LIMITS = mapOf(
            "nickname" to 100,
            "user_birthday" to 100,
            "relation_label" to 240,
            "interaction" to 900,
            "extra" to 900,
            "boundary" to 400,
        )

        fun get(context: android.content.Context): CompanionRelationshipRepository =
            CompanionRelationshipRepository(XiaoleDatabase.get(context.applicationContext))
    }
}
