/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.tool

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey

internal data class StructuredMemoryToolContext(
    val conversationId: String,
    val currentUserMessageId: String?,
    val owner: MemoryOwnerKey,
    val writable: Boolean,
    val explicitCurrentUserIntent: Boolean = false,
    val chatOperation: Boolean = true,
    val runId: String = "",
    val taskId: String = "",
    val originUserPrompt: String = "",
    val remoteReflectEventsEnabled: Boolean = false,
    val providerLocal: Boolean = false,
)
