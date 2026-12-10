package ai.xiaole.app.agent.companion.together

import android.content.Context
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.companion.CompanionLifeEventEntity
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Native log-only session workflow; it never invokes voice, camera, playback, or device actions. */
internal class CompanionTogetherService(
    private val store: CompanionTogetherSessionStore,
    private val growthRecorder: suspend (MemoryOwnerKey, String, String, Int, Long) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
    private val memoryEventRecorder: suspend (MemoryOwnerKey, String, String, String, Long, Int) -> Unit =
        { _, _, _, _, _, _ -> },
) {
    suspend fun execute(scope: CompanionTogetherScope, args: JSONObject): String {
        val action = args.optString("action").trim().lowercase()
        if (action !in ACTIONS) return error("ACTION_INVALID", "action 必须是 begin、status、update 或 end")
        if (scope.owner.value.isBlank() || scope.conversationId.isBlank() || scope.conversationId.length > MAX_SCOPE_CHARS) {
            return error("SCOPE_INVALID", "缺少有效的角色或会话归属")
        }
        return mutexFor(scope).withLock {
            try {
                when (action) {
                    "begin" -> begin(scope, args)
                    "status" -> status(scope, args)
                    "update" -> update(scope, args)
                    "end" -> end(scope, args)
                    else -> error("ACTION_INVALID", "action 无效")
                }
            } catch (exception: kotlinx.coroutines.CancellationException) {
                throw exception
            } catch (exception: TogetherValidationException) {
                error(exception.code, exception.message ?: "参数无效")
            } catch (exception: IOException) {
                error("STORE_FAILED", "共同活动记录暂时无法保存")
            } catch (exception: Exception) {
                error("OPERATION_FAILED", "共同活动记录暂时无法完成；可再次尝试结束记录")
            }
        }
    }

    private fun validateModeFields(mode: CompanionTogetherMode, args: JSONObject) {
        when (mode) {
            CompanionTogetherMode.VOICE -> {
                if (args.has("goal") || args.has("current_step") || args.has("media_title") || args.has("position_seconds")) {
                    throw TogetherValidationException("ARGUMENT_INVALID", "voice 模式仅接受 progress 和 note")
                }
            }
            CompanionTogetherMode.WATCH -> {
                if (args.has("goal") || args.has("current_step")) {
                    throw TogetherValidationException("ARGUMENT_INVALID", "watch 模式仅接受 media_title、position_seconds、progress 和 note")
                }
            }
            CompanionTogetherMode.WORK -> {
                if (args.has("media_title") || args.has("position_seconds")) {
                    throw TogetherValidationException("ARGUMENT_INVALID", "work 模式仅接受 goal、current_step、progress 和 note")
                }
            }
        }
    }

    private fun validateSessionModeFields(session: CompanionTogetherSession, args: JSONObject) {
        validateModeFields(session.mode, args)
    }

    private fun begin(scope: CompanionTogetherScope, args: JSONObject): String {
        val mode = CompanionTogetherMode.fromWire(args.optString("mode").trim().lowercase())
            ?: return error("MODE_INVALID", "begin 需要 voice、watch 或 work 模式")
        validateModeFields(mode, args)
        val current = store.read(scope)
        if (current != null && current.state != CompanionTogetherSessionState.ENDED) {
            return success("begin", current, reused = true)
        }
        val now = clock()
        val sessionId = idFactory().take(MAX_ID_CHARS)
        if (sessionId.isBlank()) return error("SESSION_ID_INVALID", "无法生成共同活动记录 ID")
        val session = CompanionTogetherSession(
            sessionId = sessionId,
            mode = mode,
            state = CompanionTogetherSessionState.ACTIVE,
            startedAt = now,
            updatedAt = now,
            goal = optionalText(args, "goal", MAX_GOAL_CHARS),
            progress = optionalText(args, "progress", MAX_PROGRESS_CHARS),
            currentStep = optionalText(args, "current_step", MAX_STEP_CHARS),
            mediaTitle = optionalText(args, "media_title", MAX_TITLE_CHARS),
            positionSeconds = optionalPosition(args),
            note = optionalText(args, "note", MAX_NOTE_CHARS),
        )
        store.write(scope, session)
        return success("begin", session, reused = false)
    }

    private fun status(scope: CompanionTogetherScope, args: JSONObject): String {
        val session = store.read(scope)
        if (session == null || session.state == CompanionTogetherSessionState.ENDED) {
            return JSONObject().put("ok", true).put("action", "status").put("active", false)
                .put("record_only", true).put("external_action_performed", false).toString()
        }
        val requestedId = args.optString("session_id").trim()
        if (requestedId.isNotEmpty() && requestedId != session.sessionId) {
            return error("SESSION_NOT_FOUND", "当前会话中找不到该共同活动记录")
        }
        return success("status", session, reused = true)
    }

    private fun update(scope: CompanionTogetherScope, args: JSONObject): String {
        val session = findSession(scope, args) ?: return error("SESSION_NOT_FOUND", "当前会话中找不到该共同活动记录")
        if (session.state != CompanionTogetherSessionState.ACTIVE) {
            return error("SESSION_NOT_ACTIVE", "只有进行中的记录可以更新")
        }
        validateSessionModeFields(session, args)
        val next = applyOptionalUpdates(session, args).copy(updatedAt = clock())
        store.write(scope, next)
        return success("update", next, reused = false)
    }

    private suspend fun end(scope: CompanionTogetherScope, args: JSONObject): String {
        val session = findSession(scope, args) ?: return error("SESSION_NOT_FOUND", "当前会话中找不到该共同活动记录")
        if (session.state == CompanionTogetherSessionState.ENDED) {
            recordMemoryEvent(scope, session, session.endedAt ?: session.updatedAt)
            return success("end", session, reused = true)
        }
        val now = clock()
        if (session.state == CompanionTogetherSessionState.ACTIVE) validateSessionModeFields(session, args)
        val ending = if (session.state == CompanionTogetherSessionState.ACTIVE) {
            applyOptionalUpdates(session, args).copy(
                state = CompanionTogetherSessionState.ENDING,
                updatedAt = now,
            ).also { store.write(scope, it) }
        } else {
            session
        }
        // Stable event identity makes recovery from an interrupted end idempotent.
        growthRecorder(
            scope.owner,
            eventId(scope, ending.sessionId),
            activitySummary(ending),
            END_IMPORTANCE,
            ending.updatedAt,
        )
        recordMemoryEvent(scope, ending, ending.updatedAt)
        val endedAt = ending.endedAt ?: ending.updatedAt
        val ended = ending.copy(state = CompanionTogetherSessionState.ENDED, updatedAt = now, endedAt = endedAt)
        store.write(scope, ended)
        return success("end", ended, reused = session.state != CompanionTogetherSessionState.ACTIVE)
    }

    private suspend fun recordMemoryEvent(scope: CompanionTogetherScope, session: CompanionTogetherSession, occurredAt: Long) {
        try {
            memoryEventRecorder(
                scope.owner,
                eventId(scope, session.sessionId),
                "together",
                activitySummary(session),
                occurredAt,
                END_IMPORTANCE,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private fun findSession(scope: CompanionTogetherScope, args: JSONObject): CompanionTogetherSession? {
        val requested = args.optString("session_id").trim()
        if (requested.isEmpty() || requested.length > MAX_ID_CHARS) return null
        val session = store.read(scope) ?: return null
        return session.takeIf { it.sessionId == requested }
    }

    private fun applyOptionalUpdates(
        session: CompanionTogetherSession,
        args: JSONObject,
    ): CompanionTogetherSession = session.copy(
        goal = if (args.has("goal")) requiredText(args, "goal", MAX_GOAL_CHARS) else session.goal,
        progress = if (args.has("progress")) requiredText(args, "progress", MAX_PROGRESS_CHARS) else session.progress,
        currentStep = if (args.has("current_step")) requiredText(args, "current_step", MAX_STEP_CHARS) else session.currentStep,
        mediaTitle = if (args.has("media_title")) requiredText(args, "media_title", MAX_TITLE_CHARS) else session.mediaTitle,
        positionSeconds = if (args.has("position_seconds")) requiredPosition(args) else session.positionSeconds,
        note = if (args.has("note")) requiredText(args, "note", MAX_NOTE_CHARS) else session.note,
    )

    private fun success(action: String, session: CompanionTogetherSession, reused: Boolean): String =
        JSONObject()
            .put("ok", true)
            .put("action", action)
            .put("active", session.state == CompanionTogetherSessionState.ACTIVE)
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
            .put("reused", reused)
            .put("record_only", true)
            .put("external_action_performed", false)
            .toString()

    private fun activitySummary(session: CompanionTogetherSession): String = buildString {
        append("共同活动记录（")
        append(when (session.mode) {
            CompanionTogetherMode.VOICE -> "语音"
            CompanionTogetherMode.WATCH -> "观影"
            CompanionTogetherMode.WORK -> "协作"
        })
        append("；仅记录，未验证实际活动）")
        session.goal.takeIf(String::isNotBlank)?.let { append("；目标：").append(it) }
        session.currentStep.takeIf(String::isNotBlank)?.let { append("；步骤：").append(it) }
        session.progress.takeIf(String::isNotBlank)?.let { append("；进度：").append(it) }
        session.mediaTitle.takeIf(String::isNotBlank)?.let { append("；内容：").append(it) }
        session.positionSeconds?.let { append("；记录位置：").append(it).append(" 秒") }
        session.note.takeIf(String::isNotBlank)?.let { append("；备注：").append(it) }
    }.take(MAX_SUMMARY_CHARS)

    private fun optionalText(args: JSONObject, key: String, max: Int): String =
        if (!args.has(key) || args.isNull(key)) "" else requiredText(args, key, max)

    private fun requiredText(args: JSONObject, key: String, max: Int): String {
        val raw = args.opt(key)
        if (raw !is String) throw TogetherValidationException("ARGUMENT_INVALID", "$key 必须是文本")
        val value = raw.trim()
        if (value.length > max) throw TogetherValidationException("ARGUMENT_INVALID", "$key 超过 $max 个字符")
        return value
    }

    private fun optionalPosition(args: JSONObject): Long? =
        if (!args.has("position_seconds") || args.isNull("position_seconds")) null else requiredPosition(args)

    private fun requiredPosition(args: JSONObject): Long {
        val raw = args.opt("position_seconds")
        if (raw !is Number) throw TogetherValidationException("ARGUMENT_INVALID", "position_seconds 必须是整数")
        val number = raw.toDouble()
        if (!number.isFinite() || number % 1.0 != 0.0 || number < 0 || number > MAX_POSITION_SECONDS) {
            throw TogetherValidationException("ARGUMENT_INVALID", "position_seconds 必须在 0 到 $MAX_POSITION_SECONDS 之间")
        }
        return number.toLong()
    }

    private fun error(code: String, message: String): String =
        JSONObject().put("ok", false).put("code", code).put("message", message).toString()

    private fun mutexFor(scope: CompanionTogetherScope): Mutex = mutexes.getOrPut(scopeDigest(scope)) { Mutex() }

    private fun scopeDigest(scope: CompanionTogetherScope): String = MessageDigest.getInstance("SHA-256")
        .digest((scope.owner.value + "\u0000" + scope.conversationId).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private fun eventId(scope: CompanionTogetherScope, sessionId: String): String {
        val identity = scope.owner.value + "\u0000" + scope.conversationId + "\u0000" + sessionId
        val digest = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
        return "together-" + digest.take(24).joinToString("") { "%02x".format(it) }
    }

    private class TogetherValidationException(val code: String, message: String) : IllegalArgumentException(message)

    companion object {
        private const val MAX_SCOPE_CHARS = 256
        private const val MAX_ID_CHARS = 64
        private const val MAX_GOAL_CHARS = 500
        private const val MAX_PROGRESS_CHARS = 600
        private const val MAX_STEP_CHARS = 360
        private const val MAX_TITLE_CHARS = 180
        private const val MAX_NOTE_CHARS = 500
        private const val MAX_SUMMARY_CHARS = 500
        private const val MAX_POSITION_SECONDS = 604_800L
        private const val END_IMPORTANCE = 30
        private val ACTIONS = setOf("begin", "status", "update", "end")
        private val mutexes = ConcurrentHashMap<String, Mutex>()

        fun get(context: Context): CompanionTogetherService {
            val app = context.applicationContext
            val database = XiaoleDatabase.get(app)
            return CompanionTogetherService(
                store = CompanionTogetherSessionStore(File(app.noBackupFilesDir, "companion")),
                growthRecorder = { owner, eventId, summary, importance, occurredAt ->
                    database.companionGrowthDao().insertEvent(
                        CompanionLifeEventEntity(
                            eventId = eventId,
                            ownerKey = owner.value,
                            kind = "together",
                            summary = summary,
                            importance = importance,
                            occurredAt = occurredAt,
                            metadataJson = JSONObject().put("source", "companion_together_session").toString(),
                        ),
                    )
                },
                memoryEventRecorder = ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepository.indexer(
                    database,
                    ai.xiaole.app.data.repository.memory.CompanionMemoryPolicyRepository(app)::allows,
                ),
            )
        }
    }
}
