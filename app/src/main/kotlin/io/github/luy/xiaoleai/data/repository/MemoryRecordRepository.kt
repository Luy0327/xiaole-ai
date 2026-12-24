package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.util.AtomicFile
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.safeLogType
import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.data.model.MemoryRecordStatus
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 结构化记忆库：七类记忆共用来源（用户陈述/工具观测/模型推断）、revision 与纠错/遗忘规则。
 * 保存在 filesDir/memory_records.json；MEMORY.md 仍是长文本记忆，这里是可逐条核对与更新的条目。
 */
internal object MemoryRecordRepository {
    private const val FILE_NAME = "memory_records.json"
    private const val MAX_RECORDS = 400
    const val MAX_TEXT_CHARS = 600

    private val lock = Any()
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var loaded = false
    private var records: List<MemoryRecord> = emptyList()
    private val mutableState = MutableStateFlow<List<MemoryRecord>>(emptyList())
    val state: StateFlow<List<MemoryRecord>> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            appContext = context.applicationContext
            if (loaded) return
            loaded = true
            records = readLocked(context.applicationContext)
            mutableState.value = records
        }
    }

    fun get(id: String): MemoryRecord? = synchronized(lock) { records.firstOrNull { it.id == id } }

    fun all(): List<MemoryRecord> = synchronized(lock) { records }

    fun create(
        kind: MemoryKind,
        text: String,
        conditions: String,
        origin: MemoryOrigin,
        sourceConversationId: String?,
        sourceTaskId: String?,
        now: Long = System.currentTimeMillis(),
    ): MemoryRecord? = synchronized(lock) {
        val clean = clean(text) ?: return null
        val record = MemoryRecord(
            id = UUID.randomUUID().toString(),
            kind = kind,
            text = clean,
            conditions = clean(conditions).orEmpty(),
            origin = origin,
            sourceConversationId = sourceConversationId,
            sourceTaskId = sourceTaskId,
            status = MemoryRecordStatus.ACTIVE,
            revision = 1,
            createdAtMs = now,
            updatedAtMs = now,
        )
        records = (listOf(record) + records).take(MAX_RECORDS)
        persistLocked()
        mutableState.value = records
        record
    }

    /** 纠错：改写内容/条件/来源并把 revision 加一；已遗忘的记录重新使用前视为修正。 */
    fun correct(
        id: String,
        text: String?,
        conditions: String?,
        origin: MemoryOrigin?,
        now: Long = System.currentTimeMillis(),
    ): MemoryRecord? = synchronized(lock) {
        val record = records.firstOrNull { it.id == id } ?: return null
        val nextText = text?.let(::clean)?.takeIf { it.isNotEmpty() }
        val nextConditions = conditions?.let { clean(it).orEmpty() }
        if (nextText == null && nextConditions == null && origin == null) return null
        val updated = record.copy(
            text = nextText ?: record.text,
            conditions = nextConditions ?: record.conditions,
            origin = origin ?: record.origin,
            status = MemoryRecordStatus.ACTIVE,
            revision = record.revision + 1,
            updatedAtMs = now,
        )
        replaceLocked(updated)
        updated
    }

    /** 遗忘：记录保留但不再参与后续上下文；可再次纠错恢复。 */
    fun forget(id: String, now: Long = System.currentTimeMillis()): MemoryRecord? = synchronized(lock) {
        val record = records.firstOrNull { it.id == id } ?: return null
        if (record.status == MemoryRecordStatus.FORGOTTEN) return record
        val updated = record.copy(
            status = MemoryRecordStatus.FORGOTTEN,
            revision = record.revision + 1,
            updatedAtMs = now,
        )
        replaceLocked(updated)
        updated
    }

    /** 恢复一条已遗忘的记忆：回到 active 状态并增加 revision。 */
    fun restore(id: String, now: Long = System.currentTimeMillis()): MemoryRecord? = synchronized(lock) {
        val record = records.firstOrNull { it.id == id } ?: return null
        if (record.status == MemoryRecordStatus.ACTIVE) return record
        val updated = record.copy(
            status = MemoryRecordStatus.ACTIVE,
            revision = record.revision + 1,
            updatedAtMs = now,
        )
        replaceLocked(updated)
        updated
    }

    fun replaceAll(records: List<MemoryRecord>) = synchronized(lock) {
        this.records = records.take(MAX_RECORDS)
        persistLocked()
        mutableState.value = this.records
    }

    private fun replaceLocked(updated: MemoryRecord) {
        records = records.map { if (it.id == updated.id) updated else it }
        persistLocked()
        mutableState.value = records
    }

    private fun clean(value: String?): String? =
        value?.trim()?.replace(Regex("\\s+"), " ")?.take(MAX_TEXT_CHARS)?.takeIf { it.isNotEmpty() }

    private fun readLocked(context: Context): List<MemoryRecord> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return emptyList()
        val text = runCatching { AtomicFile(file).readFully().toString(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONObject(text).optJSONArray("records") ?: JSONArray()
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id").takeIf { it.isNotEmpty() } ?: continue
                    val kind = MemoryKind.fromWire(item.optString("kind")) ?: continue
                    val origin = MemoryOrigin.fromWire(item.optString("origin")) ?: continue
                    val status = MemoryRecordStatus.fromWire(item.optString("status")) ?: continue
                    val text = item.optString("text").takeIf { it.isNotEmpty() } ?: continue
                    add(
                        MemoryRecord(
                            id = id,
                            kind = kind,
                            text = text,
                            conditions = item.optString("conditions"),
                            origin = origin,
                            sourceConversationId = item.optString("source_conversation_id").takeIf { it.isNotEmpty() },
                            sourceTaskId = item.optString("source_task_id").takeIf { it.isNotEmpty() },
                            status = status,
                            revision = item.optInt("revision", 1).coerceAtLeast(1),
                            createdAtMs = item.optLong("created_at_ms"),
                            updatedAtMs = item.optLong("updated_at_ms"),
                        ),
                    )
                }
            }
        }.getOrElse { failure ->
            AndroidAgentLogger.warnThrottled("memory_record_read_failed") {
                "Structured memory records unreadable: type=${failure.safeLogType()}"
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
                        .put("kind", record.kind.wire)
                        .put("text", record.text)
                        .put("conditions", record.conditions)
                        .put("origin", record.origin.wire)
                        .put("source_conversation_id", record.sourceConversationId ?: "")
                        .put("source_task_id", record.sourceTaskId ?: "")
                        .put("status", record.status.wire)
                        .put("revision", record.revision)
                        .put("created_at_ms", record.createdAtMs)
                        .put("updated_at_ms", record.updatedAtMs),
                )
            }
            val atomic = AtomicFile(File(context.filesDir, FILE_NAME))
            val output = atomic.startWrite()
            try {
                output.write(JSONObject().put("version", 1).put("records", array).toString().toByteArray(Charsets.UTF_8))
                atomic.finishWrite(output)
            } catch (failure: Throwable) {
                atomic.failWrite(output)
                throw failure
            }
        }.onFailure { failure ->
            AndroidAgentLogger.warnThrottled("memory_record_write_failed") {
                "Structured memory records could not be saved: type=${failure.safeLogType()}"
            }
        }
    }
}
