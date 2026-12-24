package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.util.AtomicFile
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.AppStrings
import io.github.luy.xiaoleai.core.safeLogType
import io.github.luy.xiaoleai.data.model.RequestTaskRecord
import io.github.luy.xiaoleai.data.model.RequestTaskStatus
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 普通对话请求的任务记录：任务标识就是 runId，标题取用户请求的第一行。
 * 带持续目标的会话不写这里（目标本身已经是任务），角色会话也不写。
 * 文件在 filesDir/request_tasks.json，进程重启后保留；重启时仍标为进行中的记录视为已停止。
 */
internal object RequestTaskRepository {
    private const val FILE_NAME = "request_tasks.json"
    private const val MAX_RECORDS = 200
    private const val MAX_TITLE_CHARS = 80
    private const val MAX_DETAIL_CHARS = 160
    private const val MAX_PROMPT_CHARS = 4_000

    private val lock = Any()
    @Volatile
    private var appContext: Context? = null
    private var loaded = false
    private var records: List<RequestTaskRecord> = emptyList()
    private val mutableState = MutableStateFlow<List<RequestTaskRecord>>(emptyList())
    val state: StateFlow<List<RequestTaskRecord>> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            val ctx = context.applicationContext
            appContext = ctx
            if (loaded) return
            loaded = true
            val stored = readLocked(ctx)
            val now = System.currentTimeMillis()
            val next = stored.map { record ->
                if (record.status == RequestTaskStatus.RUNNING) {
                    record.copy(status = RequestTaskStatus.STOPPED, updatedAtMs = now)
                } else {
                    record
                }
            }
            records = next
            if (next != stored) persistLocked(ctx)
            mutableState.value = records
        }
    }

    /** 用户发出普通对话请求时登记任务；同一 runId 再次登记会替换旧记录。 */
    fun start(
        runId: String,
        conversationId: String,
        prompt: String,
        executionDeviceId: String? = null,
        executionDeviceName: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            val ctx = appContext ?: return
            val title = prompt.trim().lineSequence().firstOrNull().orEmpty()
                .take(MAX_TITLE_CHARS)
                .ifBlank { AppStrings.get(R.string.conversation_unnamed, "未命名") }
            val record = RequestTaskRecord(
                id = runId,
                conversationId = conversationId,
                title = title,
                status = RequestTaskStatus.RUNNING,
                detail = "",
                prompt = prompt.trim().take(MAX_PROMPT_CHARS),
                executionDeviceId = executionDeviceId?.trim()?.takeIf { it.isNotEmpty() },
                executionDeviceName = executionDeviceName?.trim()?.takeIf { it.isNotEmpty() },
                createdAtMs = now,
                updatedAtMs = now,
            )
            records = (listOf(record) + records.filterNot { it.id == runId }).take(MAX_RECORDS)
            persistLocked(ctx)
            mutableState.value = records
        }
    }

    /** 运行结束时更新任务状态；没有登记过的 runId（压缩、改写等）不做任何事。 */
    fun finish(
        runId: String,
        ok: Boolean,
        stopped: Boolean,
        error: String?,
        resultPreview: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            val ctx = appContext ?: return
            val record = records.firstOrNull { it.id == runId } ?: return
            val status = when {
                stopped -> RequestTaskStatus.STOPPED
                ok -> RequestTaskStatus.DONE
                else -> RequestTaskStatus.FAILED
            }
            val updated = record.copy(
                status = status,
                detail = error.orEmpty().trim().take(MAX_DETAIL_CHARS),
                resultPreview = resultPreview.orEmpty().trim().replace(Regex("\\s+"), " ").take(MAX_DETAIL_CHARS),
                durationMs = if (now >= record.createdAtMs) now - record.createdAtMs else 0L,
                updatedAtMs = now,
            )
            records = records.map { if (it.id == runId) updated else it }
            persistLocked(ctx)
            mutableState.value = records
        }
    }

    /** 整库恢复时替换全部任务记录；恢复进来的进行中记录按已停止处理。 */
    fun replaceAll(records: List<RequestTaskRecord>, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val ctx = appContext ?: return
            this.records = records.take(MAX_RECORDS).map { record ->
                if (record.status == RequestTaskStatus.RUNNING) {
                    record.copy(status = RequestTaskStatus.STOPPED, updatedAtMs = now)
                } else {
                    record
                }
            }
            persistLocked(ctx)
            mutableState.value = this.records
        }
    }

    private fun readLocked(context: Context): List<RequestTaskRecord> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return emptyList()
        val text = runCatching { AtomicFile(file).readFully().toString(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONObject(text).optJSONArray("tasks") ?: JSONArray()
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val status = RequestTaskStatus.fromWire(item.optString("status")) ?: continue
                    val id = item.optString("id")
                    val conversationId = item.optString("conversation_id")
                    if (id.isEmpty() || conversationId.isEmpty()) continue
                    add(
                        RequestTaskRecord(
                            id = id,
                            conversationId = conversationId,
                            title = item.optString("title"),
                            status = status,
                            detail = item.optString("detail"),
                            prompt = item.optString("prompt"),
                            resultPreview = item.optString("result_preview"),
                            durationMs = item.optLong("duration_ms", 0),
                            executionDeviceId = item.optString("execution_device_id").takeIf { it.isNotBlank() },
                            executionDeviceName = item.optString("execution_device_name").takeIf { it.isNotBlank() },
                            createdAtMs = item.optLong("created_at_ms"),
                            updatedAtMs = item.optLong("updated_at_ms"),
                        ),
                    )
                }
            }
        }.getOrElse { failure ->
            AndroidAgentLogger.warnThrottled("request_task_read_failed") {
                "Request task records unreadable: type=${failure.safeLogType()}"
            }
            emptyList()
        }
    }

    private fun persistLocked(context: Context) {
        runCatching {
            val array = JSONArray()
            records.forEach { record ->
                array.put(
                    JSONObject()
                        .put("id", record.id)
                        .put("conversation_id", record.conversationId)
                        .put("title", record.title)
                        .put("status", record.status.wire)
                        .put("detail", record.detail)
                        .put("prompt", record.prompt)
                        .put("result_preview", record.resultPreview)
                        .put("duration_ms", record.durationMs)
                        .put("execution_device_id", record.executionDeviceId)
                        .put("execution_device_name", record.executionDeviceName)
                        .put("created_at_ms", record.createdAtMs)
                        .put("updated_at_ms", record.updatedAtMs),
                )
            }
            val file = File(context.filesDir, FILE_NAME)
            val atomic = AtomicFile(file)
            val output = atomic.startWrite()
            try {
                output.write(JSONObject().put("version", 1).put("tasks", array).toString().toByteArray(Charsets.UTF_8))
                atomic.finishWrite(output)
            } catch (failure: Throwable) {
                atomic.failWrite(output)
                throw failure
            }
        }.onFailure { failure ->
            AndroidAgentLogger.warnThrottled("request_task_write_failed") {
                "Request task records could not be saved: type=${failure.safeLogType()}"
            }
        }
    }
}
