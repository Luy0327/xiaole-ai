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

/** 每角色一份、用户可纠正的关系档案；不混入长期事实库。 */
@Entity(tableName = "companion_relationships")
internal data class CompanionRelationshipEntity(
    @PrimaryKey
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "nickname", defaultValue = "''") val nickname: String = "",
    @ColumnInfo(name = "user_birthday", defaultValue = "''") val userBirthday: String = "",
    @ColumnInfo(name = "relation_label", defaultValue = "''") val relationLabel: String = "",
    @ColumnInfo(name = "interaction", defaultValue = "''") val interaction: String = "",
    @ColumnInfo(name = "extra", defaultValue = "''") val extra: String = "",
    @ColumnInfo(name = "boundary", defaultValue = "''") val boundary: String = "",
    @ColumnInfo(name = "weight", defaultValue = "0") val weight: Int = 0,
    @ColumnInfo(name = "revision", defaultValue = "0") val revision: Int = 0,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** 关系里程碑；日期由用户原话发生日决定，模型不能自填年份。 */
@Entity(
    tableName = "companion_anniversaries",
    indices = [Index(value = ["owner_key", "month", "day"])],
)
internal data class CompanionAnniversaryEntity(
    @PrimaryKey
    @ColumnInfo(name = "anniversary_id") val anniversaryId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    val label: String,
    val month: Int,
    val day: Int,
    val confidence: Double,
    val evidence: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** 主动联系的投递记录与闸门依据。 */
@Entity(
    tableName = "companion_proactive_log",
    indices = [Index(value = ["owner_key", "delivered_at"])],
)
internal data class CompanionProactiveLogEntity(
    @PrimaryKey
    @ColumnInfo(name = "log_id") val logId: String,
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    val kind: String,
    val text: String,
    val source: String,
    @ColumnInfo(name = "delivered_at") val deliveredAt: Long,
    @ColumnInfo(name = "status") val status: String,
    val reason: String,
)
