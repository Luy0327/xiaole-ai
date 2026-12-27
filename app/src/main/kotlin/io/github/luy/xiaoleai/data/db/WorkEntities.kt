package io.github.luy.xiaoleai.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 作品：一个可打开、可继续修改的应用项目。版本不可变，当前版本由 works.current_version_id 指向。 */
@Entity(tableName = "works", indices = [Index("conversation_id")])
internal data class WorkEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "conversation_id") val conversationId: String?,
    @ColumnInfo(name = "current_version_id") val currentVersionId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** 作品的一个版本：提交后不再改写，恢复旧版会复制出一个新版本。 */
@Entity(
    tableName = "work_versions",
    foreignKeys = [
        ForeignKey(
            entity = WorkEntity::class,
            parentColumns = ["id"],
            childColumns = ["work_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("work_id"),
        Index(value = ["work_id", "version"], unique = true),
    ],
)
internal data class WorkVersionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "work_id") val workId: String,
    val version: Int,
    val title: String,
    @ColumnInfo(name = "files_json") val filesJson: String,
    @ColumnInfo(name = "source_message_id") val sourceMessageId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** 作品列表的只读投影：标题、当前版本号和更新时间。 */
internal data class WorkSummaryRow(
    val id: String,
    val title: String,
    @ColumnInfo(name = "current_version_id") val currentVersionId: String?,
    @ColumnInfo(name = "current_version") val currentVersion: Int?,
    @ColumnInfo(name = "current_files_json") val currentFilesJson: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** 作品自己的数据（例如记账记录）：不随版本回退而丢失。 */
@Entity(
    tableName = "work_data",
    primaryKeys = ["work_id", "data_key"],
    foreignKeys = [
        ForeignKey(
            entity = WorkEntity::class,
            parentColumns = ["id"],
            childColumns = ["work_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class WorkDataEntity(
    @ColumnInfo(name = "work_id") val workId: String,
    @ColumnInfo(name = "data_key") val key: String,
    val value: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
