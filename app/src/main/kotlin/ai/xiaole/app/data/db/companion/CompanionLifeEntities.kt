/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.db.companion

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "companion_life_state")
internal data class CompanionLifeStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "energy", defaultValue = "60") val energy: Int = 60,
    @ColumnInfo(name = "mood", defaultValue = "60") val mood: Int = 60,
    @ColumnInfo(name = "sleep_state", defaultValue = "'awake'") val sleepState: String = "awake",
    @ColumnInfo(name = "fatigue", defaultValue = "0") val fatigue: Int = 0,
    @ColumnInfo(name = "woke_at", defaultValue = "0") val wokeAt: Long = 0L,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "companion_day_plan",
    indices = [Index(value = ["owner_key", "plan_date", "sort_order"])],
)
internal data class CompanionDayPlanEntity(
    @PrimaryKey
    @ColumnInfo(name = "plan_id") val planId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "plan_date") val planDate: String,
    val title: String,
    @ColumnInfo(name = "status", defaultValue = "'planned'") val status: String = "planned",
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "companion_journal",
    indices = [Index(value = ["owner_key", "occurred_at"])],
)
internal data class CompanionJournalEntity(
    @PrimaryKey
    @ColumnInfo(name = "journal_id") val journalId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "kind") val kind: String,
    val content: String,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
