/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

import org.json.JSONObject

internal data class MemoryOwnerKey(val value: String) {
    companion object {
        val Assistant = MemoryOwnerKey("assistant")

        fun character(characterId: String): MemoryOwnerKey = MemoryOwnerKey("character:$characterId")
    }
}

internal object MemoryOwners {
    fun forRoleplayJson(roleplayJson: String?): MemoryOwnerKey {
        if (roleplayJson.isNullOrBlank()) return MemoryOwnerKey.Assistant
        return runCatching {
            val id = JSONObject(roleplayJson).optString("characterId").trim()
            if (id.isEmpty()) MemoryOwnerKey.Assistant else MemoryOwnerKey.character(id)
        }.getOrDefault(MemoryOwnerKey.Assistant)
    }

    fun storageKey(owner: MemoryOwnerKey): String = owner.value
}
