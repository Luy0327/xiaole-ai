package io.github.luy.xiaoleai.agent.runtime

import android.content.Context
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.accessibility.AgentAccessibilityKeeper
import io.github.luy.xiaoleai.agent.voice.MapleDiveEntry
import io.github.luy.xiaoleai.agent.approval.AgentApprovalGate
import io.github.luy.xiaoleai.agent.phone.MapleDivePlan
import io.github.luy.xiaoleai.agent.device.RootAccess
import io.github.luy.xiaoleai.agent.goal.AgentGoalContinuationController
import io.github.luy.xiaoleai.agent.goal.AgentTaskPrompts
import io.github.luy.xiaoleai.agent.goal.AgentTaskToolCatalog
import io.github.luy.xiaoleai.agent.goal.AgentTaskToolExecutor
import io.github.luy.xiaoleai.agent.browser.BrowserSessionRegistry
import io.github.luy.xiaoleai.agent.model.AgentConversationCodec
import io.github.luy.xiaoleai.agent.model.ConversationReferenceCodec
import io.github.luy.xiaoleai.agent.model.catalog.AgentConversationToolCatalog
import io.github.luy.xiaoleai.agent.tool.chat.ConversationHistoryTool
import io.github.luy.xiaoleai.data.db.EtaDatabase
import io.github.luy.xiaoleai.data.lore.ContextExtensionsRepository
import io.github.luy.xiaoleai.agent.model.provider.AgentModelClient
import io.github.luy.xiaoleai.agent.model.provider.NativeUltraEffort
import io.github.luy.xiaoleai.agent.model.provider.AgentModelExecutionException
import io.github.luy.xiaoleai.agent.model.provider.AgentModelFailure
import io.github.luy.xiaoleai.agent.model.provider.AgentHttpClient
import io.github.luy.xiaoleai.agent.imagegen.ImageGenToolCatalog
import io.github.luy.xiaoleai.agent.imagegen.ImageGenToolExecutor
import io.github.luy.xiaoleai.agent.memory.AgentMemoryContext
import io.github.luy.xiaoleai.agent.memory.AgentMemoryContextBuilder
import io.github.luy.xiaoleai.agent.memory.ConversationMemoryPins
import io.github.luy.xiaoleai.agent.lore.ContextExtensionsRunContext
import io.github.luy.xiaoleai.agent.roleplay.CharacterMemoryTools
import io.github.luy.xiaoleai.agent.roleplay.RoleplayRunContext
import io.github.luy.xiaoleai.agent.scheduler.ScheduledTaskRunContext
import io.github.luy.xiaoleai.agent.scheduler.ScheduledTaskToolCatalog
import io.github.luy.xiaoleai.agent.scheduler.ScheduledTaskToolExecutor
import io.github.luy.xiaoleai.agent.subagent.AgentSubagentToolCatalog
import io.github.luy.xiaoleai.agent.subagent.SubagentBackgroundRegistry
import io.github.luy.xiaoleai.agent.subagent.SubagentExecutor
import io.github.luy.xiaoleai.agent.mcp.McpRunSnapshot
import io.github.luy.xiaoleai.agent.mcp.McpToolExecutor
import io.github.luy.xiaoleai.agent.mcp.RoutingToolExecutor
import io.github.luy.xiaoleai.agent.plugin.PluginRoutingToolExecutor
import io.github.luy.xiaoleai.agent.plugin.PluginRunContext
import io.github.luy.xiaoleai.agent.plugin.PluginStore
import io.github.luy.xiaoleai.agent.plugin.PluginToolExecutor
import io.github.luy.xiaoleai.agent.plugin.PluginToolRunSnapshot
import io.github.luy.xiaoleai.agent.plugin.hasTextRedaction
import io.github.luy.xiaoleai.agent.overlay.AgentOverlayVisibilityPolicy
import io.github.luy.xiaoleai.agent.skill.SkillRuntime
import io.github.luy.xiaoleai.agent.skill.SkillReferenceProjection
import io.github.luy.xiaoleai.agent.skill.PublicGitHubSkillSource
import io.github.luy.xiaoleai.agent.tool.AgentLocalTools
import io.github.luy.xiaoleai.agent.question.UserQuestion
import io.github.luy.xiaoleai.agent.widget.InlineWidget
import io.github.luy.xiaoleai.agent.widget.InlineWidgetToolCatalog
import io.github.luy.xiaoleai.agent.widget.InlineWidgetToolExecutor
import io.github.luy.xiaoleai.agent.widget.WebViewInlineWidgetVerifier
import io.github.luy.xiaoleai.agent.behavior.BehaviorGuidance
import io.github.luy.xiaoleai.agent.behavior.AgentResourceBudget
import io.github.luy.xiaoleai.agent.experience.ExperienceContextPrompt
import io.github.luy.xiaoleai.agent.experience.ExperienceToolCatalog
import io.github.luy.xiaoleai.agent.experience.ExperienceToolExecutor
import io.github.luy.xiaoleai.agent.memory.MemoryRecordToolCatalog
import io.github.luy.xiaoleai.agent.memory.MemoryRecordToolExecutor
import io.github.luy.xiaoleai.agent.memory.MemoryRecordsPrompt
import io.github.luy.xiaoleai.agent.work.WorkToolCatalog
import io.github.luy.xiaoleai.agent.work.WorkToolExecutor
import io.github.luy.xiaoleai.agent.model.catalog.AgentQuestionToolCatalog
import io.github.luy.xiaoleai.agent.tool.AgentToolRequirements
import io.github.luy.xiaoleai.agent.tool.AgentToolCapabilities
import io.github.luy.xiaoleai.agent.tool.PendingSkillConflictCapabilityParser
import io.github.luy.xiaoleai.agent.tool.ToolExecutionDecision
import io.github.luy.xiaoleai.agent.voice.EtaAssistantOverlayService
import io.github.luy.xiaoleai.config.Prefs
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import io.github.luy.xiaoleai.core.AppStrings
import io.github.luy.xiaoleai.core.safeLogType
import io.github.luy.xiaoleai.data.repository.AgentMemoryRepository
import io.github.luy.xiaoleai.data.repository.ConversationGroupRepository
import io.github.luy.xiaoleai.data.repository.ConversationTaskRepository
import io.github.luy.xiaoleai.data.repository.ConversationReferenceRepository
import io.github.luy.xiaoleai.data.repository.ImageGenSettingsRepository
import io.github.luy.xiaoleai.data.repository.AgentBehaviorSettingsRepository
import io.github.luy.xiaoleai.data.repository.AgentPrivacySettingsRepository
import io.github.luy.xiaoleai.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import io.github.luy.xiaoleai.agent.runtime.archive.AgentExternalArchivePayload
import io.github.luy.xiaoleai.agent.runtime.archive.AgentRunArchiveStore
import io.github.luy.xiaoleai.agent.runtime.archive.AgentRunCheckpointRecorder
import io.github.luy.xiaoleai.agent.runtime.archive.AgentRunCheckpointStore
import io.github.luy.xiaoleai.agent.runtime.archive.recoveryProjection
import io.github.luy.xiaoleai.agent.runtime.ipc.AgentEvent
import io.github.luy.xiaoleai.agent.runtime.ipc.AgentRuntimeWire
import io.github.luy.xiaoleai.agent.runtime.ipc.AgentUiHandoffPayload

