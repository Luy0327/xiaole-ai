package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.util.AtomicFile
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.safeLogType
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 隐私对话的模型范围：允许接收隐私对话的服务商 id 集合。
 * 空集合表示不做限制；非空时，隐私对话只能用集合里的服务商。
 */
internal object AgentPrivacySettingsRepository {
    private const val FILE_NAME = "privacy_providers.json"

    private val lock = Any()
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var loaded = false
    private val mutableState = MutableStateFlow<Set<String>>(emptySet())
    val state: StateFlow<Set<String>> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            val ctx = context.applicationContext
            appContext = ctx
            if (loaded) return
            loaded = true
            mutableState.value = readLocked(ctx)
        }
    }

    fun setProviderAllowed(providerId: String, allowed: Boolean) {
        synchronized(lock) {
            val current = mutableState.value
            val next = if (allowed) current + providerId else current - providerId
            if (next == current) return
            mutableState.value = next
            persistLocked(next)
        }
    }

    /** 空集合不限；非空时只有集合中的服务商可用于隐私对话。 */
    fun isProviderAllowed(providerId: String?): Boolean {
        val allowed = mutableState.value
        return allowed.isEmpty() || (providerId != null && providerId in allowed)
    }

    private fun readLocked(context: Context): Set<String> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return emptySet()
        return runCatching {
            val array = JSONObject(AtomicFile(file).readFully().toString(Charsets.UTF_8)).optJSONArray("allowed_providers")
                ?: JSONArray()
            buildSet {
                for (index in 0 until array.length()) {
                    val id = array.optString(index).trim()
                    if (id.isNotEmpty()) add(id)
                }
            }
        }.getOrElse { failure ->
            AndroidAgentLogger.warnThrottled("privacy_provider_read_failed") {
                "Privacy provider settings unreadable: type=${failure.safeLogType()}"
            }
            emptySet()
        }
    }

    private fun persistLocked(ids: Set<String>) {
        val context = appContext ?: return
        runCatching {
            val array = JSONArray()
            ids.forEach { array.put(it) }
            val bytes = JSONObject().put("allowed_providers", array).toString().toByteArray(Charsets.UTF_8)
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
            AndroidAgentLogger.warnThrottled("privacy_provider_write_failed") {
                "Privacy provider settings could not be saved: type=${failure.safeLogType()}"
            }
        }
    }
}
