/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.db.companion

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
internal interface CompanionRelationshipDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRelationship(row: CompanionRelationshipEntity)

    @Query("SELECT * FROM companion_relationships WHERE owner_key = :ownerKey")
    suspend fun relationship(ownerKey: String): CompanionRelationshipEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAnniversary(row: CompanionAnniversaryEntity): Long

    @Query(
        "SELECT * FROM companion_anniversaries WHERE owner_key = :ownerKey " +
            "ORDER BY month ASC, day ASC, created_at ASC"
    )
    suspend fun anniversaries(ownerKey: String): List<CompanionAnniversaryEntity>

    @Query(
        "SELECT * FROM companion_anniversaries WHERE owner_key = :ownerKey " +
            "AND month = :month AND day = :day ORDER BY created_at ASC"
    )
    suspend fun anniversariesOn(ownerKey: String, month: Int, day: Int): List<CompanionAnniversaryEntity>

    @Query("SELECT COUNT(*) FROM companion_anniversaries WHERE owner_key = :ownerKey")
    suspend fun anniversaryCount(ownerKey: String): Int

    @Query(
        "SELECT * FROM companion_anniversaries WHERE owner_key = :ownerKey AND " +
            "(label = :label OR (month = :month AND day = :day)) LIMIT 1"
    )
    suspend fun findAnniversary(ownerKey: String, label: String, month: Int, day: Int): CompanionAnniversaryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProactiveLog(row: CompanionProactiveLogEntity)

    @Query(
        "SELECT * FROM companion_proactive_log WHERE owner_key = :ownerKey " +
            "AND status = 'delivered' ORDER BY delivered_at DESC LIMIT :limit"
    )
    suspend fun deliveredLogs(ownerKey: String, limit: Int): List<CompanionProactiveLogEntity>

    @Query(
        "SELECT COUNT(*) FROM companion_proactive_log WHERE owner_key = :ownerKey " +
            "AND status = 'delivered' AND delivered_at >= :since"
    )
    suspend fun deliveredCountSince(ownerKey: String, since: Long): Int

    @Query(
        "SELECT * FROM companion_proactive_log WHERE owner_key = :ownerKey " +
            "ORDER BY delivered_at DESC LIMIT :limit"
    )
    suspend fun recentLogs(ownerKey: String, limit: Int): List<CompanionProactiveLogEntity>
}
