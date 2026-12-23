package io.github.luy.xiaoleai.data.repository.backup

import io.github.luy.xiaoleai.data.db.WorkDataEntity
import io.github.luy.xiaoleai.data.db.WorkEntity
import io.github.luy.xiaoleai.data.db.WorkVersionEntity
import kotlinx.serialization.Serializable

/** 整库备份里的作品库：作品、版本与作品数据。 */
@Serializable
internal data class WorksBackup(
    val works: List<WorkBackup> = emptyList(),
    val versions: List<WorkVersionBackup> = emptyList(),
    val data: List<WorkDataBackup> = emptyList(),
)

@Serializable
internal data class WorkBackup(
    val id: String,
    val title: String,
    val conversationId: String? = null,
    val currentVersionId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
internal data class WorkVersionBackup(
    val id: String,
    val workId: String,
    val version: Int,
    val title: String,
    val filesJson: String,
    val sourceMessageId: String? = null,
    val createdAt: Long,
)

@Serializable
internal data class WorkDataBackup(
    val workId: String,
    val key: String,
    val value: String,
    val updatedAt: Long,
)

internal fun WorkEntity.asBackup(): WorkBackup = WorkBackup(
    id, title, conversationId, currentVersionId, createdAt, updatedAt,
)

internal fun WorkBackup.asEntity(): WorkEntity = WorkEntity(
    id, title, conversationId, currentVersionId, createdAt, updatedAt,
)

internal fun WorkVersionEntity.asBackup(): WorkVersionBackup = WorkVersionBackup(
    id, workId, version, title, filesJson, sourceMessageId, createdAt,
)

internal fun WorkVersionBackup.asEntity(): WorkVersionEntity = WorkVersionEntity(
    id, workId, version, title, filesJson, sourceMessageId, createdAt,
)

internal fun WorkDataEntity.asBackup(): WorkDataBackup = WorkDataBackup(workId, key, value, updatedAt)

internal fun WorkDataBackup.asEntity(): WorkDataEntity = WorkDataEntity(workId, key, value, updatedAt)
