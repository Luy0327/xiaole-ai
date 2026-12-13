/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.tool

import ai.xiaole.app.agent.memory.core.MemoryLayer
import ai.xiaole.app.agent.memory.core.MemoryLocalEmbeddingSearch
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOperation
import ai.xiaole.app.agent.memory.core.MemoryQueryIntent
import ai.xiaole.app.agent.memory.core.MemoryRecallService
import ai.xiaole.app.agent.memory.reflect.MemoryReflectRouter
import ai.xiaole.app.agent.memory.reflect.ReflectRoute
import ai.xiaole.app.agent.memory.reflect.MemoryReflectService
import ai.xiaole.app.agent.memory.reflect.ReflectStatus
import ai.xiaole.app.agent.memory.reflect.reflectService
import ai.xiaole.app.data.repository.memory.MemoryReflectCandidateRepository
import ai.xiaole.app.data.repository.memory.ReflectRef
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

internal class StructuredMemoryToolExecutor(
    private val repository: MemoryRepository,
    private val sources: MemorySourceRepository,
    private val contextInfo: StructuredMemoryToolContext,
    localEmbeddingSearch: MemoryLocalEmbeddingSearch? = null,
    routingEnabled: (MemoryOwnerKey) -> Boolean = { true },
    beforeRecall: suspend (MemoryOwnerKey) -> Unit = {},
    private val activeReflectTasks: MutableSet<ReflectTaskKey> = mutableSetOf(),
    private val reflectService: MemoryReflectService? = null,
    private val reflectCandidates: MemoryReflectCandidateRepository? = null,
) {
    private val recall = MemoryRecallService(repository, sources, routingEnabled = routingEnabled, beforeRecall = beforeRecall, localEmbeddingSearch = localEmbeddingSearch)

    suspend fun execute(toolName: String, args: JSONObject, operationKey: String = ""): String {
        if (toolName in WRITE_TOOLS && !contextInfo.writable) {
            return error("REAL_MEMORY_READ_ONLY", "角色会话的现实结构化记忆只读")
        }
        return when (toolName) {
            "memory_search" -> search(args)
            "memory_reflect" -> reflectIntent(args)
            "memory_source" -> readSource(args)
            "memory_remember" -> remember(args, operationKey)
            "memory_note" -> note(args, operationKey)
            "memory_navigate" -> navigate(args)
            "memory_forget" -> forget(args, operationKey)
            else -> error("UNKNOWN_TOOL", "未知结构化记忆工具")
        }
    }

    private suspend fun reflectIntent(args: JSONObject): String {
        if (!contextInfo.chatOperation || !contextInfo.explicitCurrentUserIntent || contextInfo.currentUserMessageId.isNullOrBlank()) {
            return error("MEMORY_REFLECT_NOT_EXPLICIT", "Reflect 需要当前聊天中的明确用户请求")
        }
        val query = args.optString("query").trim()
        if (query.isBlank() || query.length > 500) return error("MEMORY_REFLECT_QUERY_INVALID", "Reflect 查询为空或过长")
        val intent = MemoryReflectRouter.classify(contextInfo.originUserPrompt)
        if (intent.route == ReflectRoute.LIGHT_RECALL) {
            return error("MEMORY_REFLECT_NOT_NEEDED", "此问题适合使用普通记忆检索")
        }
        val key = ReflectTaskKey(contextInfo.conversationId, contextInfo.taskId.ifBlank { contextInfo.runId }, contextInfo.owner.value)
        val firstInvocation = synchronized(activeReflectTasks) { activeReflectTasks.add(key) }
        if (!firstInvocation) return error("MEMORY_REFLECT_ALREADY_USED", "本轮任务已使用过 Reflect")
        val candidateRepository = reflectCandidates ?: return error("MEMORY_REFLECT_UNAVAILABLE", "Reflect 服务当前不可用")
        val service = reflectService ?: candidateRepository.reflectService()
        val snapshot = candidateRepository.candidates(
            owner = contextInfo.owner,
            query = listOf(query, args.optString("focus"), args.optString("time_range")).filter(String::isNotBlank).joinToString(" "),
            remoteEventsConsented = contextInfo.remoteReflectEventsEnabled,
            providerLocal = contextInfo.providerLocal,
        )
        val result = service.reflect(
            snapshot = snapshot,
            query = query,
            focus = args.optString("focus").take(240),
            turnKey = contextInfo.taskId.ifBlank { contextInfo.runId },
        )
        val fallbackItems = if (result.status == ReflectStatus.INSUFFICIENT_EVIDENCE) {
            val fallback = recall.recall(
                contextInfo.conversationId,
                contextInfo.owner,
                query,
                contextItems = SEARCH_WINDOW,
            )
            JSONArray().apply {
                (fallback.core + fallback.relevant).distinctBy { it.atomId }.take(8).forEach { item ->
                    put(JSONObject()
                        .put("atom_id", item.atomId)
                        .put("revision", item.revision)
                        .put("text", item.text)
                        .put("kind", item.kind))
                }
            }
        } else {
            JSONArray()
        }
        return JSONObject()
            .put("ok", result.status == ReflectStatus.SUCCESS)
            .put("status", result.status.name.lowercase())
            .put("answer", result.answer)
            .put(
                "explanation",
                if (result.status == ReflectStatus.INSUFFICIENT_EVIDENCE) {
                    "没有足够有效证据完成综合；以下是普通记忆检索结果。"
                } else JSONObject.NULL,
            )
            .put("fallback_items", fallbackItems)
            .put("claims", JSONArray().apply {
                result.claims.forEach { claim ->
                    put(JSONObject()
                        .put("text", claim.text)
                        .put("supporting_text", claim.supportingText)
                        .put("confidence", claim.confidenceLabel)
                        .put("time_scope", claim.timeScope ?: JSONObject.NULL)
                        .put("references", JSONArray().apply {
                            claim.refs.forEach { ref ->
                                put(when (ref) {
                                    is ReflectRef.Fact -> JSONObject().put("kind", "fact").put("atom_id", ref.atomId).put("revision", ref.revision)
                                    is ReflectRef.Event -> JSONObject().put("kind", "event").put("source_id", ref.sourceId).put("occurred_at", snapshot.events.firstOrNull { it.ref == ref }?.occurredAt ?: JSONObject.NULL)
                                })
                            }
                        }))
                }
            })
            .put("route_class", intent.route.name.lowercase())
            .toString()
    }

    private suspend fun search(args: JSONObject): String {
        val query = args.optString("query").trim()
        if (query.isEmpty() || query.length > 500) return error("MEMORY_QUERY_INVALID", "查询线索为空或过长")
        val limit = args.optInt("limit", 8).coerceIn(1, 20)
        val intentValue = args.optString("intent").trim().lowercase()
        val intent = if (intentValue.isEmpty()) null else MemoryQueryIntent.fromWire(intentValue)
            ?: return error("MEMORY_INTENT_INVALID", "记忆召回意图无效")
        val layerFilter = args.optString("layer").trim().lowercase()
            .takeIf { it.isNotEmpty() && it != "any" }
            ?.let { value -> MemoryLayer.entries.firstOrNull { it.wireName == value } }
            ?: if (args.optString("layer").isBlank() || args.optString("layer") == "any") null
            else return error("MEMORY_LAYER_INVALID", "记忆层级无效")
        // 游标分页需要比单页更大的候选窗口，否则第一页之后就没有内容可翻。
        val result = recall.recall(
            contextInfo.conversationId,
            contextInfo.owner,
            query,
            contextItems = SEARCH_WINDOW,
            intent = intent,
        )
        val kindFilter = args.optString("kind").trim().lowercase().takeIf { it.isNotEmpty() && it != "any" }
        val cursor = args.optString("cursor").trim().takeIf { it.isNotEmpty() }
        val all = (result.core + result.relevant)
            .distinctBy { it.atomId }
            .filter { kindFilter == null || it.kind == kindFilter }
            .filter { layerFilter == null || it.layer == layerFilter }
        val windowed = if (cursor == null) {
            all
        } else {
            val index = all.indexOfFirst { it.atomId == cursor }
            if (index < 0) return error("MEMORY_CURSOR_INVALID", "游标不在当前结果中，请重新搜索")
            all.drop(index + 1)
        }
        val items = windowed.take(limit)
        val nextCursor = if (windowed.size > items.size) items.lastOrNull()?.atomId else null
        return JSONObject()
            .put("ok", true)
            .put("items", JSONArray().apply {
                items.forEach { item ->
                    put(JSONObject()
                        .put("atom_id", item.atomId)
                        .put("revision", item.revision)
                        .put("text", item.text)
                        .put("occurred_at", item.occurredAt ?: JSONObject.NULL)
                        .put("kind", item.kind)
                        .put("layer", item.layer.wireName)
                        .put("score", item.score))
                }
            })
            .put("next_cursor", nextCursor ?: JSONObject.NULL)
            .put("recall_trace", JSONObject()
                .put("intent", result.trace.intent.wireName)
                .put("ordered_layers", JSONArray().apply { result.trace.orderedLayers.forEach { put(it.wireName) } })
                .put("keyword_candidate_count", result.trace.keywordCandidateCount)
                .put("vector_candidate_count", result.trace.vectorCandidateCount)
                .put("routing_enabled", result.trace.routingEnabled)
                .put("comparison_selected", JSONArray().apply {
                    result.trace.comparisonSelected.forEach { item ->
                        put(JSONObject().put("atom_id", item.atomId).put("layer", item.layer.wireName).put("score", item.score))
                    }
                }))
            .toString()
    }

    private suspend fun readSource(args: JSONObject): String {
        val atomId = args.optString("atom_id").takeIf(String::isNotBlank)
            ?: return error("MEMORY_ATOM_REQUIRED", "缺少 atom_id")
        val revision = args.optInt("revision", 0).takeIf { it > 0 }
            ?: return error("MEMORY_REVISION_REQUIRED", "缺少有效 revision")
        val maxChars = args.optInt("max_chars", DEFAULT_SOURCE_CHARS).coerceIn(100, MAX_SOURCE_CHARS)
        val atom = repository.atom(contextInfo.owner, atomId)
            ?: return error("MEMORY_NOT_FOUND", "记忆不存在")
        if (revision > atom.revision) return error("MEMORY_CONFLICT", "记忆版本不存在，请重新搜索")
        val snippets = JSONArray()
        var remaining = maxChars
        for (evidence in repository.evidence(contextInfo.owner, atomId, revision)) {
            if (remaining <= 0) break
            val source = sources.readSource(contextInfo.owner, evidence.sourceId) ?: continue
            val start = evidence.start.coerceIn(0, source.content.length)
            val end = evidence.end.coerceIn(start, source.content.length)
            val content = source.content.substring(start, end).take(remaining)
            if (content.isBlank()) continue
            snippets.put(JSONObject()
                .put("source_id", source.sourceId)
                .put("speaker", source.speaker)
                .put("source_type", source.sourceType)
                .put("occurred_at", source.occurredAt ?: JSONObject.NULL)
                .put("text", content))
            remaining -= content.length
        }
        return JSONObject().put("ok", true).put("sources", snippets).toString()
    }

    private suspend fun remember(args: JSONObject, operationKey: String): String {
        val explicitSource = args.optString("source_message_id").takeIf(String::isNotBlank)
        val currentSource = contextInfo.currentUserMessageId?.takeIf(String::isNotBlank)
        val sourceId = when {
            explicitSource != null -> sources.captureMessage(contextInfo.conversationId, explicitSource)
            currentSource != null -> sources.captureMessage(contextInfo.conversationId, currentSource)
            else -> sources.captureLatestUserMessage(contextInfo.conversationId)
        } ?: return error("MEMORY_SOURCE_REQUIRED", "当前会话没有可引用的用户消息来源")
        val source = sources.readSource(contextInfo.owner, sourceId)
            ?: return error("MEMORY_SOURCE_UNAVAILABLE", "用户消息来源不属于当前角色")
        if (source.speaker != "user") {
            return error("MEMORY_SOURCE_KIND", "现实记忆只能以用户原话作为写入证据")
        }
        return rememberWithSource(args, sourceId, operationKey)
    }

    private suspend fun rememberWithSource(args: JSONObject, sourceId: String, operationKey: String): String {
        val request = MemoryWriteRequest(
            owner = contextInfo.owner,
            subject = args.requiredText("subject"),
            predicate = args.requiredText("predicate"),
            objectText = args.requiredText("object"),
            representation = args.requiredText("representation"),
            confidence = args.optDouble("confidence", 1.0).coerceIn(0.0, 1.0),
            importance = args.optInt("importance", 50).coerceIn(0, 100),
            pinned = args.optBoolean("pinned", false),
            singleValue = args.optBoolean("single_value", false),
            factKey = args.optString("fact_key").takeIf(String::isNotBlank),
            operation = if (args.optString("operation") == "correct") MemoryOperation.CORRECT else MemoryOperation.ADD,
            targetAtomId = args.optString("target_atom_id").takeIf(String::isNotBlank),
            expectedRevision = args.optInt("expected_revision").takeIf { it > 0 },
            operationKey = operationKey,
            sourceIds = listOf(sourceId),
            memoryKind = args.optString("memory_kind").trim().lowercase()
                .takeIf { it == "fact" || it == "experience" } ?: "fact",
        )
        return writeResult(repository.write(request))
    }

    private suspend fun navigate(args: JSONObject): String {
        val atomId = args.optString("atom_id").takeIf(String::isNotBlank)
            ?: return error("MEMORY_ATOM_REQUIRED", "缺少 atom_id")
        val limit = args.optInt("limit", 5).coerceIn(1, 20)
        val atoms = repository.activeAtoms(contextInfo.owner)
        val seed = atoms.firstOrNull { it.atomId == atomId }
            ?: return error("MEMORY_NOT_FOUND", "记忆不存在或不属于当前角色")
        val related = ai.xiaole.app.agent.memory.core.MemoryVectorRetriever
            .search(seed.representation, atoms.filter { it.atomId != atomId }, limit)
        return JSONObject()
            .put("ok", true)
            .put("seed", JSONObject()
                .put("atom_id", seed.atomId)
                .put("revision", seed.revision)
                .put("text", seed.representation))
            .put("items", JSONArray().apply {
                related.forEach { (atom, score) ->
                    put(JSONObject()
                        .put("atom_id", atom.atomId)
                        .put("revision", atom.revision)
                        .put("text", atom.representation)
                        .put("kind", atom.memoryKind)
                        .put("score", score))
                }
            })
            .toString()
    }

    private suspend fun note(args: JSONObject, operationKey: String): String {
        val text = args.optString("text").trim()
        if (text.isEmpty() || text.length > 2_000) {
            return error("MEMORY_NOTE_INVALID", "笔记为空或过长")
        }
        val sourceId = currentUserSource() ?: return error("MEMORY_SOURCE_REQUIRED", "当前会话没有可引用的用户消息来源")
        val source = sources.readSource(contextInfo.owner, sourceId)
            ?: return error("MEMORY_SOURCE_UNAVAILABLE", "用户消息来源不属于当前角色")
        if (source.speaker != "user") {
            return error("MEMORY_SOURCE_KIND", "软笔记只能以用户原话作为证据")
        }
        return writeResult(
            repository.write(
                MemoryWriteRequest(
                    owner = contextInfo.owner,
                    subject = "user",
                    predicate = "note",
                    objectText = text,
                    representation = text,
                    confidence = 1.0,
                    importance = args.optInt("importance", 40).coerceIn(0, 100),
                    operationKey = operationKey,
                    sourceIds = listOf(sourceId),
                    memoryKind = "note",
                    salience = 0.35,
                    durability = "transient",
                ),
            ),
        )
    }

    private suspend fun currentUserSource(): String? {
        val explicitSource = contextInfo.currentUserMessageId?.takeIf(String::isNotBlank)
        return if (explicitSource != null) {
            sources.captureMessage(contextInfo.conversationId, explicitSource)
        } else {
            sources.captureLatestUserMessage(contextInfo.conversationId)
        }
    }

    private fun writeResult(result: MemoryWriteResult): String = when (result) {
            is MemoryWriteResult.Committed -> JSONObject()
                .put("ok", true)
                .put("state", "committed")
                .put("atom_id", result.atom.atomId)
                .put("revision", result.atom.revision)
                .toString()
            is MemoryWriteResult.Replayed -> JSONObject()
                .put("ok", true)
                .put("state", "committed")
                .put("atom_id", result.atomId)
                .put("revision", result.revision)
                .put("replayed", true)
                .toString()
            is MemoryWriteResult.Pending -> JSONObject()
                .put("ok", true)
                .put("state", "pending")
                .put("proposal_id", result.proposalId)
                .toString()
            is MemoryWriteResult.Rejected -> error(result.code, result.message)
    }

    private suspend fun forget(args: JSONObject, operationKey: String): String {
        val atomId = args.optString("atom_id").takeIf(String::isNotBlank)
            ?: return error("MEMORY_ATOM_REQUIRED", "缺少 atom_id")
        val revision = args.optInt("expected_revision", 0).takeIf { it > 0 }
            ?: return error("MEMORY_REVISION_REQUIRED", "缺少有效 expected_revision")
        val forgotten = repository.forget(contextInfo.owner, atomId, revision, operationKey)
        return if (forgotten) {
            JSONObject().put("ok", true).put("state", "retracted").toString()
        } else {
            error("MEMORY_CONFLICT", "记忆不存在或版本已变化，请先重新搜索")
        }
    }

    private fun error(code: String, message: String): String =
        JSONObject().put("ok", false).put("code", code).put("message", message).toString()

    private fun JSONObject.requiredText(name: String): String =
        optString(name).trim().takeIf(String::isNotEmpty)
            ?: throw IllegalArgumentException("缺少 $name")

    companion object {
        // Reflect is read-only in storage but must be unavailable in read-only roleplay scope per invocation policy.
        val WRITE_TOOLS = setOf("memory_remember", "memory_note", "memory_forget", "memory_reflect")
        private const val SEARCH_WINDOW = 20
        private const val DEFAULT_SOURCE_CHARS = 2_400
        private const val MAX_SOURCE_CHARS = 8_000
    }
}

internal data class ReflectTaskKey(val conversationId: String, val taskId: String, val ownerKey: String)
