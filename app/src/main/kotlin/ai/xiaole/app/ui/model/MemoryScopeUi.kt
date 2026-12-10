package ai.xiaole.app.ui.model

import ai.xiaole.app.agent.roleplay.RoleplayBinding
import kotlinx.serialization.json.Json

/** Management view can edit assistant facts; a current character view is intentionally read-only. */
data class MemoryScopeUi(
    val characterId: String? = null,
    val characterName: String? = null,
) {
    val isAssistant: Boolean get() = characterId == null
    val isReadOnly: Boolean get() = characterId != null

    companion object {
        val Assistant = MemoryScopeUi()
    }
}

fun memoryScopeForCurrentRoleplay(characterId: String?, characterName: String?): MemoryScopeUi? =
    characterId?.trim()
        ?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,128}")) }
        ?.let { MemoryScopeUi(characterId = it, characterName = characterName?.takeIf(String::isNotBlank)) }

fun memoryScopeFromRoleplayJson(roleplayJson: String?, characterName: String?): MemoryScopeUi? {
    val binding = roleplayJson?.takeIf(String::isNotBlank)?.let {
        runCatching { Json.decodeFromString<RoleplayBinding>(it) }.getOrNull()
    } ?: return null
    return memoryScopeForCurrentRoleplay(binding.characterId, binding.characterName.takeIf(String::isNotBlank) ?: characterName)
}
