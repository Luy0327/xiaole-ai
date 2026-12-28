package io.github.luy.xiaoleai.data.repository

import android.content.Context
import io.github.luy.xiaoleai.data.db.EtaDatabase
import io.github.luy.xiaoleai.data.db.WorkDao
import io.github.luy.xiaoleai.data.db.WorkDataEntity
import io.github.luy.xiaoleai.data.db.WorkEntity
import io.github.luy.xiaoleai.data.db.WorkSummaryRow
import io.github.luy.xiaoleai.data.db.WorkVersionEntity
import io.github.luy.xiaoleai.data.model.WorkAppendResult
import io.github.luy.xiaoleai.data.model.WorkPayload
import io.github.luy.xiaoleai.data.model.WorkFile
import io.github.luy.xiaoleai.data.model.WorkFiles
import io.github.luy.xiaoleai.data.model.WorkItem
import io.github.luy.xiaoleai.data.model.WorkKind
import io.github.luy.xiaoleai.data.model.WorkSummary
import io.github.luy.xiaoleai.data.model.WorkVersion
import io.github.luy.xiaoleai.data.model.WorkCategory
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.map

/**
 * 作品库：作品身份、不可变版本与作品自己的数据。
 *
 * - 版本只追加；恢复旧版会复制出一个新版本，旧版本保留。
 * - 作品数据（`work_data`）挂在作品上，不随版本切换丢失。
 * - 删除对话不会删除作品（作品的 conversation_id 不设外键级联）。
 */
internal object WorkRepository {
    /** 版本写入串行化，避免两次并发修改都基于同一个旧版本静默覆盖。 */
    private val mutationLock = Mutex()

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

    private fun toSummary(row: WorkSummaryRow) = WorkSummary(
        id = row.id,
        title = row.title,
        currentVersion = row.currentVersion,
        updatedAt = row.updatedAt,
        category = WorkCategory.detect(row.title, row.currentFilesJson),
    )

    fun observeSummaries(context: Context? = null): Flow<List<WorkSummary>> =
        dao(context).observeWorkSummaries().map { rows -> rows.map(::toSummary) }.flowOn(Dispatchers.Default)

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
        dao(context).workSummaries(limit.coerceIn(1, 100)).map(::toSummary)

    /** 新建作品并写入第一个版本。 */
    suspend fun createWork(
        title: String,
        files: List<WorkFile>,
        conversationId: String? = null,
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): WorkItem {
        return createWorkPayload(
            title = title,
            payload = WorkPayload(kind = WorkKind.APP.wire, files = files),
            conversationId = conversationId,
            sourceMessageId = sourceMessageId,
            now = now,
            context = context,
        )
    }

