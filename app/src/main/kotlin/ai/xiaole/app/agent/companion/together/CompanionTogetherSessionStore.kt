package ai.xiaole.app.agent.companion.together

import android.util.AtomicFile
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

internal enum class CompanionTogetherMode(val wire: String) {
    VOICE("voice"),
    WATCH("watch"),
    WORK("work"),
    ;

    companion object {
        fun fromWire(value: String): CompanionTogetherMode? = entries.firstOrNull { it.wire == value }
    }
}

internal enum class CompanionTogetherSessionState(val wire: String) {
    ACTIVE("active"),
    ENDING("ending"),
    ENDED("ended"),
    ;

    companion object {
        fun fromWire(value: String): CompanionTogetherSessionState? = entries.firstOrNull { it.wire == value }
    }
}

internal data class CompanionTogetherScope(
    val owner: MemoryOwnerKey,
    val conversationId: String,
)

internal data class CompanionTogetherSession(
    val sessionId: String,
    val mode: CompanionTogetherMode,
    val state: CompanionTogetherSessionState,
    val startedAt: Long,
    val updatedAt: Long,
    val endedAt: Long? = null,
    val goal: String = "",
    val progress: String = "",
    val currentStep: String = "",
    val mediaTitle: String = "",
    val positionSeconds: Long? = null,
    val note: String = "",
)

/** One atomic, no-backup file per owner/conversation pair. No DB schema or migration changes. */
internal class CompanionTogetherSessionStore(rootDirectory: File) {
    private val directory = File(rootDirectory, DIRECTORY_NAME)

    fun read(scope: CompanionTogetherScope): CompanionTogetherSession? = synchronized(lockFor(scope)) {
        val atomic = atomicFileFor(scope)
        val bytes = try {
            atomic.openRead().use { input ->
                val result = input.readNBytes(MAX_FILE_BYTES + 1)
                if (result.size > MAX_FILE_BYTES) throw IOException("Together session file exceeds limit")
                result
            }
        } catch (_: FileNotFoundException) {
            return@synchronized null
        }
        try {
            decode(scope, bytes.toString(Charsets.UTF_8))
        } catch (failure: org.json.JSONException) {
            throw IOException("Malformed Together session record", failure)
        }
    }

    fun write(scope: CompanionTogetherScope, session: CompanionTogetherSession) = synchronized(lockFor(scope)) {
        val atomic = atomicFileFor(scope)
        val bytes = encode(scope, session).toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_FILE_BYTES) throw IOException("Together session file exceeds limit")
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (failure: Throwable) {
            atomic.failWrite(output)
            throw failure
        }
    }

    private fun decode(scope: CompanionTogetherScope, content: String): CompanionTogetherSession {
        val json = JSONObject(content)
        if (json.optString("owner") != scope.owner.value || json.optString("conversation_id") != scope.conversationId) {
            throw IOException("Together session scope mismatch")
        }
        val mode = CompanionTogetherMode.fromWire(json.optString("mode"))
            ?: throw IOException("Invalid Together session mode")
        val state = CompanionTogetherSessionState.fromWire(json.optString("state"))
            ?: throw IOException("Invalid Together session state")
        val endedAt = if (json.isNull("ended_at")) null else json.optLong("ended_at")
        val position = if (json.isNull("position_seconds")) null else json.optLong("position_seconds")
        return CompanionTogetherSession(
            sessionId = json.optString("session_id").takeIf(String::isNotBlank)
                ?: throw IOException("Missing Together session id"),
            mode = mode,
            state = state,
            startedAt = json.optLong("started_at"),
            updatedAt = json.optLong("updated_at"),
            endedAt = endedAt,
            goal = json.optString("goal"),
            progress = json.optString("progress"),
            currentStep = json.optString("current_step"),
            mediaTitle = json.optString("media_title"),
            positionSeconds = position,
            note = json.optString("note"),
        )
    }

    private fun encode(scope: CompanionTogetherScope, session: CompanionTogetherSession): String = JSONObject()
        .put("owner", scope.owner.value)
        .put("conversation_id", scope.conversationId)
        .put("session_id", session.sessionId)
        .put("mode", session.mode.wire)
        .put("state", session.state.wire)
        .put("started_at", session.startedAt)
        .put("updated_at", session.updatedAt)
        .put("ended_at", session.endedAt ?: JSONObject.NULL)
        .put("goal", session.goal)
        .put("progress", session.progress)
        .put("current_step", session.currentStep)
        .put("media_title", session.mediaTitle)
        .put("position_seconds", session.positionSeconds ?: JSONObject.NULL)
        .put("note", session.note)
        .toString()

    private fun atomicFileFor(scope: CompanionTogetherScope): AtomicFile {
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Cannot create Together session directory")
        return AtomicFile(File(directory, "${scopeDigest(scope)}.json"))
    }

    private fun lockFor(scope: CompanionTogetherScope): Any = LOCKS.getOrPut(scopeDigest(scope)) { Any() }

    private fun scopeDigest(scope: CompanionTogetherScope): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest((scope.owner.value + "\u0000" + scope.conversationId).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val DIRECTORY_NAME = "together_companion_sessions"
        private const val MAX_FILE_BYTES = 128 * 1024
        private val LOCKS = ConcurrentHashMap<String, Any>()
    }
}
