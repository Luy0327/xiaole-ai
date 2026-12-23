package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.util.AtomicFile
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.safeLogType
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * 小乐的自我认识：用户可查看、可纠正的一段文本（身份、关系、能力、局限、目标）。
 * 保存在 filesDir/self_identity.json，随非角色对话的系统上下文发送。
 */
internal object AgentIdentityRepository {
    private const val FILE_NAME = "self_identity.json"
    const val MAX_CHARS = 4_000

    private val lock = Any()
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var loaded = false
    private val mutableState = MutableStateFlow("")
    val state: StateFlow<String> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            val ctx = context.applicationContext
            appContext = ctx
            if (loaded) return
            loaded = true
            mutableState.value = readLocked(ctx)
        }
    }

    fun update(text: String) {
        synchronized(lock) {
            val next = text.trim().take(MAX_CHARS)
            if (next == mutableState.value) return
            mutableState.value = next
            persistLocked(next)
        }
    }

    private fun readLocked(context: Context): String {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return ""
        return runCatching {
            JSONObject(AtomicFile(file).readFully().toString(Charsets.UTF_8)).optString("text").take(MAX_CHARS)
        }.getOrElse { failure ->
            AndroidAgentLogger.warnThrottled("self_identity_read_failed") {
                "Self identity unreadable: type=${failure.safeLogType()}"
            }
            ""
        }
    }

    private fun persistLocked(text: String) {
        val context = appContext ?: return
        runCatching {
            val bytes = JSONObject().put("text", text).toString().toByteArray(Charsets.UTF_8)
            val atomic = AtomicFile(File(context.filesDir, FILE_NAME))
            val output = atomic.startWrite()
            try {
                output.write(bytes)
                atomic.finishWrite(output)
            } catch (failure: Throwable) {
                atomic.failWrite(output)
                throw failure
            }
        }.onFailure { failure ->
            AndroidAgentLogger.warnThrottled("self_identity_write_failed") {
                "Self identity could not be saved: type=${failure.safeLogType()}"
            }
        }
    }
}
