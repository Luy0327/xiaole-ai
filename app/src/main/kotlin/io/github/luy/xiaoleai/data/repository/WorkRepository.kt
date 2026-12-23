package io.github.luy.xiaoleai.data.repository

import android.content.Context
import io.github.luy.xiaoleai.data.db.EtaDatabase
import io.github.luy.xiaoleai.data.db.WorkDao
import io.github.luy.xiaoleai.data.db.WorkDataEntity
import io.github.luy.xiaoleai.data.db.WorkEntity
import io.github.luy.xiaoleai.data.db.WorkVersionEntity
import io.github.luy.xiaoleai.data.model.WorkFile
import io.github.luy.xiaoleai.data.model.WorkFiles
import io.github.luy.xiaoleai.data.model.WorkItem
import io.github.luy.xiaoleai.data.model.WorkSummary
import io.github.luy.xiaoleai.data.model.WorkVersion
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 作品库：作品身份、不可变版本与作品自己的数据。
 *
 * - 版本只追加；恢复旧版会复制出一个新版本，旧版本保留。
 * - 作品数据（`work_data`）挂在作品上，不随版本切换丢失。
 * - 删除对话不会删除作品（作品的 conversation_id 不设外键级联）。
 */
internal object WorkRepository {
    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun dao(context: Context? = null): WorkDao {
        val ctx = context?.applicationContext ?: appContext
            ?: error("WorkRepository 未初始化")
        return EtaDatabase.get(ctx).workDao()
    }

    fun observeWorks(context: Context? = null): Flow<List<WorkItem>> =
        dao(context).observeWorks().map { list -> list.map(::toItem) }

    fun observeWork(workId: String, context: Context? = null): Flow<WorkItem?> =
        dao(context).observeWork(workId).map { it?.let(::toItem) }

    fun observeVersions(workId: String, context: Context? = null): Flow<List<WorkVersion>> =
        dao(context).observeVersions(workId).map { list -> list.map(::toVersion) }

    fun observeData(workId: String, context: Context? = null): Flow<Map<String, String>> =
        dao(context).observeData(workId).map { rows -> rows.associate { it.key to it.value } }

    suspend fun work(workId: String, context: Context? = null): WorkItem? =
        dao(context).work(workId)?.let(::toItem)

    suspend fun versions(workId: String, context: Context? = null): List<WorkVersion> =
        dao(context).versions(workId).map(::toVersion)

    suspend fun version(versionId: String, context: Context? = null): WorkVersion? =
        dao(context).version(versionId)?.let(::toVersion)

    suspend fun versionByNumber(workId: String, version: Int, context: Context? = null): WorkVersion? =
        dao(context).versionByNumber(workId, version)?.let(::toVersion)

    suspend fun summaries(limit: Int = 50, context: Context? = null): List<WorkSummary> =
        dao(context).workSummaries(limit.coerceIn(1, 100)).map { row ->
            WorkSummary(
                id = row.id,
                title = row.title,
                currentVersion = row.currentVersion,
                updatedAt = row.updatedAt,
            )
        }

    /** 新建作品并写入第一个版本。 */
    suspend fun createWork(
        title: String,
        files: List<WorkFile>,
        conversationId: String? = null,
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): WorkItem {
        val cleanTitle = WorkFiles.normalizeTitle(title)
        val cleanFiles = WorkFiles.normalize(files)
        val workId = UUID.randomUUID().toString()
        val versionId = UUID.randomUUID().toString()
        val work = WorkEntity(
            id = workId,
            title = cleanTitle,
            conversationId = conversationId,
            currentVersionId = versionId,
            createdAt = now,
            updatedAt = now,
        )
        val version = WorkVersionEntity(
            id = versionId,
            workId = workId,
            version = 1,
            title = cleanTitle,
            filesJson = WorkFiles.encode(cleanFiles),
            sourceMessageId = sourceMessageId,
            createdAt = now,
        )
        dao(context).createWork(work, version)
        return toItem(work)
    }

    /** 给已有作品追加一个版本并设为当前版本。作品不存在时返回 null。 */
    suspend fun appendVersion(
        workId: String,
        files: List<WorkFile>,
        title: String? = null,
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): WorkVersion? {
        val dao = dao(context)
        val work = dao.work(workId) ?: return null
        val cleanFiles = WorkFiles.normalize(files)
        val cleanTitle = title?.let(WorkFiles::normalizeTitle) ?: work.title
        val versionId = UUID.randomUUID().toString()
        dao.appendVersion(
            version = WorkVersionEntity(
                id = versionId,
                workId = workId,
                version = 0,
                title = cleanTitle,
                filesJson = WorkFiles.encode(cleanFiles),
                sourceMessageId = sourceMessageId,
                createdAt = now,
            ),
            updatedAt = now,
            title = title?.let(WorkFiles::normalizeTitle),
        )
        return dao.version(versionId)?.let(::toVersion)
    }

    /**
     * 恢复旧版：复制指定版本的完整文件为新版本并设为当前版本。
     * 旧版本与这期间的作品数据保持不变。
     */
    suspend fun restoreVersion(
        workId: String,
        versionId: String,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): WorkVersion? {
        val dao = dao(context)
        val source = dao.version(versionId) ?: return null
        if (source.workId != workId) return null
        return appendVersion(
            workId = workId,
            files = WorkFiles.decode(source.filesJson),
            title = null,
            sourceMessageId = null,
            now = now,
            context = context,
        )
    }

    suspend fun saveData(
        workId: String,
        key: String,
        value: String,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): Boolean {
        val dao = dao(context)
        if (dao.work(workId) == null) return false
        dao.upsertData(WorkDataEntity(workId, WorkFiles.normalizeDataKey(key), value, now))
        return true
    }

    suspend fun data(workId: String, context: Context? = null): Map<String, String> =
        dao(context).data(workId).associate { it.key to it.value }

    suspend fun deleteData(workId: String, key: String, context: Context? = null) {
        dao(context).deleteData(workId, WorkFiles.normalizeDataKey(key))
    }

    suspend fun deleteWork(workId: String, context: Context? = null) {
        dao(context).deleteWork(workId)
    }

    private fun toItem(entity: WorkEntity): WorkItem = WorkItem(
        id = entity.id,
        title = entity.title,
        conversationId = entity.conversationId,
        currentVersionId = entity.currentVersionId,
        createdAt = entity.createdAt,
        updatedAt = entity.updatedAt,
    )

    private fun toVersion(entity: WorkVersionEntity): WorkVersion = WorkVersion(
        id = entity.id,
        workId = entity.workId,
        version = entity.version,
        title = entity.title,
        files = WorkFiles.decode(entity.filesJson),
        sourceMessageId = entity.sourceMessageId,
        createdAt = entity.createdAt,
    )
}
