package ai.xiaole.app.agent.companion.creative

import android.content.Context
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/** Executes local shelf operations for exactly one host-authorized owner. */
internal class CreativeToolExecutor(
    private val owner: MemoryOwnerKey,
    private val repository: CreativeProjectRepository,
    private val writable: Boolean = false,
    private val memoryEventRecorder: suspend (MemoryOwnerKey, String, String, String, Long, Int) -> Unit =
        { _, _, _, _, _, _ -> },
) {
    constructor(context: Context, owner: MemoryOwnerKey, writable: Boolean = false) :
        this(
            owner,
            CreativeProjectRepository(context),
            writable,
            CompanionMemoryEventRepository.indexer(
                XiaoleDatabase.get(context.applicationContext),
                ai.xiaole.app.data.repository.memory.CompanionMemoryPolicyRepository(context.applicationContext)::allows,
            ),
        )

    fun execute(toolName: String, args: JSONObject): String {
        if (toolName != CreativeToolCatalog.TOOL_NAME) {
            return error("UNKNOWN_TOOL", "未知创作工具")
        }
        // The assistant's generic workspace is not an author's creative shelf.
        if (!CreativeToolCatalog.isRoleOwner(owner.value)) {
            return error("ROLE_REQUIRED", "创作书柜只对当前角色会话开放")
        }
        if (args.opt("action") !is String) {
            return error("INVALID_ACTION", "action 必须是字符串")
        }
        if (CreativeToolCatalog.isWriteAction(args) && !writable) {
            return error("READ_ONLY", "当前角色会话没有创作写入权限")
        }
        val result = try {
            when (args.optString("action").trim()) {
                "list" -> {
                    val offset = optionalInteger(args, "offset") ?: 0
                    val limit = optionalInteger(args, "limit") ?: 20
                    if (offset < 0 || limit !in 1..50) {
                        error("INVALID_PAGE", "offset 必须非负且 limit 必须在 1 到 50 之间")
                    } else {
                        repository.list(owner = owner, offset = offset, limit = limit)
                    }
                }
                "get" -> repository.get(owner, requiredProjectId(args))
                "create" -> repository.create(owner, args)
                "update" -> repository.update(
                    owner = owner,
                    projectId = requiredProjectId(args),
                    expectedVersion = expectedVersion(args),
                    patch = updatePatch(args),
                )
                "append" -> repository.append(
                    owner = owner,
                    projectId = requiredProjectId(args),
                    expectedVersion = expectedVersion(args),
                    requestId = requiredText(args, "request_id"),
                    text = requiredText(args, "text"),
                )
                else -> return error("INVALID_ACTION", "action 必须是 list、get、create、update 或 append")
            }
        } catch (_: IllegalArgumentException) {
            error("INVALID_ARGUMENT", "创作工具参数无效")
        } catch (_: Exception) {
            // Storage/JSON failures are returned without exposing local paths or exception text.
            error("STORAGE_ERROR", "本地创作书柜暂时不可用，数据未能确认保存")
        }
        if (result is JSONObject && result.optBoolean("ok")) indexMemoryEvents(toolName, args, result)
        return result.toString()
    }

    private fun indexMemoryEvents(toolName: String, args: JSONObject, result: JSONObject) {
        if (toolName != CreativeToolCatalog.TOOL_NAME) return
        val project = result.optJSONObject("project") ?: return
        val events = when (args.optString("action").trim()) {
            "create" -> listOfNotNull(CreativeMemoryEventProjector.projectCreated(project))
            "append" -> CreativeMemoryEventProjector.projectMilestones(project, args.optString("request_id"))
            else -> emptyList()
        }
        events.forEach { event ->
            recordMemoryEvent(event.eventId, event.eventType, event.content, event.occurredAt, event.importance)
        }
    }

    private fun recordMemoryEvent(
        eventId: String,
        eventType: String,
        content: String,
        occurredAt: Long,
        importance: Int,
    ) {
        try {
            runBlocking(Dispatchers.IO) {
                memoryEventRecorder(owner, eventId, eventType, content, occurredAt, importance)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private fun requiredProjectId(args: JSONObject): String {
        val raw = args.opt("project_id")
        require(raw is String) { "invalid project_id" }
        val id = raw.trim()
        require(id.isNotEmpty() && id.length <= MAX_PROJECT_ID_CHARS) { "invalid project_id" }
        return id
    }

    private fun requiredText(args: JSONObject, key: String): String {
        val raw = args.opt(key)
        require(raw is String) { "invalid $key" }
        return raw
    }

    private fun optionalInteger(args: JSONObject, key: String): Int? {
        if (!args.has(key)) return null
        val raw = args.opt(key)
        require(raw is Number && raw.toDouble().isFinite() && raw.toDouble() % 1.0 == 0.0 &&
            raw.toDouble() in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) {
            "invalid $key"
        }
        return raw.toInt()
    }

    private fun expectedVersion(args: JSONObject): Int {
        val raw = args.opt("expected_version")
        require(raw is Number && raw.toDouble().isFinite() && raw.toDouble() % 1.0 == 0.0 &&
            raw.toDouble() in 1.0..Int.MAX_VALUE.toDouble()) {
            "invalid expected_version"
        }
        return raw.toInt()
    }

    private fun updatePatch(args: JSONObject): JSONObject = JSONObject().apply {
        listOf("title", "work_type", "premise", "tone", "point_of_view", "target_chars")
            .forEach { key ->
                if (!args.has(key)) return@forEach
                val value = args.opt(key)
                if (key == "target_chars") {
                    require(value is Number) { "invalid target_chars" }
                } else {
                    require(value is String) { "invalid $key" }
                }
                put(key, value)
            }
    }

    private fun error(code: String, message: String) =
        JSONObject().put("ok", false).put("code", code).put("message", message).toString()

    private companion object {
        const val MAX_PROJECT_ID_CHARS = 80
    }
}
