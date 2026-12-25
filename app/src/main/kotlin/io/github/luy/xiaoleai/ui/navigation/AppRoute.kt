package io.github.luy.xiaoleai.ui.navigation

import kotlinx.serialization.Serializable
import io.github.luy.xiaoleai.agent.browser.BrowserSessionRegistry
import top.yukonga.miuix.kmp.nav.core.NavKey

@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Home : AppRoute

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

    /** 模块：Root 后可刷入的 Magisk / KernelSU / APatch 模块，入口在 Skills 之上。 */
    @Serializable
    data object Modules : AppRoute

    /** 插件：以独立 APK 安装的社区插件，入口在 Skills 之上；插件库是它的社区目录。 */
    @Serializable
    data object Plugins : AppRoute

    @Serializable
    data object Skills : AppRoute

    /** Skill 库：浏览安装、投稿与审核，从 Skills 页进入。 */
    @Serializable
    data object SkillLibrary : AppRoute

    /** 作品库：历次作品、版本与恢复旧版。 */
    @Serializable
    data object Works : AppRoute

    @Serializable
    data class WorkDetail(val workId: String, val initialVersionId: String? = null) : AppRoute

    /** 任务：各会话持续目标的集中入口。 */
    @Serializable
    data object Tasks : AppRoute

    /** 成长：经验与验证记录。 */
    @Serializable
    data object Growth : AppRoute

    /** 行为模式与资源模式。 */
    @Serializable
    data object BehaviorModes : AppRoute

    /** 身份与人格：小乐的自我认识。 */
    @Serializable
    data object Identity : AppRoute

    /** 隐私对话允许的服务商范围。 */
    @Serializable
    data object PrivacyModels : AppRoute

    /** 结构化记忆条目（七类、来源、纠错与遗忘）。 */
    @Serializable
    data object MemoryRecords : AppRoute

    /** 进化实验室：隔离对照实验与当前排序。 */
    @Serializable
    data object EvolutionLab : AppRoute

    /** 任务详情：目标、计划步骤与暂停/恢复/清除。 */
    @Serializable
    data class GoalTaskDetail(val conversationId: String) : AppRoute

    /** 设备：本机身份与已配对设备的授权。 */
    @Serializable
    data object Devices : AppRoute

    @Serializable
    data object ScheduledTasks : AppRoute

    @Serializable
    data class ScheduledTaskDetail(val taskId: String) : AppRoute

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

    /** 设置分类页：设置主页按类别收起的一组设置项。 */
    @Serializable
    data class SettingsCategoryPage(val category: SettingsCategory) : AppRoute

    @Serializable
    data object AppearanceSettings : AppRoute

    /** 主题商店：浏览、下载、导入与应用主题包。 */
    @Serializable
    data object ThemeStore : AppRoute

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

    /** 对话分组：新建分组，进入各分组的组内记忆。 */
    @Serializable
    data object ConversationGroups : AppRoute

    /** 某个分组的组内记忆，与全局记忆同一套编辑界面，顶部是分组的重命名与删除。 */
    @Serializable
    data class ConversationGroupMemory(val groupId: String) : AppRoute

    /** 提示词：全局系统提示词、提示词库、我的提示词与投稿。 */
    @Serializable
    data object Prompts : AppRoute

    @Serializable
    data object LinuxEnvironment : AppRoute

    @Serializable
    data object SharedFolders : AppRoute

    @Serializable
    data object Workspace : AppRoute

    /** AI 禁止访问的路径：文件工具的路径黑名单编辑页。 */
    @Serializable
    data object BlockedPaths : AppRoute

    /** Linux 文件；[openPath] 非空时进入后直接打开这个文件（例如从工作区跳来查看）。 */
    @Serializable
    data class LinuxFiles(val distribution: String, val openPath: String? = null) : AppRoute

    @Serializable
    data object ModelProviders : AppRoute

    @Serializable
    data object CommunityCatalog : AppRoute

    @Serializable
    data class CommunityCatalogProvider(val catalogId: String) : AppRoute

    /** 社区中心：跨五类内容的入口页，五类库仍各自独立。 */
    @Serializable
    data object CommunityHub : AppRoute

    /** 社区内容库：五类各自独立入口，进入后只有预览与我的。 */
    @Serializable
    data object PromptCommunity : AppRoute

    @Serializable
    data object SkillCommunity : AppRoute

    @Serializable
    data object McpCommunity : AppRoute

    @Serializable
    data object CharacterCommunity : AppRoute

    @Serializable
    data object PluginCommunity : AppRoute

    /** 模块库：浏览、下载与投稿 Root 模块 ZIP。 */
    @Serializable
    data object ModuleCommunity : AppRoute

    @Serializable
    data object McpServers : AppRoute
    @Serializable
    data object McpServerHost : AppRoute
    @Serializable
    data object McpServerCalls : AppRoute

    @Serializable
    data class McpServerDetail(val serverId: String) : AppRoute

    @Serializable
    data class ModelProviderDetail(val providerId: String) : AppRoute

    @Serializable
    data class ModelProviderNew(val providerType: NewProviderType) : AppRoute

    /** 首次使用引导：模型服务商、核心权限、Linux 环境。 */
    @Serializable
    data object Onboarding : AppRoute

    /** 系统入口：系统助手、悬浮窗、电源键、一圈即搜。 */
    @Serializable
    data object SystemEntrySettings : AppRoute

    /** 后台运行：电池优化、前台通知、屏幕常亮。 */
    @Serializable
    data object BackgroundRunSettings : AppRoute

    /** 手机操控：总开关、确认规则、悬浮条、连接方式、手机技能、操作记录与自检；[page] 为空是主页。 */
    @Serializable
    data class PhoneControl(val page: String = "") : AppRoute

    @Serializable
    data object About : AppRoute

    @Serializable
    data object OpenSourceLicenses : AppRoute

    /** 依赖安装日志；[targetId] 是安装目标的稳定标识。 */
    @Serializable
    data class InstallLog(val targetId: String) : AppRoute

    /** 自定义 Linux 工具：模型可调用的命令模板。 */
    @Serializable
    data object CustomLinuxTools : AppRoute

    /** 会话分享：导入会话文件、管理已发布的分享链接。 */
    @Serializable
    data object ConversationShare : AppRoute

    /** 本机 OpenAI 兼容对话服务。 */
    @Serializable
    data object LocalChatServer : AppRoute

    /** 独立世界书列表。 */
    @Serializable
    data object LoreBooks : AppRoute

    /** 一本世界书的设置与条目。 */
    @Serializable
    data class LoreBookDetail(val bookId: String) : AppRoute

    /** 世界书条目编辑；[entryId] 为空表示新建。 */
    @Serializable
    data class LoreEntryEditor(val bookId: String, val entryId: String? = null) : AppRoute

    /** 正则替换规则。 */
    @Serializable
    data object RegexRules : AppRoute

    /** 输入框上方的快捷消息。 */
    @Serializable
    data object QuickMessages : AppRoute
}

@Serializable
enum class NewProviderType { OpenAiCompatible, Anthropic, Gemini }

/** 设置主页的分类入口；每类在分类页里再按小组排列，原有设置项都还在。 */
@Serializable
enum class SettingsCategory { Conversation, Roleplay, Extensions, Tools, PhoneSystem, Data }
