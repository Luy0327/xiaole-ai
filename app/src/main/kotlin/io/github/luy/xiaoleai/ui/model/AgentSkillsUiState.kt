package io.github.luy.xiaoleai.ui.model

import androidx.compose.runtime.Immutable

@Immutable
data class AgentSkillsUiState(
    val skills: List<SkillItemUi> = emptyList(),
    val isLoading: Boolean = false,
    val isImporting: Boolean = false,
    val busySkillId: String? = null,
    val replacement: SkillReplacementUi? = null,
    val notice: SkillNoticeUi? = null,
    val groups: List<SkillGroupUi> = emptyList(),
    val importGroupId: String = "ungrouped",
    val isUpdatingGroups: Boolean = false,
)

@Immutable
data class SkillGroupUi(
    val id: String,
    val name: String,
    val skillIds: List<String>,
)

@Immutable
data class SkillReplacementUi(
    val id: String,
    val name: String,
)

@Immutable
data class SkillNoticeUi(
    val id: Long,
    val title: String,
    val message: String,
    val isError: Boolean,
)

@Immutable
data class SkillItemUi(
    val id: String,
    val name: String,
    val description: String,
    val source: String,
    val enabled: Boolean,
    val installed: Boolean,
    val capabilities: List<String>,
)

/** Skills 页只删除用户安装的 Skill；插件在插件页按来源单独管理。 */
internal val SkillItemUi.canDeleteUserSkill: Boolean
    get() = installed && source == "user"

/** 插件页删除扩展包：只允许 plugin 来源。 */
internal val SkillItemUi.canDeletePlugin: Boolean
    get() = installed && source == "plugin"
