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
internal interface CompanionGrowthDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: CompanionLifeEventEntity)

    @Query(
        "SELECT * FROM companion_life_events WHERE owner_key = :ownerKey " +
            "ORDER BY occurred_at DESC LIMIT :limit"
    )
    suspend fun recentEvents(ownerKey: String, limit: Int): List<CompanionLifeEventEntity>

    @Query(
        "SELECT * FROM companion_life_events WHERE owner_key = :ownerKey AND kind = :kind " +
            "ORDER BY occurred_at DESC LIMIT :limit"
    )
    suspend fun recentEventsByKind(ownerKey: String, kind: String, limit: Int): List<CompanionLifeEventEntity>

    @Query("SELECT * FROM companion_life_events WHERE owner_key = :ownerKey ORDER BY occurred_at ASC")
    suspend fun eventsForOwner(ownerKey: String): List<CompanionLifeEventEntity>

    @Query("SELECT COUNT(*) FROM companion_life_events WHERE owner_key = :ownerKey")
    suspend fun eventCount(ownerKey: String): Int
}
