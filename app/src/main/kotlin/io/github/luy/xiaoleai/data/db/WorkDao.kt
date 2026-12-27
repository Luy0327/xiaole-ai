package io.github.luy.xiaoleai.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

private const val WORK_SUMMARIES =
    "SELECT w.id, w.title, w.current_version_id, v.version AS current_version, " +
        "substr(v.files_json, 1, 4096) AS current_files_json, w.updated_at " +
        "FROM works w LEFT JOIN work_versions v ON v.id = w.current_version_id " +
        "ORDER BY w.updated_at DESC, w.id ASC"

@Dao
internal interface WorkDao {
    @Query("SELECT * FROM works ORDER BY updated_at DESC, id ASC")
    fun observeWorks(): Flow<List<WorkEntity>>

    @Query("SELECT * FROM works WHERE id = :workId")
    fun observeWork(workId: String): Flow<WorkEntity?>

    @Query("SELECT * FROM work_versions WHERE work_id = :workId ORDER BY version DESC")
    fun observeVersions(workId: String): Flow<List<WorkVersionEntity>>

    @Query("SELECT * FROM works WHERE id = :workId")
    suspend fun work(workId: String): WorkEntity?

    @Query("SELECT * FROM work_versions WHERE id = :versionId")
    suspend fun version(versionId: String): WorkVersionEntity?

    @Query("SELECT * FROM work_versions WHERE work_id = :workId ORDER BY version DESC")
    suspend fun versions(workId: String): List<WorkVersionEntity>

    @Query("SELECT COALESCE(MAX(version), 0) FROM work_versions WHERE work_id = :workId")
    suspend fun maxVersion(workId: String): Int

    @Query("SELECT * FROM work_versions WHERE work_id = :workId AND version = :version")
    suspend fun versionByNumber(workId: String, version: Int): WorkVersionEntity?

    @Query("$WORK_SUMMARIES LIMIT :limit")
    suspend fun workSummaries(limit: Int): List<WorkSummaryRow>

    @Query(WORK_SUMMARIES)
    fun observeWorkSummaries(): Flow<List<WorkSummaryRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWork(work: WorkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVersion(version: WorkVersionEntity)

    @Query(
        "UPDATE works SET current_version_id = :versionId, updated_at = :updatedAt, " +
            "title = COALESCE(:title, title) WHERE id = :workId"
    )
    suspend fun setCurrentVersion(workId: String, versionId: String, updatedAt: Long, title: String?)

    /** 新建作品和首个版本在同一事务里完成。 */
    @Transaction
    suspend fun createWork(work: WorkEntity, version: WorkVersionEntity) {
        insertWork(work)
        insertVersion(version)
    }

    /** 追加版本：版本号在事务内计算，保证同一作品内不重复。返回新版本号。 */
    @Transaction
    suspend fun appendVersion(version: WorkVersionEntity, updatedAt: Long, title: String?): Int {
        val number = maxVersion(version.workId) + 1
        insertVersion(version.copy(version = number))
        setCurrentVersion(version.workId, version.id, updatedAt, title)
        return number
    }

    @Query("SELECT * FROM work_data WHERE work_id = :workId ORDER BY data_key")
    fun observeData(workId: String): Flow<List<WorkDataEntity>>

    @Query("SELECT * FROM work_data WHERE work_id = :workId ORDER BY data_key")
    suspend fun data(workId: String): List<WorkDataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertData(data: WorkDataEntity)

    @Query("DELETE FROM work_data WHERE work_id = :workId")
    suspend fun clearDataForWork(workId: String)

    /** 用整份快照替换一个作品的数据（WebView localStorage 镜像）。 */
    @Transaction
    suspend fun replaceData(workId: String, rows: List<WorkDataEntity>) {
        clearDataForWork(workId)
        rows.forEach { upsertData(it) }
    }

    @Query("DELETE FROM work_data WHERE work_id = :workId AND data_key = :key")
    suspend fun deleteData(workId: String, key: String)

    @Query("DELETE FROM works WHERE id = :workId")
    suspend fun deleteWork(workId: String)

    @Query("SELECT * FROM works ORDER BY created_at ASC, id ASC")
    suspend fun allWorkRows(): List<WorkEntity>

    @Query("SELECT * FROM work_versions ORDER BY work_id ASC, version ASC")
    suspend fun allVersionRows(): List<WorkVersionEntity>

    @Query("SELECT * FROM work_data ORDER BY work_id ASC, data_key ASC")
    suspend fun allDataRows(): List<WorkDataEntity>

    @Query("DELETE FROM works")
    suspend fun clearWorks()
}
