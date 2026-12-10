package ai.xiaole.app.ui.screens.dashboard

import ai.xiaole.app.ui.model.ToolGroupUi
import ai.xiaole.app.ui.model.ToolItemUi

/** P40 目录的分区。 */
enum class CapabilitySection { ENABLED, DISCOVERABLE, ALL }

/**
 * 能力卡投影。能力没有第二套 Grant：启用事实 = 该能力下真实工具开关的并集。
 */
data class CapabilityCardUi(
    val id: String,
    val title: String,
    val summary: String,
    val advanced: Boolean,
    val requiresRoot: Boolean,
    val tools: List<ToolItemUi>,
    val enabledTools: Set<String>,
    val searchTerms: Set<String>,
) {
    val enabled: Boolean get() = enabledTools.containsAll(tools.map { it.id })
    val enabledCount: Int get() = tools.count { it.id in enabledTools }
    val disabledTools: List<ToolItemUi> get() = tools.filterNot { it.id in enabledTools }
}

data class CapabilityGroupUi(
    val advanced: Boolean,
    val cards: List<CapabilityCardUi>,
)

/** 能力开关的统一写入接口；生产实现只委托既有 Prefs 工具开关，不另造 Grant 表。 */
interface CapabilityGrantStore {
    fun hasExplicitAssignments(): Boolean
    fun isEnabled(toolId: String): Boolean
    fun setEnabled(toolIds: Collection<String>, enabled: Boolean)
}

/** 按“想达成的事”搜索的目标词；技术名只是兜底，不作为唯一入口。 */
private val capabilityGoals: Map<String, Set<String>> = mapOf(
    "web" to setOf("查资料", "搜索", "读网页", "find information", "search", "browse"),
    "screen" to setOf("看屏幕", "操作界面", "替我操作", "control screen", "operate apps"),
    "text" to setOf("输入文字", "复制粘贴", "type text", "clipboard"),
    "app" to setOf("打开应用", "回消息", "自动回消息", "open app", "reply"),
    "device_direct" to setOf("改设置", "装软件", "调音量", "system settings", "install"),
    "personal_data" to setOf("整理照片", "整理文件", "找照片", "查订单", "organize photos", "find files"),
    "file_vision" to setOf("生成图片", "读图片", "generate image", "read image"),
    "memory" to setOf("记事情", "记忆", "remember", "memory"),
    "skills_github" to setOf("装技能", "找技能", "安装技能", "install skill", "find skills", "github"),
    "automation" to setOf("定时任务", "定时", "自动化", "schedule", "scheduled task", "automation"),
    "terminal" to setOf("终端", "写代码", "跑命令", "root", "terminal", "shell"),
)

private val advancedGroupIds: Set<String> = setOf(
    "screen",
    "text",
    "app",
    "device_direct",
    "terminal",
    "file_vision",
    "skills_github",
)

private val rootRequiredGroupIds: Set<String> = setOf("screen", "text", "app", "device_direct", "terminal")

/**
 * 将既有工具目录投影为能力目录；不发明能力，也不发明开关。
 */
fun buildCapabilityCards(
    groups: List<ToolGroupUi>,
    isEnabled: (String) -> Boolean,
): List<CapabilityCardUi> = groups.map { group ->
    val enabledTools = group.tools.filter { isEnabled(it.id) }.map { it.id }.toSet()
    CapabilityCardUi(
        id = group.id,
        title = group.title,
        summary = group.tools.firstOrNull()?.summary.orEmpty(),
        advanced = group.id in advancedGroupIds,
        requiresRoot = group.id in rootRequiredGroupIds,
        tools = group.tools,
        enabledTools = enabledTools,
        searchTerms = buildSet {
            add(group.id)
            add(group.title)
            group.tools.forEach { tool ->
                add(tool.id)
                add(tool.title)
                add(tool.summary)
            }
            addAll(capabilityGoals[group.id].orEmpty())
        }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet(),
    )
}

fun filterCapabilities(
    cards: List<CapabilityCardUi>,
    section: CapabilitySection = CapabilitySection.ALL,
    query: String = "",
): List<CapabilityCardUi> {
    val normalized = query.trim().lowercase()
    return cards.filter { card ->
        val matchesSection = when (section) {
            CapabilitySection.ENABLED -> card.enabledTools.isNotEmpty()
            CapabilitySection.DISCOVERABLE -> card.enabledTools.isEmpty()
            CapabilitySection.ALL -> true
        }
        matchesSection && (normalized.isEmpty() || card.searchTerms.any { it.contains(normalized) })
    }
}

/** 常用能力在前、高阶能力在后（高阶带标记）。 */
fun groupCapabilities(cards: List<CapabilityCardUi>): List<CapabilityGroupUi> = listOf(
    CapabilityGroupUi(advanced = false, cards = cards.filterNot { it.advanced }),
    CapabilityGroupUi(advanced = true, cards = cards.filter { it.advanced }),
).filter { it.cards.isNotEmpty() }

/**
 * 高阶能力默认关闭（R23）。只在没有任何显式工具开关记录时写入一次，
 * 写入的就是既有 Prefs 工具禁用集合本身，不引入第二份 Grant 表。
 */
fun applyAdvancedCapabilityDefaults(cards: List<CapabilityCardUi>, grants: CapabilityGrantStore) {
    if (grants.hasExplicitAssignments()) return
    val advancedToolIds = cards.filter { it.advanced }.flatMap { card -> card.tools.map { it.id } }
    if (advancedToolIds.isEmpty()) return
    grants.setEnabled(advancedToolIds, enabled = false)
}