    suspend fun createWorkPayload(
        title: String,
        payload: WorkPayload,
        conversationId: String? = null,
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): WorkItem {
        val cleanTitle = WorkFiles.normalizeTitle(title)
        val cleanPayload = WorkFiles.normalizePayload(payload)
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
            filesJson = WorkFiles.encodePayload(cleanPayload),
            sourceMessageId = sourceMessageId,
            createdAt = now,
        )
        dao(context).createWork(work, version)
        return toItem(work)
    }

    /** 给已有作品追加一个版本并设为当前版本。作品不存在时返回 null。不检查基础版本。 */
    suspend fun appendVersion(
        workId: String,
        files: List<WorkFile>,
        title: String? = null,
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): WorkVersion? = when (val result = appendVersionChecked(
        workId = workId,
        expectedBaseVersion = null,
        files = files,
        title = title,
        sourceMessageId = sourceMessageId,
        now = now,
        context = context,
    )) {
        is WorkAppendResult.Appended -> result.version
        else -> null
    }

    /**
     * 按“基于哪一版”追加版本：expectedBaseVersion 与当前版本不同则返回冲突，
     * 不写入新版本、不改当前版本，由调用方保留冲突结果并提示重新读取合并。
     */
    suspend fun appendVersionChecked(
        workId: String,
        expectedBaseVersion: Int?,
        files: List<WorkFile>,
        title: String? = null,
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): WorkAppendResult = mutationLock.withLock {
        appendPayloadCheckedLocked(
            workId = workId,
            expectedBaseVersion = expectedBaseVersion,
            payload = WorkPayload(kind = WorkKind.APP.wire, files = files),
            title = title,
            sourceMessageId = sourceMessageId,
            now = now,
            context = context,
        )
    }

    suspend fun appendPayloadChecked(
        workId: String,
        expectedBaseVersion: Int?,
        payload: WorkPayload,
        title: String? = null,
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): WorkAppendResult = mutationLock.withLock {
        appendPayloadCheckedLocked(
            workId = workId,
            expectedBaseVersion = expectedBaseVersion,
            payload = payload,
            title = title,
            sourceMessageId = sourceMessageId,
            now = now,
            context = context,
        )
    }

    private suspend fun appendPayloadCheckedLocked(
        workId: String,
        expectedBaseVersion: Int?,
        payload: WorkPayload,
        title: String?,
        sourceMessageId: String?,
        now: Long,
        context: Context?,
    ): WorkAppendResult {
        val dao = dao(context)
        val work = dao.work(workId) ?: return WorkAppendResult.NotFound
        val currentVersion = work.currentVersionId?.let { dao.version(it)?.version } ?: 0
        if (expectedBaseVersion != null && currentVersion != expectedBaseVersion) {
            return WorkAppendResult.Conflict(currentVersion)
        }
        val cleanPayload = WorkFiles.normalizePayload(payload)
        val cleanTitle = title?.let(WorkFiles::normalizeTitle) ?: work.title
        val versionId = UUID.randomUUID().toString()
        dao.appendVersion(
            version = WorkVersionEntity(
                id = versionId,
                workId = workId,
                version = 0,
                title = cleanTitle,
                filesJson = WorkFiles.encodePayload(cleanPayload),
                sourceMessageId = sourceMessageId,
                createdAt = now,
            ),
            updatedAt = now,
            title = title?.let(WorkFiles::normalizeTitle),
        )
        val appended = dao.version(versionId)?.let(::toVersion)
            ?: return WorkAppendResult.NotFound
        return WorkAppendResult.Appended(appended)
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
        return when (val result = appendPayloadChecked(
            workId = workId,
            expectedBaseVersion = null,
            payload = WorkFiles.decodePayload(source.filesJson),
            title = source.title,
            sourceMessageId = null,
            now = now,
            context = context,
        )) {
            is WorkAppendResult.Appended -> result.version
            else -> null
        }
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

    /**
     * 用整份键值快照替换作品数据（作品 WebView 的 localStorage 镜像）。
     * 仅当作品存在时写入；键值来自页面，按长度上限过滤。
     */
    suspend fun replaceData(
        workId: String,
        values: Map<String, String>,
        now: Long = System.currentTimeMillis(),
        context: Context? = null,
    ): Boolean {
        val dao = dao(context)
        if (dao.work(workId) == null) return false
        var total = 0
        val rows = ArrayList<WorkDataEntity>()
        for ((rawKey, value) in values) {
            if (rows.size >= MAX_DATA_KEYS) break
            val key = runCatching { WorkFiles.normalizeDataKey(rawKey) }.getOrNull() ?: continue
            if (value.length > MAX_DATA_VALUE_CHARS) continue
            total += value.length
            if (total > MAX_DATA_TOTAL_CHARS) break
            rows += WorkDataEntity(workId, key, value, now)
        }
        dao.replaceData(workId, rows)
        return true
    }

    private const val MAX_DATA_KEYS = 200
    private const val MAX_DATA_VALUE_CHARS = 64 * 1024
    private const val MAX_DATA_TOTAL_CHARS = 512 * 1024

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

    private fun toVersion(entity: WorkVersionEntity): WorkVersion {
        val payload = WorkFiles.decodePayload(entity.filesJson)
        return WorkVersion(
            id = entity.id,
            workId = entity.workId,
            version = entity.version,
            title = entity.title,
            files = payload.files,
            sourceMessageId = entity.sourceMessageId,
            createdAt = entity.createdAt,
            kind = payload.workKind,
            text = payload.text,
            assets = payload.assets,
        )
    }
}