/**
 * 单次 Runtime run 的阻塞执行器。
 *
 * 它只拥有模型、工具和终态提交，不持有 Service、Messenger、Compose 或 WindowManager 状态。
 * 所有外部副作用都通过窄回调交回宿主。
 */
internal class AgentRuntimeRunExecutor(
    context: Context,
    private val currentPermissions: () -> AgentRuntimePolicy.Permissions,
    private val snapshotRequest: (AgentRuntimeWire.RunRequest) -> AgentRuntimeWire.RunRequest,
    private val guiControl: GuiControlCoordinator,
    private val onAcceptedEvent: (AgentEvent, EntrySurfaceGuard?) -> Unit,
    private val persistArtifacts: (
        AgentRuntimeWire.RunRequest,
        AgentRuntimeWire.RunResult,
        List<AgentEvent>,
    ) -> Unit,
) {
    data class Outcome(
        val result: AgentRuntimeWire.RunResult,
        val entrySurfaceGuard: EntrySurfaceGuard?,
        val completedRequest: AgentRuntimeWire.RunRequest? = null,
        val response: AgentModelClient.ModelResponse.Text? = null,
        val shouldUpdateHost: Boolean,
    )

    private val appContext = context.applicationContext

    fun execute(
        session: AgentRuntimeSession,
        request: AgentRuntimeWire.RunRequest,
    ): Outcome {
        val runController = session.controller
        val archivedEvents = AgentRunArchiveStore.createEventBuffer(request.handoff)
        var entrySurfaceGuard: EntrySurfaceGuard? = null
        var toolExecutor: AutoCloseable? = null
        var toolsBinding: AgentRunController.ResourceBinding? = null
        var guiRun: GuiControlCoordinator.RunControl? = null
        var browserBinding: AutoCloseable? = null
        var response: AgentModelClient.ModelResponse.Text? = null
        var subagentRunExecutor: SubagentExecutor? = null
        var cancelled = false
        var checkpointRecorder: AgentRunCheckpointRecorder? = null
        // 确认关口：手机动作、android_shell、文件写入、终端命令与 MCP 调用在执行前按用户的确认规则判断。
        var approvalGate: AgentApprovalGate? = null
        val timing = AgentRunTiming(AndroidAgentLogger)

        // 失败清理需要在 try 外拿到会话 id。
        var memoryConversationId: String? = null
        val result = try {
            val mapleDive = request.isMapleDive
            if (mapleDive) {
                MapleDiveEntry.missingPermission(appContext)?.let { error(appContext.getString(it)) }
                MapleDiveEntry.prepareObservation(appContext)
            }
            val contextWindow = request.config.knownContextWindow
            checkpointRecorder = AgentRunCheckpointRecorder.create(appContext, request)
            entrySurfaceGuard = EntrySurfaceGuard.from(
                handoff = request.handoff,
                logger = AndroidAgentLogger,
                etaVoiceSurfaceDismissal = {
                    EtaAssistantOverlayService.dismissForForegroundOperation(appContext, request.runId)
                },
            )
            if (request.config.isImageGeneration && request.operation != AgentRuntimeWire.OP_CHAT) {
                throw AgentModelExecutionException(
                    AgentModelFailure(
                        "IMAGE_MODEL_OPERATION_UNSUPPORTED",
                        false,
                        AppStrings.get(R.string.maple_inference_unsupported, "模型服务不支持此操作。"),
                    ),
                    "",
                    emptyList(),
                )
            }
            if (DirectImageRun.applies(request)) {
                val conversationId = request.handoff
                    ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
                    ?.let { AgentUiHandoffPayload.from(it.payload).conversationId }
                    ?.takeIf { it.isNotBlank() }
                val imageExecutor = ImageGenToolExecutor(
                    context = appContext,
                    conversationId = conversationId,
                    sessionKey = request.effectiveModelSessionId,
                    currentTurnUserImages = { runController.currentTurnUserImages ?: request.images },
                    runController = runController,
                    runtimeConfigOverride = DirectImageRun.runtimeConfig(
                        request.config,
                        runBlocking { ImageGenSettingsRepository.settings() },
                    ),
                )
                val completedResponse = DirectImageRun.execute(
                    request = request,
                    runController = runController,
                    executeTool = imageExecutor::execute,
                    onTranscript = { transcript ->
                        AgentRunCheckpointStore.saveTranscript(appContext, request.runId, transcript)
                        session.updateTranscript(transcript)
                    },
                ) { event ->
                    timing.accept(event)
                    acceptEvent(session, event, archivedEvents, entrySurfaceGuard, checkpointRecorder)
                }
                response = completedResponse
                AgentRuntimeWire.RunResult(
                    runId = request.runId,
                    ok = true,
                    content = completedResponse.content,
                    transcript = completedResponse.transcript,
                    operation = request.operation,
                    isImageGeneration = true,
                )
            } else {
            val skillIndexService = SkillRuntime.createIndexService(appContext)
            val skillLoader = SkillRuntime.createLoader(appContext)
            val skillResourceReader = SkillRuntime.createResourceReader(appContext)
            val skillPackageInstaller = SkillRuntime.createPackageInstaller(appContext)
            val githubSkillSource = PublicGitHubSkillSource(
                cacheRoot = appContext.cacheDir,
                baseClient = AgentHttpClient.client,
            )
            val localSkills = skillIndexService.contextForRun()
            val uiPayload = request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
                ?.let { AgentUiHandoffPayload.from(it.payload) }
            val scheduledRunContext = request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE }
                ?.let { AgentExternalArchivePayload.from(it.payload)?.adapterPayload }
                ?.let(ScheduledTaskRunContext::fromAdapterPayload)
            val conversationId = uiPayload?.conversationId
                ?.takeIf { it.isNotBlank() }
            val privacyConversation = conversationId != null && runBlocking {
                EtaDatabase.get(appContext).conversationDao().conversationPrivacy(conversationId) == true
            }
            fun allowedProviders() = if (privacyConversation) AgentPrivacySettingsRepository.state.value else emptySet()
            val pluginContext = conversationId?.takeIf { !privacyConversation &&
                request.operation == AgentRuntimeWire.OP_CHAT && scheduledRunContext == null &&
                    PluginStore.installed.value.any { plugin ->
                        plugin.registeredSkills > 0 || plugin.registeredPrompts > 0 || plugin.hasTextRedaction()
                    }
            }?.let { PluginRunContext(it, runId = request.runId) }
            if (pluginContext != null && PluginStore.installed.value.any { it.registeredSkills > 0 }) {
                pluginContext.discover(skillIndexService.listSkillsForManagement())
            }
            val skillContext = if (pluginContext == null) localSkills else localSkills.copy(
                installedSkills = localSkills.installedSkills + pluginContext.available(),
            )
            memoryConversationId = conversationId
            val memoryEnabled = runBlocking { AgentMemoryRepository.isEnabled() } && !privacyConversation
            val memoryToolsEnabled = { memoryEnabled && runBlocking { AgentMemoryRepository.isEnabled() } }
            val roleplayContext = conversationId?.let { id ->
                runBlocking { RoleplayRunContext.resolve(appContext, id, contextWindow, memoryEnabled) }
            }
            // 世界书与正则规则在 run 开始时冻结；读取失败只跳过这部分投影，不影响本次运行。
            val extensionContext = runCatching {
                ContextExtensionsRunContext.capture(ContextExtensionsRepository.snapshotBlocking(appContext), contextWindow)
            }.getOrElse { throwable ->
                AndroidAgentLogger.warnThrottled("context_extensions_unavailable") {
                    "Context extensions unavailable: type=${throwable.safeLogType()}"
                }
                null
            }
            if (request.operation == AgentRuntimeWire.OP_REWRITE_REPLY) {
                require(roleplayContext != null) {
                    AppStrings.get(R.string.runtime_err_rewrite_roleplay_only, "只有角色会话可以改写角色回复")
                }
                val target = request.rewriteTargetMessageId?.takeIf { it.isNotBlank() && it.length <= 256 }
                    ?: throw IllegalArgumentException(
                        AppStrings.get(R.string.runtime_err_rewrite_target_missing, "缺少有效的角色回复目标")
                    )
                require(runBlocking {
                    EtaDatabase.get(appContext).conversationDao().hasAssistantMessage(conversationId, target)
                }) {
                    AppStrings.get(
                        R.string.runtime_err_rewrite_target_not_found,
                        "角色回复目标不存在或不属于当前会话",
                    )
                }
            }
            val characterMemoryTools = roleplayContext?.let { roleplay ->
                CharacterMemoryTools(appContext, roleplay.characterId, memoryToolsEnabled)
            }
            val memoryContext = if (memoryEnabled) {
                runCatching {
                    // 会话所在分组的组内记忆与全局记忆一起注入；读失败时只放弃组内部分。
                    val memoryGroup = conversationId?.let(ConversationGroupRepository::groupOf)?.let { group ->
                        runCatching {
                            ConversationMemoryPins.GroupSnapshot(
                                groupId = group.id,
                                name = group.name,
                                snapshot = ConversationGroupRepository.memoryStore(group.id).snapshot(),
                            )
                        }.getOrElse { throwable ->
                            AndroidAgentLogger.warnThrottled("agent_group_memory_context_failed") {
                                "Agent group memory context unavailable: type=${throwable.safeLogType()}"
                            }
                            null
                        }
                    }
                    ConversationMemoryPins.contextFor(
                        conversationId = conversationId,
                        snapshot = AgentMemoryRepository.snapshot(),
                        contextWindow = request.config.contextWindow,
                        group = memoryGroup,
                    )
                }.getOrElse { throwable ->
                    AndroidAgentLogger.warnThrottled("agent_memory_context_failed") {
                        "Agent memory context unavailable: type=${throwable.safeLogType()}"
                    }
                    AgentMemoryContextBuilder.empty(request.config.contextWindow)
                }
            } else {
                AgentMemoryContext.DISABLED
            }
            // Dive 以无障碍为基础；Root 由应用异步探测，普通读屏不等待可选增强。
            if (!mapleDive && (request.config.terminalTools || request.config.deviceDirectTools)) {
                // 启动探测由 App 拥有；模型首轮等待其结果，并在历史曾授权但临时未就绪时自动复检。
                runController.throwIfCancelled()
                io.github.luy.xiaoleai.agent.device.RootAccess.awaitOrRetryIfPreviouslyGranted(appContext)
            }
            val pendingSkillConflict = PendingSkillConflictCapabilityParser.parse(request.history)
            val mcpSnapshot = if (scheduledRunContext?.capabilities?.mcpTools == false) {
                McpRunSnapshot.EMPTY
            } else {
                runBlocking {
                    runCatching { McpRunSnapshot.load(io.github.luy.xiaoleai.agent.mcp.McpReferenceProjection.serverIds(request.prompt)) }.getOrElse { throwable ->
                        AndroidAgentLogger.warnThrottled("agent_mcp_snapshot_failed") {
                            "MCP tool snapshot unavailable: type=${throwable.safeLogType()}"
                        }
                        McpRunSnapshot.EMPTY
                    }
                }
            }
            val mcpTools = JSONArray().also(mcpSnapshot::appendModelTools)
            val pluginToolsInCatalog = !privacyConversation && conversationId != null && scheduledRunContext == null &&
                supportsHistoryTool(request.operation)
            val pluginSnapshot = if (pluginToolsInCatalog) {
                PluginToolRunSnapshot.capture(PluginStore.installed.value)
            } else PluginToolRunSnapshot.EMPTY
            val browserKey = AgentConversationIdentity.fromHandoff(request.handoff, request.runId)
            browserBinding = BrowserSessionRegistry.acquireRun(browserKey, request.runId)
            guiRun = guiControl.openRun(request.runId, runController) { status ->
                acceptEvent(
                    session, AgentEvent.GuiControlChanged(status), archivedEvents,
                    entrySurfaceGuard, checkpointRecorder,
                )
            }
            val executor = AgentLocalTools(
                context = appContext,
                mapleDive = mapleDive,
                hasPendingSteering = { runController.hasPendingSteering },
                modelConfig = request.config,
                phoneScreenMode = io.github.luy.xiaoleai.agent.phone.PhoneScreenMode.fromPrompt(request.prompt)
                    ?: io.github.luy.xiaoleai.agent.phone.PhoneControlSettingsStore.current(appContext).screenMode,
                logger = AndroidAgentLogger,
                browserRunId = request.runId,
                browserSession = BrowserSessionRegistry.get(browserKey),
                guiControl = guiRun,
                imageBudgetProvider = {
                    io.github.luy.xiaoleai.agent.media.ModelImageBudget.forProviderType(request.config.providerType)
                },
                browserToolsEnabled = {
                    request.config.browserTools && currentPermissions().browserTools
                },
                terminalToolsEnabled = {
                    request.config.terminalTools && currentPermissions().terminalTools
                },
                deviceDirectToolsEnabled = {
                    request.config.deviceDirectTools && currentPermissions().deviceDirectTools
                },
                deviceSensitiveReadToolsEnabled = {
                    request.config.deviceSensitiveReadTools &&
                        currentPermissions().deviceSensitiveReadTools
                },
                deviceSensitiveActionToolsEnabled = {
                    request.config.deviceSensitiveActionTools &&
                        currentPermissions().deviceSensitiveActionTools
                },
                supportsImageInput = { request.config.supportsImageInput },
                memoryToolsEnabled = memoryToolsEnabled,
                memoryWritable = roleplayContext == null,
                memoryGroup = { conversationId?.let(ConversationGroupRepository::groupOf) },
                screenshotExcludedPackages = {
                    entrySurfaceGuard?.consumeScreenshotExcludedPackages().orEmpty()
                },
                beforeToolExecution = { toolName ->
                    val requiresAccessibility =
                        AgentToolRequirements.requiresAccessibility(toolName, rootAvailable = RootAccess.isGranted)
                    if (
                        !requiresAccessibility &&
                        !AgentOverlayVisibilityPolicy.requiresEntrySurfaceDismissal(toolName)
                    ) {
                        ToolExecutionDecision.Allow
                    } else {
                        val accessibility = if (requiresAccessibility) {
                            AgentAccessibilityKeeper.ensureEnabledForGuiOperation(appContext)
                        } else {
                            null
                        }
                        when {
                            accessibility != null && !accessibility.available ->
                                ToolExecutionDecision.Reject(
                                    code = accessibility.code,
                                    message = accessibility.message,
                                )
                            entrySurfaceGuard?.dismissOnce() == false ->
                                ToolExecutionDecision.Reject(
                                    code = "ENTRY_SURFACE_NOT_READY",
                                    message = "入口窗口关闭未完成；本次工具未执行，请勿在当前任务中重复调用",
                                )
                            else -> ToolExecutionDecision.Allow
                        }
                    }
                },
                skillIndexService = skillIndexService,
                pluginContext = pluginContext,
                skillLoader = skillLoader,
                skillResourceReader = skillResourceReader,
                githubSkillSource = githubSkillSource,
                skillPackageInstaller = skillPackageInstaller,
                runAvailableSkillIds = skillContext.installedSkills.mapTo(mutableSetOf()) { it.id },
                runSkillGroups = skillContext.groups,
                pendingSkillConflict = pendingSkillConflict,
                virtualDisplayEnabled = { currentPermissions().virtualDisplay },
            )
            val routingExecutor = PluginRoutingToolExecutor(
                fileTarget = executor::fileToolTarget,
                delegate = RoutingToolExecutor(local = executor, mcp = McpToolExecutor(mcpSnapshot)),
                plugin = PluginToolExecutor(
                    snapshot = pluginSnapshot.takeIf { request.operation == AgentRuntimeWire.OP_CHAT }
                        ?: PluginToolRunSnapshot.EMPTY,
                    sessionId = conversationId.orEmpty(),
                ),
            )
            toolExecutor = routingExecutor
            toolsBinding = runController.register(routingExecutor::close)
            val gatedExecutor = AgentApprovalGate(
                context = appContext,
                mapleDive = mapleDive,
                runId = request.runId,
                controller = runController,
                scheduled = scheduledRunContext != null,
                modelConfig = request.config,
                conversationId = conversationId,
                taskPrompt = request.prompt,
                delegate = routingExecutor,
                screenConfirm = pluginSnapshot.screenConfirm.takeIf { request.operation == AgentRuntimeWire.OP_CHAT },
                pluginToolLabel = { name -> pluginSnapshot.resolve(name)?.let { "${it.entry.title} · ${it.originalName}" } },
            )
            approvalGate = gatedExecutor
            timing.preparationFinished(skillContext.installedSkills.size)
            // 手动压缩复用主会话工具目录以保持 Provider 前缀缓存，必须暴露与 OP_CHAT 一致的 conversation_history。
            val historyTool = if (supportsHistoryTool(request.operation)) {
                val id = conversationId
                val currentHistory: () -> List<AgentModelClient.ConversationMessage> = if (id != null) {
                    {
                        val checkpoint = runBlocking { EtaDatabase.get(appContext).conversationDao().contextCheckpoint(id) }
                        val journal = AgentConversationCodec.decodeTranscript(checkpoint?.journalJson)
                            .ifEmpty { AgentConversationCodec.decodeTranscript(checkpoint?.historyJson) }
                        journal + session.transcript
                    }
                } else {
                    val baseHistory = request.history + listOfNotNull(
                        request.prompt.takeIf { it.isNotBlank() || request.images.isNotEmpty() }?.let { prompt ->
                            AgentModelClient.buildUserHistoryMessage(prompt, request.images)
                                .copy(messageId = "user-${request.runId}")
                        },
                    )
                    val historyLoader = { baseHistory + session.transcript }
                    historyLoader
                }
                // 压缩后的模型上下文可能省略早期引用；首次跨会话读取时才从持久正文恢复引用身份。
                val savedReferenceIds by lazy {
                    id?.let { runBlocking { ConversationReferenceRepository.load(appContext, it) } }
                        ?.let(ConversationReferenceCodec::userReferenceIds).orEmpty()
                }
                ConversationHistoryTool(
                    referencedIds = {
                        savedReferenceIds + ConversationReferenceCodec.ids(request.prompt) +
                            ConversationReferenceCodec.userReferenceIds(request.history) +
                            ConversationReferenceCodec.userReferenceIds(session.transcript) + listOfNotNull(id)
                    },
                    referenceLoader = { referencedId ->
                        if (referencedId == id) currentHistory()
                        else runBlocking { ConversationReferenceRepository.load(appContext, referencedId) }
                    },
                    loader = currentHistory,
                )
            } else null
            // 任务列表与目标按会话保存，压缩运行沿用同一份工具目录以保持前缀缓存；角色会话只开放任务列表。
            val taskStore = conversationId
                ?.takeIf { supportsHistoryTool(request.operation) }
                ?.let { ConversationTaskRepository.storeFor(appContext, it) }
            val goalToolsEnabled = taskStore != null && roleplayContext == null
            val behaviorSettings = AgentBehaviorSettingsRepository.state.value
            val runBudget = AgentResourceBudget.current(taskStore?.read()?.budgetOverride)
            val taskToolExecutor = taskStore?.let { AgentTaskToolExecutor(it, goalToolsEnabled) }
            val goalContinuation = taskStore
                ?.takeIf { goalToolsEnabled && request.operation == AgentRuntimeWire.OP_CHAT }
                ?.let { AgentGoalContinuationController(it) }
            // 普通对话轮次把用户这一轮记为一个目标回合；压缩只读取目标，不计轮次。
            val runGoal = if (goalContinuation != null) {
                goalContinuation.onRunStart()
            } else {
                taskStore?.takeIf { goalToolsEnabled }?.read()?.goal
            }
            val subagentAllowed = {
                request.config.subagentTools &&
                    (currentPermissions().subagentTools || request.config.ultraMode)
            }
            val subagentExecutor = SubagentExecutor(
                conversationKey = browserKey,
                parentController = runController,
                modelListProvider = { offset ->
                    AgentSubagentToolCatalog.modelPage(runBlocking { RuntimeConfigRepository.subagentModels(allowedProviders()) }, offset)
                },
                configProvider = { choice ->
                    val rawSubagentConfig = runBlocking {
                        RuntimeConfigRepository.subagentRuntimeConfig(request.config, choice, allowedProviders())
                    }
                    AgentRuntimePolicy.constrain(rawSubagentConfig, currentPermissions())
                },
                capabilitiesProvider = { AgentToolCapabilities.capture(appContext, mapleDive) },
                baseToolExecutor = gatedExecutor,
                skillContext = skillContext,
                memoryContext = memoryContext,
                mcpTools = mcpTools,
                executionContext = executor.terminalExecutionContext,
                onProgress = { progressEvent ->
                    acceptEvent(
                        session,
                        progressEvent,
                        archivedEvents,
                        entrySurfaceGuard,
                        checkpointRecorder,
                    )
                },
                maxConcurrentRuns = runBudget.maxConcurrentSubagents,
            )
            // 登记后界面可以把前台子代理转到后台；run 结束时在 finally 里注销并停止仍在后台的子代理。
            subagentRunExecutor = subagentExecutor
            SubagentBackgroundRegistry.register(request.runId, subagentExecutor)
            val scheduledToolExecutor = ScheduledTaskToolExecutor(
                context = appContext,
                activeRunContext = scheduledRunContext,
            )
            val imageGenEnabled = Prefs.isToolEnabled(ImageGenToolCatalog.TOOL_NAME) &&
                request.operation == AgentRuntimeWire.OP_CHAT && runBlocking {
                runCatching { ImageGenSettingsRepository.settings().enabled }.getOrDefault(false)
            }
            val isVoiceOverlay = request.handoff?.isAssistantOverlay == true
            val imageGenToolExecutor = ImageGenToolExecutor(
                context = appContext,
                conversationId = conversationId,
                sessionKey = conversationId ?: request.effectiveModelSessionId,
                currentTurnUserImages = {
                    // 助手浮层自动采集的屏幕截图不属于用户授权附件，避免误传给第三方生图服务。
                    if (isVoiceOverlay) emptyList()
                    else (runController.currentTurnUserImages ?: request.images).filterNot { it.preserveOriginal }
                },
                runController = runController,
            )
            // 手动压缩保留同一会话的工具前缀；实际问答只在聊天操作中执行。
            val questionToolInCatalog = uiPayload != null && scheduledRunContext == null &&
                supportsHistoryTool(request.operation)
            val questionToolEnabled = questionToolInCatalog && request.operation == AgentRuntimeWire.OP_CHAT
            // 交互图示只在有聊天界面的对话里出现；语音浮层、定时任务和子代理没有可交互的时间线。
            val widgetToolInCatalog = questionToolInCatalog && !isVoiceOverlay
            val widgetToolEnabled = widgetToolInCatalog && request.operation == AgentRuntimeWire.OP_CHAT
            val widgetToolExecutor = InlineWidgetToolExecutor(
                verifier = WebViewInlineWidgetVerifier(appContext),
                cancelled = { runController.isCancelled },
            )
            // 作品卡片与交互图示同样依赖聊天时间线；写作品库需要会话标识把作品连回原对话。
            val workToolInCatalog = widgetToolInCatalog
            val workToolEnabled = workToolInCatalog && request.operation == AgentRuntimeWire.OP_CHAT
            val workToolExecutor = WorkToolExecutor(
                conversationId = conversationId,
                context = appContext,
                cancelled = { runController.isCancelled },
            )
            // 经验工具与聊天时间线同样依赖 UI 负载；来源任务标识取自本次运行。
            val experienceToolInCatalog = questionToolInCatalog && !isVoiceOverlay
            val experienceToolEnabled = experienceToolInCatalog && request.operation == AgentRuntimeWire.OP_CHAT && !privacyConversation
            val experienceToolExecutor = ExperienceToolExecutor(
                conversationId = conversationId,
                runId = request.runId,
            )
            // 结构化记忆：角色、隐私对话不使用，也不进入定时任务与语音浮层。
            val useMemoryRecords = memoryEnabled && roleplayContext == null && scheduledRunContext == null
            val memoryRecordToolInCatalog = useMemoryRecords && questionToolInCatalog && !isVoiceOverlay
            val memoryRecordToolEnabled = memoryRecordToolInCatalog && request.operation == AgentRuntimeWire.OP_CHAT
            val memoryRecordToolExecutor = MemoryRecordToolExecutor(
                conversationId = conversationId,
                runId = request.runId,
            )
            val runTools = buildRunTools(
                mcpTools = mcpTools,
                subagentAllowed = subagentAllowed(),
                includeHistoryTool = historyTool != null,
                includeCharacterMemoryTools = characterMemoryTools != null && memoryEnabled,
                includeScheduledManageTool = scheduledRunContext == null &&
                    supportsHistoryTool(request.operation),
                includeScheduledSelfRunTools = scheduledRunContext != null,
                includeImageGenTool = imageGenEnabled,
                includeTaskTools = taskToolExecutor != null,
                includeGoalTools = goalToolsEnabled,
                includeQuestionTool = questionToolInCatalog,
                includeWidgetTool = widgetToolInCatalog,
                includeWorkTool = workToolInCatalog,
                includeExperienceTools = experienceToolInCatalog,
                includeMemoryRecordTools = memoryRecordToolInCatalog,
                pluginTools = JSONArray().also(pluginSnapshot::appendModelTools),
            )
            val runToolFilter: ((JSONArray) -> JSONArray)? =
                if (scheduledRunContext != null && !scheduledRunContext.capabilities.guiTools) {
                    { sourceTools ->
                        JSONArray().also { filtered ->
                            for (index in 0 until sourceTools.length()) {
                                val tool = sourceTools.getJSONObject(index)
                                val name = tool.optJSONObject("function")?.optString("name").orEmpty()
                                if (!AgentToolRequirements.requiresGuiControl(name)) {
                                    filtered.put(tool)
                                }
                            }
                        }
                    }
                } else {
                    null
                }
            val runToolExecutor = AgentModelClient.ToolExecutor { call ->
                if (mapleDive && call.name == MapleDivePlan.NAME) {
                    MapleDivePlan.execute(
                        call, gatedExecutor, allowFinish = runGoal == null,
                        logger = AndroidAgentLogger,
                        hasPendingSteering = { runController.hasPendingSteering },
                        checkCancellation = runController::throwIfCancelled,
                    )
                } else if (call.name == UserQuestion.TOOL_NAME) {
                    if (!questionToolEnabled || !Prefs.isToolEnabled(call.name)) {
                        AgentModelClient.ToolResult(JSONObject().put("ok", false).put("code", "TOOL_NOT_AVAILABLE")
                            .put("message", "ask_user is not available in this run").toString())
                    } else {
                        guiRun?.release()
                        try {
                            session.userQuestions.execute(call)
                        } finally {
                            io.github.luy.xiaoleai.agent.phone.PhoneTaskMonitor.touch(request.runId)
                        }
                    }
                } else if (call.name == InlineWidget.TOOL_NAME) {
                    if (!widgetToolEnabled || !Prefs.isToolEnabled(call.name)) {
                        AgentModelClient.ToolResult(JSONObject().put("ok", false).put("code", "TOOL_NOT_AVAILABLE")
                            .put("message", "show_widget is not available in this run").toString())
                    } else {
                        widgetToolExecutor.execute(call)
                    }
                } else if (workToolExecutor.handles(call.name)) {
                    if (!workToolEnabled || !Prefs.isToolEnabled(call.name)) {
                        AgentModelClient.ToolResult(JSONObject().put("ok", false).put("code", "TOOL_NOT_AVAILABLE")
                            .put("message", "${call.name} is not available in this run").toString())
                    } else {
                        workToolExecutor.execute(call)
                    }
                } else if (experienceToolExecutor.handles(call.name)) {
                    if (!experienceToolEnabled || !Prefs.isToolEnabled(call.name)) {
                        AgentModelClient.ToolResult(JSONObject().put("ok", false).put("code", "TOOL_NOT_AVAILABLE")
                            .put("message", "${call.name} is not available in this run").toString())
                    } else {
                        experienceToolExecutor.execute(call)
                    }
                } else if (memoryRecordToolExecutor.handles(call.name)) {
                    if (!memoryRecordToolEnabled || !Prefs.isToolEnabled(call.name) || !memoryToolsEnabled()) {
                        AgentModelClient.ToolResult(JSONObject().put("ok", false).put("code", "TOOL_NOT_AVAILABLE")
                            .put("message", "${call.name} is not available in this run").toString())
                    } else {
                        memoryRecordToolExecutor.execute(call)
                    }
                } else if (call.name in ImageGenToolCatalog.names) {
                    if (!Prefs.isToolEnabled(call.name)) {
                        AgentModelClient.ToolResult(
                            JSONObject()
                                .put("ok", false)
                                .put("code", "TOOL_DISABLED")
                                .put("message", "工具 ${call.name} 已在工具列表中关闭，本次未执行")
                                .toString(),
                        )
                    } else {
                        imageGenToolExecutor.execute(call)
                    }
                } else if (call.name in ScheduledTaskToolCatalog.manageNames) {
                    scheduledToolExecutor.executeManage(call)
                } else if (call.name in ScheduledTaskToolCatalog.selfRunNames) {
                    scheduledToolExecutor.executeSelfRun(call)
                } else if (scheduledRunContext != null &&
                    !scheduledRunContext.capabilities.guiTools &&
                    AgentToolRequirements.requiresGuiControl(call.name)
                ) {
                    AgentModelClient.ToolResult(
                        JSONObject()
                            .put("ok", false)
                            .put("code", "GUI_DISABLED_IN_SCHEDULED_TASK")
                            .put("message", "当前定时任务未开启应用界面（GUI）操作权限，本次未执行")
                            .toString(),
                    )
                } else if (call.name in AgentSubagentToolCatalog.names) {
                    if (!subagentAllowed()) {
                        AgentModelClient.ToolResult(
                            JSONObject()
                                .put("ok", false)
                                .put("code", "SUBAGENT_DISABLED")
                                .put("message", "子代理权限已关闭")
                                .toString(),
                        )
                    } else if (call.name == AgentSubagentToolCatalog.PROFILE_TOOL_NAME) {
                        subagentExecutor.executeProfileManagement(call)
                    } else {
                        subagentExecutor.execute(call.round, call)
                    }
                } else if (taskToolExecutor != null && taskToolExecutor.handles(call.name)) {
                    taskToolExecutor.execute(call)
                } else if (call.name == AgentConversationToolCatalog.READ_HISTORY && historyTool != null) {
                    historyTool.execute(call)
                } else if (call.name in CharacterMemoryTools.NAMES && characterMemoryTools != null) {
                    if (!Prefs.isToolEnabled(call.name)) {
                        AgentModelClient.ToolResult(
                            JSONObject()
                                .put("ok", false)
                                .put("code", "TOOL_DISABLED")
                                .put("message", "工具 ${call.name} 已在工具列表中关闭，本次未执行")
                                .toString(),
                        )
                    } else {
                        characterMemoryTools.execute(call)
                    }
                } else gatedExecutor.execute(call).also { result ->
                    if (call.name == "memory_write") {
                        runCatching { JSONObject(result.content) }.getOrNull()
                            ?.takeIf { it.optBoolean("ok") }
                            ?.let {
                                ConversationMemoryPins.recordOwnWrite(
                                    conversationId,
                                    it.optString("revision"),
                                    groupScope = it.optString("scope") == "group",
                                )
                            }
                    }
                }
            }
            val completedResponse = AgentModelClient.complete(
                config = request.config,
                sessionId = request.effectiveModelSessionId,
                operationId = request.runId,
                initialUserMessageId = uiPayload?.promptMessageId(request.runId) ?: "user-${request.runId}",
                initialSupplementIndex = uiPayload?.lastSupplementIndex ?: 0,
                roleplayContext = roleplayContext,
                extensionContext = extensionContext,
                rewriteReply = request.operation == AgentRuntimeWire.OP_REWRITE_REPLY,
                compactOnly = request.operation == AgentRuntimeWire.OP_COMPACT,
                onContextSnapshot = { snapshot ->
                    // 压缩会把历史里的记忆写入摘要掉，下一轮需要重新注入最新记忆。
                    ConversationMemoryPins.forget(conversationId)
                    val committed = snapshot.copy(operationId = request.runId)
                    AgentRunCheckpointStore.saveContext(appContext, request.runId, committed)
                    session.updateContext(committed)
                },
                onTranscript = { transcript ->
                    AgentRunCheckpointStore.saveTranscript(appContext, request.runId, transcript)
                    session.updateTranscript(transcript)
                },
                capabilitiesProvider = { AgentToolCapabilities.capture(appContext, mapleDive) },
                prompt = request.prompt,
                assistantScreenContext = request.assistantScreenContext,
                extraSystemContext = listOfNotNull(
                    // 现状：设备、日期、语言、访问权限与文件引用方式。改写回复不需要。
                    runCatching {
                        io.github.luy.xiaoleai.agent.model.AgentSituationPrompt.build(
                            facts = io.github.luy.xiaoleai.agent.model.AgentSituationPrompt.capture(appContext),
                            fileTools = request.config.terminalTools && (!mapleDive ||
                                io.github.luy.xiaoleai.agent.model.AgentFileReferencePromptCodec.parse(request.prompt).references.isNotEmpty()),
                            roleplay = roleplayContext != null,
                        )
                    }.getOrNull().takeIf { request.operation != AgentRuntimeWire.OP_REWRITE_REPLY },
                    scheduledRunContext?.buildSystemGuidance(),
                    // Ultra：带原生 `ultra` 档的 GPT 型号由思考强度本身承担，不附指引（服务端不接受时请求层
                    // 降到最高档并补上指引）；其他模型发送最高档，靠这段指引按 Ultra 编排。
                    AgentUltraGuidance.SYSTEM_GUIDANCE.takeIf {
                        request.config.ultraMode && request.config.subagentTools &&
                            !NativeUltraEffort.declared(request.config)
                    },
                    AgentTaskPrompts.toolGuidance(goalTools = goalToolsEnabled).takeIf {
                        taskToolExecutor != null && (!mapleDive || runGoal != null)
                    },
                    runGoal?.let(AgentTaskPrompts::goalContext),
                    // 普通对话按适用条件带上已验证经验；角色会话、定时任务和改写回复不带。
                    ExperienceContextPrompt.build().takeIf {
                        request.operation == AgentRuntimeWire.OP_CHAT &&
                            roleplayContext == null && scheduledRunContext == null && !privacyConversation
                    },
                    BehaviorGuidance.build(
                        behaviorSettings.copy(
                            budgets = behaviorSettings.budgets + (behaviorSettings.resourceMode to runBudget),
                        ),
                    ).takeIf {
                        roleplayContext == null && request.operation != AgentRuntimeWire.OP_REWRITE_REPLY
                    },
                ).filter(String::isNotBlank).joinToString(separator = "\n\n"),
                mapleDive = mapleDive,
                logger = AndroidAgentLogger,
                toolFilter = runToolFilter,
                goalContinuation = goalContinuation,
                // 只有普通对话轮次接收后台子代理结果；其他操作不开放子代理工具。
                backgroundWork = subagentExecutor.takeIf { request.operation == AgentRuntimeWire.OP_CHAT },
                toolExecutor = runToolExecutor,
                images = request.images,
                history = request.history,
                runController = runController,
                skillContext = skillContext,
                pluginContext = pluginContext,
                skillReferences = if (request.operation == AgentRuntimeWire.OP_CHAT && scheduledRunContext == null) {
                    val references = localSkills.copy(installedSkills = localSkills.installedSkills + pluginContext?.available(user = true).orEmpty())
                    SkillReferenceProjection(references, { pluginContext?.stillAvailable(it) != false }) { entry ->
                        if (entry.source.startsWith("plugin:")) pluginContext?.load(entry, user = true)
                        else skillLoader.load(entry, "用户在对话中引用 Skill")
                    }
                } else null,
                mcpReferences = if (request.operation == AgentRuntimeWire.OP_CHAT && scheduledRunContext == null) {
                    io.github.luy.xiaoleai.agent.mcp.McpReferenceProjection(mcpSnapshot)
                } else null,
                memoryContext = if (useMemoryRecords && request.operation == AgentRuntimeWire.OP_CHAT) {
                    memoryContext.copy(
                        recordContent = MemoryRecordsPrompt.build(
                            writable = memoryRecordToolEnabled && Prefs.isToolEnabled(MemoryRecordToolCatalog.WRITE_TOOL_NAME),
                        ),
                    )
                } else memoryContext,
                additionalTools = AgentApprovalGate.extendTools(appContext, runTools, mapleDive),
                executionContext = executor.terminalExecutionContext,
            ) { event ->
                timing.accept(event)
                acceptEvent(
                    session,
                    event,
                    archivedEvents,
                    entrySurfaceGuard,
                    checkpointRecorder,
                )
            }
            response = completedResponse
            AgentRuntimeWire.RunResult(
                runId = request.runId,
                ok = true,
                content = completedResponse.content,
                reasoningContent = completedResponse.reasoningContent,
                showCaption = completedResponse.showCaption,
                transcript = completedResponse.transcript,
                contextSnapshot = completedResponse.contextSnapshot?.copy(operationId = request.runId),
                operation = request.operation,
                rewriteTargetMessageId = request.rewriteTargetMessageId,
            )
            }
        } catch (throwable: Throwable) {
            // 失败时历史是否完整落盘不确定，放弃固定的记忆快照；记忆未变时重新注入的内容逐字节相同。
            ConversationMemoryPins.forget(memoryConversationId)
            cancelled = runController.isCancelled || throwable is AgentRunCancelledException
            val modelFailure = throwable as? AgentModelExecutionException
            val requestFailure = modelFailure?.cause as? AgentModelFailure
            val errorCode = when {
                cancelled -> null
                requestFailure?.balanceExhausted == true -> AgentRuntimeWire.ERROR_BALANCE_EXHAUSTED
                else -> requestFailure?.code
            }
            val message = if (cancelled) {
                AgentApprovalGate.stopReasonText(appContext, request.runId)
                    ?: AppStrings.get(R.string.runtime_err_stopped, "已停止")
            } else {
                throwable.message ?: throwable.javaClass.simpleName
            }
            if (cancelled) {
                AndroidAgentLogger.info("Agent runtime stopped")
            } else {
                AndroidAgentLogger.error(
                    "Agent runtime failed: type=${throwable.safeLogType()}, " +
                        "model_code=${requestFailure?.code.orEmpty()}, " +
                        "cause_type=${requestFailure?.cause?.safeLogType().orEmpty()}"
                )
                val event = AgentEvent.RunFailed(message)
                runCatching {
                    acceptEvent(
                        session,
                        event,
                        archivedEvents,
                        entrySurfaceGuard,
                        checkpointRecorder,
                    )
                }.onFailure { checkpointFailure ->
                    AndroidAgentLogger.error(
                        "Agent runtime failure checkpoint failed: " +
                            "type=${checkpointFailure.safeLogType()}"
                    )
                    session.emit(event)
                }
            }
            AgentRuntimeWire.RunResult(
                runId = request.runId,
                ok = false,
                content = "",
                error = message,
                errorCode = errorCode,
                reasoningContent = modelFailure?.reasoningContent.orEmpty(),
                transcript = modelFailure?.transcript.orEmpty(),
                contextSnapshot = modelFailure?.contextSnapshot?.copy(operationId = request.runId) ?: session.contextSnapshot,
                operation = request.operation,
                rewriteTargetMessageId = request.rewriteTargetMessageId,
                isImageGeneration = request.config.isImageGeneration,
            )
        } finally {
            subagentRunExecutor?.let { executor ->
                SubagentBackgroundRegistry.unregister(request.runId, executor)
                runCatching { executor.stopBackgroundRuns() }
            }
            runCatching { approvalGate?.finish(ok = response != null, cancelled = cancelled) }
            runCatching { toolsBinding?.close() }
            runCatching { toolExecutor?.close() }
            runCatching { guiRun?.close() }
            runCatching { browserBinding?.close() }
        }

        if (cancelled && session.isTerminal) {
            runCatching {
                persistArtifacts(snapshotRequest(request), result, snapshotArchivedEvents(archivedEvents))
            }.onFailure { throwable ->
                AndroidAgentLogger.error(
                    "Agent runtime cancelled result persistence failed: " +
                        "type=${throwable.safeLogType()}"
                )
            }
            return Outcome(
                result = result,
                entrySurfaceGuard = entrySurfaceGuard,
                shouldUpdateHost = true,
            )
        }

        val completedRequest = runCatching { snapshotRequest(request) }
            .getOrElse { throwable ->
                AndroidAgentLogger.error(
                    "Agent runtime request snapshot failed: type=${throwable.safeLogType()}"
                )
                request
            }
        val committed = session.complete(result) {
            runCatching { checkpointRecorder?.seal() }
                .onFailure { throwable ->
                    AndroidAgentLogger.error(
                        "Agent runtime checkpoint seal failed: type=${throwable.safeLogType()}"
                    )
                }
            runCatching { persistArtifacts(completedRequest, result, snapshotArchivedEvents(archivedEvents)) }
                .onFailure { throwable ->
                    AndroidAgentLogger.error(
                        "Agent runtime artifact persistence failed: type=${throwable.safeLogType()}"
                    )
                }
        }
        return Outcome(
            result = result,
            entrySurfaceGuard = entrySurfaceGuard,
            completedRequest = completedRequest.takeIf { committed },
            response = response.takeIf { committed },
            shouldUpdateHost = committed,
        )
    }

    private fun acceptEvent(
        session: AgentRuntimeSession,
        event: AgentEvent,
        archivedEvents: MutableList<AgentEvent>?,
        entrySurfaceGuard: EntrySurfaceGuard?,
        checkpointRecorder: AgentRunCheckpointRecorder?,
    ) {
        checkpointRecorder?.accept(event)
        if (!session.emit(event)) return
        // 多 Subagent 并发会跨线程回调 acceptEvent；只缓存可落盘事件，避免瞬态进度堆积内存。
        if (archivedEvents != null) {
            event.recoveryProjection()?.let { durable ->
                synchronized(archivedEvents) {
                    archivedEvents.add(durable)
                }
            }
        }
        if (event is AgentEvent.ModelRetryScheduled) {
            AndroidAgentLogger.warn("Agent runtime event: ${event.toLogLine()}")
        } else if (event !is AgentEvent.AssistantBlockDelta) {
            AndroidAgentLogger.debug { "Agent runtime event: ${event.toLogLine()}" }
        }
        runCatching { onAcceptedEvent(event, entrySurfaceGuard) }
            .onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_event_projection_failed") {
                    "Agent runtime event projection failed: type=${throwable.safeLogType()}"
                }
            }
    }

    private fun snapshotArchivedEvents(archivedEvents: MutableList<AgentEvent>?): List<AgentEvent> {
        if (archivedEvents == null) return emptyList()
        return synchronized(archivedEvents) { archivedEvents.toList() }
    }

    companion object {
        internal fun supportsHistoryTool(operation: String): Boolean =
            operation == AgentRuntimeWire.OP_CHAT || operation == AgentRuntimeWire.OP_COMPACT

        internal fun buildRunTools(
            mcpTools: JSONArray,
            subagentAllowed: Boolean,
            includeHistoryTool: Boolean,
            includeCharacterMemoryTools: Boolean,
            isToolEnabled: (String) -> Boolean = Prefs::isToolEnabled,
            includeScheduledManageTool: Boolean = false,
            includeScheduledSelfRunTools: Boolean = false,
            includeImageGenTool: Boolean = false,
            includeTaskTools: Boolean = false,
            includeGoalTools: Boolean = false,
            includeQuestionTool: Boolean = false,
            includeWidgetTool: Boolean = false,
            includeWorkTool: Boolean = false,
            includeExperienceTools: Boolean = false,
            includeMemoryRecordTools: Boolean = false,
            pluginTools: JSONArray = JSONArray(),
        ): JSONArray = JSONArray(mcpTools.toString()).also { tools ->
            for (index in 0 until pluginTools.length()) tools.put(JSONObject(pluginTools.getJSONObject(index).toString()))
            if (subagentAllowed) AgentSubagentToolCatalog.appendSchemas(tools)
            if (includeHistoryTool) tools.put(AgentConversationToolCatalog.schema())
            if (includeQuestionTool && isToolEnabled(UserQuestion.TOOL_NAME)) tools.put(AgentQuestionToolCatalog.schema())
            if (includeWidgetTool && isToolEnabled(InlineWidget.TOOL_NAME)) tools.put(InlineWidgetToolCatalog.schema())
            if (includeWorkTool) WorkToolCatalog.appendSchemas(tools, isToolEnabled)
            if (includeExperienceTools) ExperienceToolCatalog.appendSchemas(tools, isToolEnabled)
            if (includeMemoryRecordTools) MemoryRecordToolCatalog.appendSchemas(tools, isToolEnabled)
            if (includeTaskTools) AgentTaskToolCatalog.appendPlanTool(tools)
            if (includeTaskTools && includeGoalTools) AgentTaskToolCatalog.appendGoalTools(tools)
            if (includeScheduledManageTool) ScheduledTaskToolCatalog.appendManageTool(tools)
            if (includeScheduledSelfRunTools) ScheduledTaskToolCatalog.appendSelfRunTools(tools)
            if (includeImageGenTool) ImageGenToolCatalog.appendTo(tools)
            if (includeCharacterMemoryTools) {
                val temp = JSONArray().also(CharacterMemoryTools::appendSchemas)
                for (index in 0 until temp.length()) {
                    val schema = temp.getJSONObject(index)
                    val name = schema.getJSONObject("function").getString("name")
                    if (isToolEnabled(name)) {
                        tools.put(schema)
                    }
                }
            }
        }
    }
}
