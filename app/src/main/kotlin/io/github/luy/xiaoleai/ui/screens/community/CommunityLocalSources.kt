package io.github.luy.xiaoleai.ui.screens.community

import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.roleplay.CharacterProfile
import io.github.luy.xiaoleai.agent.root.RootModuleEntry
import io.github.luy.xiaoleai.agent.skill.PLUGIN_SKILL_SOURCE
import io.github.luy.xiaoleai.data.library.CommunityItemKind
import io.github.luy.xiaoleai.data.library.CommunityLibraryState
import io.github.luy.xiaoleai.data.library.CommunityLocalItem
import io.github.luy.xiaoleai.data.library.LibraryKind
import io.github.luy.xiaoleai.data.library.LibrarySubmission
import io.github.luy.xiaoleai.data.library.SavedPrompt
import io.github.luy.xiaoleai.data.library.valueOrNull
import io.github.luy.xiaoleai.data.model.McpServerSetting
import io.github.luy.xiaoleai.ui.model.SkillItemUi

/**
 * 六类内容库与社区中心共用的本地内容来源。
 *
 * 这里只把各模块已有的本地数据投影成统一条目，不另存一份状态。
 */
internal fun localItemsFor(
    kind: CommunityItemKind,
    savedPrompts: List<SavedPrompt>,
    skills: List<SkillItemUi>,
    characters: List<CharacterProfile>,
    mcpServers: List<McpServerSetting>,
    rootModules: List<RootModuleEntry> = emptyList(),
    /** 社区目录里同类型条目的标题到社区 id；安装后的本地条目用它回链到社区详情。 */
    communityTitles: Map<String, String> = emptyMap(),
): List<CommunityLocalItem> {
    fun communityIdForTitle(title: String): String? =
        communityTitles[title.trim().lowercase()]

    return when (kind) {
        CommunityItemKind.SystemPrompt -> savedPrompts.map {
            CommunityLocalItem(
                kind = kind,
                id = it.id,
                title = it.name.ifBlank { it.body.lineSequence().firstOrNull().orEmpty() },
                summary = it.description,
                communityId = it.sourceId,
            )
        }
        CommunityItemKind.Skill -> skills.filter { it.installed }.map {
            // 安装后的 Skill id 来自 SKILL.md，与社区目录 id 不一定相同；按标题补上可关联的社区 id。
            CommunityLocalItem(
                kind = kind,
                id = it.id,
                title = it.name,
                summary = it.description,
                communityId = communityIdForTitle(it.name),
            )
        }
        CommunityItemKind.Character -> characters.map {
            CommunityLocalItem(kind = kind, id = it.id, title = it.card.name, summary = it.card.description)
        }
        CommunityItemKind.Mcp -> mcpServers.map {
            CommunityLocalItem(
                kind = kind,
                id = it.id,
                title = it.name,
                summary = it.url.ifBlank { it.stdio?.command.orEmpty() },
            )
        }
        CommunityItemKind.Plugin -> skills.filter { it.installed && it.source == PLUGIN_SKILL_SOURCE }.map {
            CommunityLocalItem(
                kind = kind,
                id = it.id,
                title = it.name,
                summary = it.description,
                communityId = communityIdForTitle(it.name),
                status = if (it.enabled) "enabled" else "disabled",
            )
        }
        CommunityItemKind.Module -> rootModules.map { module ->
            CommunityLocalItem(
                kind = kind,
                id = module.id,
                title = module.name,
                summary = module.description,
                version = module.version.ifBlank { null },
                communityId = module.communityId,
                status = module.state.name.lowercase(),
            )
        }
    }
}


/** 提示词与 Skill 仍有旧库投稿协议；其余三类等统一仓库协议。 */
internal fun submissionsFor(
    state: CommunityLibraryState,
    kind: CommunityItemKind,
): List<LibrarySubmission> = when (kind) {
    CommunityItemKind.SystemPrompt -> state.prompts.submissions.valueOrNull.orEmpty()
    CommunityItemKind.Skill -> state.skills.submissions.valueOrNull.orEmpty()
    else -> emptyList()
}

internal val CommunityItemKind.libraryKind: LibraryKind?
    get() = when (this) {
        CommunityItemKind.SystemPrompt -> LibraryKind.Prompts
        CommunityItemKind.Skill -> LibraryKind.Skills
        else -> null
    }

internal val CommunityItemKind.labelRes: Int
    get() = when (this) {
        CommunityItemKind.SystemPrompt -> R.string.community_center_kind_system_prompt
        CommunityItemKind.Skill -> R.string.community_center_kind_skill
        CommunityItemKind.Mcp -> R.string.community_center_kind_mcp
        CommunityItemKind.Character -> R.string.community_center_kind_character
        CommunityItemKind.Plugin -> R.string.community_center_kind_plugin
        CommunityItemKind.Module -> R.string.community_center_kind_module
    }
