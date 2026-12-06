package ai.xiaole.app.ui.navigation

import kotlinx.serialization.Serializable
import ai.xiaole.app.agent.browser.BrowserSessionRegistry
import top.yukonga.miuix.kmp.nav.core.NavKey

@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Dashboard : AppRoute

    @Serializable
    data object Autonomy : AppRoute

    @Serializable
    data object Workbench : AppRoute

    @Serializable
    data object ToolCatalog : AppRoute

    @Serializable
    data object Security : AppRoute

    @Serializable
    data object Profile : AppRoute

    @Serializable
    data object Chat : AppRoute

    @Serializable
    data class Browser(val sessionKey: String = BrowserSessionRegistry.MANUAL_SESSION_KEY) : AppRoute

    @Serializable
    data object Terminal : AppRoute

    @Serializable
    data object Tools : AppRoute

    @Serializable
    data object WebToolsSettings : AppRoute

    @Serializable
    data object ImageGenSettings : AppRoute

    @Serializable
    data object ImageGenGallery : AppRoute

    @Serializable
    data object Skills : AppRoute

    @Serializable
    data class CapabilityDetail(val capabilityId: String) : AppRoute

    /** P32 决策详情；聊天来源带 conversationId，其他来源只按 runId 读 checkpoint。 */
    @Serializable
    data class DecisionDetail(
        val decisionId: String,
        val taskId: String,
        val runId: String,
        val conversationId: String? = null,
    ) : AppRoute

    @Serializable
    data object ScheduledTasks : AppRoute

    /**
     * 统一任务详情（WP5 条目 50）：`TaskDetail(sourceType, sourceTaskId)` 取代
     * `ScheduledTaskDetail(taskId)`——映射规则 `TaskDetail("scheduled_task", taskId)`。
     * 不并存两套详情页。
     */
    @Serializable
    data class TaskDetail(val sourceType: String, val sourceTaskId: String) : AppRoute

    /** 统一报告路由（WP5 条目 50）。 */
    @Serializable
    data class TaskReport(val sourceType: String, val sourceTaskId: String) : AppRoute

    @Serializable
    data class ScheduledTaskEditor(
        val taskId: String? = null,
        val presetId: String? = null,
    ) : AppRoute

    @Serializable
    data object Subagents : AppRoute

    @Serializable
    data object ConversationTitleSettings : AppRoute

    @Serializable
    data object AssistantOverlaySettings : AppRoute

    @Serializable
    data object Characters : AppRoute

    @Serializable
    data class CharacterDetail(val characterId: String) : AppRoute

    @Serializable
    data class CharacterEditor(val characterId: String? = null) : AppRoute

    @Serializable
    data object CharacterPersona : AppRoute

    @Serializable
    data class CharacterMemory(val characterId: String) : AppRoute

    @Serializable
    data object Permissions : AppRoute

    @Serializable
    data object SystemEnhance : AppRoute

    @Serializable
    data object Settings : AppRoute

    @Serializable
    data object AppearanceSettings : AppRoute

    @Serializable
    data object SpeechSettings : AppRoute

    @Serializable
    data object SpeechRecognition : AppRoute

    @Serializable
    data object SpeechSynthesis : AppRoute

    @Serializable
    data object SpeechOss : AppRoute

    @Serializable
    data object DataBackup : AppRoute

    @Serializable
    data object Memory : AppRoute

    @Serializable
    data object CompanionLife : AppRoute

    @Serializable
    data object CompanionRelationships : AppRoute

    @Serializable
    data object CompanionPersonMemory : AppRoute

    @Serializable
    data object LinuxEnvironment : AppRoute

    @Serializable
    data object SharedFolders : AppRoute

    @Serializable
    data object Workspace : AppRoute

    @Serializable
    data class LinuxFiles(val distribution: String) : AppRoute

    @Serializable
    data object ModelProviders : AppRoute

    @Serializable
    data object CommunityCatalog : AppRoute

    @Serializable
    data class CommunityCatalogProvider(val catalogId: String) : AppRoute

    @Serializable
    data object McpServers : AppRoute

    @Serializable
    data class McpServerDetail(val serverId: String) : AppRoute

    @Serializable
    data class ModelProviderDetail(val providerId: String) : AppRoute

    @Serializable
    data class ModelProviderNew(val providerType: NewProviderType) : AppRoute
}

@Serializable
enum class NewProviderType { OpenAiCompatible, Anthropic, Gemini }
