/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

import android.content.Context
import ai.xiaole.app.agent.memory.people.MemoryPersonCard
import ai.xiaole.app.data.repository.memory.MemoryPersonRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import ai.xiaole.app.data.repository.memory.CompanionMemoryPolicyRepository
import ai.xiaole.app.data.repository.memory.MemoryEmbeddingModelRepository

internal object StructuredMemoryRuntime {
    data class RunContext(
        val stable: StructuredMemoryContext,
        val dynamicUserMessageBlock: String,
    )

    val disabled = RunContext(
        stable = StructuredMemoryContext(systemBlock = "", userMessageBlock = ""),
        dynamicUserMessageBlock = "",
    )

    suspend fun recallForRun(
        context: Context,
        conversationId: String,
        owner: MemoryOwnerKey,
        query: String,
        writable: Boolean,
    ): RunContext {
        if (conversationId.isBlank()) return disabled
        val repository = MemoryRepository.get(context.applicationContext)
        val sources = MemorySourceRepository.get(context.applicationContext)
        val policy = CompanionMemoryPolicyRepository(context.applicationContext)
        val result = MemoryRecallService(
            repository = repository,
            sources = sources,
            localEmbeddingSearch = MemoryEmbeddingModelRepository.get(context.applicationContext),
            routingEnabled = policy::isLayeredRecallEnabled,
            beforeRecall = { recallOwner ->
                policy.maintain(recallOwner, sources, repository)
            },
        ).recall(
            conversationId = conversationId,
            owner = owner,
            query = query,
        )
        try {
            repository.recordInjections(
                owner = owner,
                conversationId = conversationId,
                query = query,
                core = result.core,
                relevant = result.relevant,
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // 注入日志失败不能阻断对话。
        }
        val person = MemoryPersonRepository.get(context.applicationContext).get(owner)
        val personCard = person?.let {
            MemoryPersonCard.build(it, result.core.map { fact -> fact.text })
        }.orEmpty()
        val built = StructuredMemoryPrompt.build(owner, writable, result, personCard)
        val stableContext = StructuredMemoryContext(
            systemBlock = built.systemBlock,
            userMessageBlock = "",
        )
        val pinned = StructuredMemoryPins.contextFor(
            conversationId = conversationId,
            owner = owner,
            version = "${result.revision}:${person?.updatedAt ?: 0L}",
            context = stableContext,
        )
        return RunContext(pinned, built.userMessageBlock)
    }
}
