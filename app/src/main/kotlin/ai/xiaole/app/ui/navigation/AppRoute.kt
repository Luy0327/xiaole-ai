package ai.xiaole.app.ui.navigation

import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavKey

@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Chat : AppRoute

    @Serializable
    data object Autonomy : AppRoute

    /** 任务：进行中 · 待决定 · 计划 · 历史（改造方案 §2.1，取代 TaskInbox / ScheduledTasks）。 */
    @Serializable
    data class Tasks(val segment: Segment = Segment.ATTENTION) : AppRoute {
        @Serializable
        enum class Segment { ATTENTION, RUNNING, SCHEDULED, HISTORY }
    }

    @Serializable
    data object Capabilities : AppRoute

    @Serializable
    data object Terminal : AppRoute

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


    @Serializable
    data class TaskDetail(
        val sourceType: String,
        val sourceTaskId: String,
        val runId: String? = null,
        val readOnly: Boolean = false,
    ) : AppRoute

    @Serializable
    data class ScheduledTaskEditor(
        val taskId: String? = null,
        val presetId: String? = null,
    ) : AppRoute

    @Serializable
    data object Subagents : AppRoute

    @Serializable
    data object ModelAssignment : AppRoute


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
    data object SystemHealth : AppRoute

    /** 临时：P2 组件预览页（测试用）*/
    @Serializable
    data object P2Showcase : AppRoute


    @Serializable
    data object Settings : AppRoute

    @Serializable
    data object AppearanceSettings : AppRoute

    @Serializable
    data object SpeechSettings : AppRoute




    @Serializable
    data object DataBackup : AppRoute

    @Serializable
    data object Memory : AppRoute

    @Serializable
    data object CompanionOverview : AppRoute

    @Serializable
    data object CompanionLife : AppRoute

    @Serializable
    data object CompanionRelationships : AppRoute

    @Serializable
    data object CompanionPersonMemory : AppRoute

    @Serializable
    data object CompanionProactive : AppRoute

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
    data object DshPlugins : AppRoute

    @Serializable
    data class ModelProviderDetail(val providerId: String) : AppRoute

    @Serializable
    data class ModelProviderNew(val providerType: NewProviderType) : AppRoute
}

@Serializable
enum class NewProviderType { OpenAiCompatible, Anthropic, Gemini }
