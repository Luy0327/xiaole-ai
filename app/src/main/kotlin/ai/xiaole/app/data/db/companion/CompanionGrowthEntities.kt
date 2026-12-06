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

/** 角色自己的成长账本：完成的事、写下的日记、关系里程碑与长期变化。 */
@Entity(
    tableName = "companion_life_events",
    indices = [Index(value = ["owner_key", "occurred_at"])],
)
internal data class CompanionLifeEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "event_id") val eventId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    val kind: String,
    val summary: String,
    val importance: Int = 20,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "metadata_json") val metadataJson: String = "{}",
)
