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
internal interface CompanionLifeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertState(state: CompanionLifeStateEntity)

    @Query("SELECT * FROM companion_life_state WHERE owner_key = :ownerKey")
    suspend fun state(ownerKey: String): CompanionLifeStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: CompanionDayPlanEntity)

    @Query("DELETE FROM companion_day_plan WHERE owner_key = :ownerKey AND plan_date = :planDate")
    suspend fun deletePlans(ownerKey: String, planDate: String)

    @Query(
        "SELECT * FROM companion_day_plan WHERE owner_key = :ownerKey AND plan_date = :planDate " +
            "ORDER BY sort_order ASC"
    )
    suspend fun plans(ownerKey: String, planDate: String): List<CompanionDayPlanEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJournal(journal: CompanionJournalEntity)

    @Query(
        "SELECT * FROM companion_journal WHERE owner_key = :ownerKey AND kind = :kind " +
            "ORDER BY occurred_at DESC LIMIT :limit"
    )
    suspend fun journals(ownerKey: String, kind: String, limit: Int): List<CompanionJournalEntity>

    @Query("SELECT * FROM companion_journal WHERE owner_key = :ownerKey ORDER BY occurred_at ASC")
    suspend fun journalsForOwner(ownerKey: String): List<CompanionJournalEntity>
}
