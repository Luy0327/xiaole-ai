package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.util.AtomicFile
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.safeLogType
import io.github.luy.xiaoleai.data.model.ExperienceRecord
import io.github.luy.xiaoleai.data.model.ExperienceStatus
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 经验库：任务复盘产生的候选经验先标为待验证，验证通过才可复用；出现反例或用户纠正后撤回。
 * 文件在 filesDir/experiences.json，进程内缓存并通过 [state] 推给界面和工具。
 */
internal object ExperienceRepository {
    private const val FILE_NAME = "experiences.json"
    private const val MAX_RECORDS = 300
    const val MAX_TEXT_CHARS = 600

    private val lock = Any()
    @Volatile
    private var appContext: Context? = null
    private var loaded = false
    private var records: List<ExperienceRecord> = emptyList()
    private val mutableState = MutableStateFlow<List<ExperienceRecord>>(emptyList())
    val state: StateFlow<List<ExperienceRecord>> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            appContext = context.applicationContext
            if (loaded) return
            loaded = true
            records = readLocked(context.applicationContext)
            mutableState.value = records
        }
    }

    fun get(id: String): ExperienceRecord? = synchronized(lock) { records.firstOrNull { it.id == id } }

    fun all(): List<ExperienceRecord> = synchronized(lock) { records }

    /** 整库恢复时替换全部经验；写入失败保留内存状态，不抛出。 */
    fun replaceAll(records: List<ExperienceRecord>) = synchronized(lock) {
        this.records = records.take(MAX_RECORDS)
        persistLocked()
        mutableState.value = this.records
    }

    /** 新建一条候选经验。来源（任务/会话标识）由调用方传入。 */
    fun create(
        statement: String,
        conditions: String,
        evidence: String,
        source: String,
        sourceTaskId: String?,
        sourceConversationId: String?,
        now: Long = System.currentTimeMillis(),
    ): ExperienceRecord? = synchronized(lock) {
        val text = clean(statement) ?: return null
        val record = ExperienceRecord(
            id = UUID.randomUUID().toString(),
            statement = text,
            conditions = clean(conditions).orEmpty(),
            evidence = clean(evidence).orEmpty(),
            source = source.trim().take(60),
            sourceTaskId = sourceTaskId,
            sourceConversationId = sourceConversationId,
            status = ExperienceStatus.CANDIDATE,
            reuseCount = 0,
            revision = 1,
            createdAtMs = now,
            updatedAtMs = now,
        )
        records = (listOf(record) + records).take(MAX_RECORDS)
        persistLocked()
        mutableState.value = records
        record
    }

    /** 验证通过：候选经验变为已验证，并可补充依据。已撤回的经验不复活。 */
    fun verify(id: String, evidence: String, now: Long = System.currentTimeMillis()): ExperienceRecord? =
        synchronized(lock) {
            val record = records.firstOrNull { it.id == id } ?: return null
            if (record.status != ExperienceStatus.CANDIDATE) return null
            val updated = record.copy(
                status = ExperienceStatus.VERIFIED,
                evidence = clean(evidence)?.takeIf { it.isNotEmpty() } ?: record.evidence,
                revision = record.revision + 1,
                updatedAtMs = now,
            )
            replaceLocked(updated)
            updated
        }

    /** 撤回：已有反例或被用户纠正的经验不再被后续任务引用。 */
    fun revoke(id: String, now: Long = System.currentTimeMillis()): ExperienceRecord? = synchronized(lock) {
        val record = records.firstOrNull { it.id == id } ?: return null
        if (record.status == ExperienceStatus.REVOKED) return record
        val updated = record.copy(
            status = ExperienceStatus.REVOKED,
            revision = record.revision + 1,
            updatedAtMs = now,
        )
        replaceLocked(updated)
        updated
    }

    /** 记录一次复用：只对已验证的经验计数，后续任务引用它时调用。 */
    fun recordReuse(id: String, now: Long = System.currentTimeMillis()): ExperienceRecord? = synchronized(lock) {
        val record = records.firstOrNull { it.id == id } ?: return null
        if (record.status != ExperienceStatus.VERIFIED) return null
        val updated = record.copy(reuseCount = record.reuseCount + 1, updatedAtMs = now)
        replaceLocked(updated)
        updated
    }

    private fun replaceLocked(updated: ExperienceRecord) {
        records = records.map { if (it.id == updated.id) updated else it }
        persistLocked()
        mutableState.value = records
    }

    private fun clean(value: String?): String? =
        value?.trim()?.replace(Regex("\\s+"), " ")?.take(MAX_TEXT_CHARS)?.takeIf { it.isNotEmpty() }

    private fun readLocked(context: Context): List<ExperienceRecord> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return emptyList()
        val text = runCatching { AtomicFile(file).readFully().toString(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONObject(text).optJSONArray("experiences") ?: JSONArray()
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val status = ExperienceStatus.fromWire(item.optString("status")) ?: continue
                    val id = item.optString("id").takeIf { it.isNotEmpty() } ?: continue
                    val statement = item.optString("statement").takeIf { it.isNotEmpty() } ?: continue
                    add(
                        ExperienceRecord(
                            id = id,
                            statement = statement,
                            conditions = item.optString("conditions"),
                            evidence = item.optString("evidence"),
                            source = item.optString("source"),
                            sourceTaskId = item.optString("source_task_id").takeIf { it.isNotEmpty() },
                            sourceConversationId = item.optString("source_conversation_id").takeIf { it.isNotEmpty() },
                            status = status,
                            reuseCount = item.optInt("reuse_count", 0).coerceAtLeast(0),
                            revision = item.optInt("revision", 1).coerceAtLeast(1),
                            createdAtMs = item.optLong("created_at_ms"),
                            updatedAtMs = item.optLong("updated_at_ms"),
                        ),
                    )
                }
            }
        }.getOrElse { failure ->
            AndroidAgentLogger.warnThrottled("experience_read_failed") {
                "Experience records unreadable: type=${failure.safeLogType()}"
            }
            emptyList()
        }
    }

    private fun persistLocked() {
        val context = appContext ?: return
        runCatching {
            val array = JSONArray()
            records.forEach { record ->
                array.put(
                    JSONObject()
                        .put("id", record.id)
                        .put("statement", record.statement)
                        .put("conditions", record.conditions)
                        .put("evidence", record.evidence)
                        .put("source", record.source)
                        .put("source_task_id", record.sourceTaskId ?: "")
                        .put("source_conversation_id", record.sourceConversationId ?: "")
                        .put("status", record.status.wire)
                        .put("reuse_count", record.reuseCount)
                        .put("revision", record.revision)
                        .put("created_at_ms", record.createdAtMs)
                        .put("updated_at_ms", record.updatedAtMs),
                )
            }
            val atomic = AtomicFile(File(context.filesDir, FILE_NAME))
            val output = atomic.startWrite()
            try {
                output.write(JSONObject().put("version", 1).put("experiences", array).toString().toByteArray(Charsets.UTF_8))
                atomic.finishWrite(output)
            } catch (failure: Throwable) {
                atomic.failWrite(output)
                throw failure
            }
        }.onFailure { failure ->
            AndroidAgentLogger.warnThrottled("experience_write_failed") {
                "Experience records could not be saved: type=${failure.safeLogType()}"
            }
        }
    }
}
