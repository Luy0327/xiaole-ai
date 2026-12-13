package ai.xiaole.app.agent.runtime

import android.content.Context
import ai.xiaole.app.R
import ai.xiaole.app.agent.accessibility.AgentAccessibilityKeeper
import ai.xiaole.app.agent.browser.BrowserSessionRegistry
import ai.xiaole.app.agent.model.AgentConversationCodec
import ai.xiaole.app.agent.plan.AgentPlanStore
import ai.xiaole.app.agent.model.catalog.AgentConversationToolCatalog
import ai.xiaole.app.agent.tool.chat.ConversationHistoryTool
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.agent.model.provider.AgentModelExecutionException
import ai.xiaole.app.agent.model.provider.AgentModelFailure
import ai.xiaole.app.agent.model.provider.AgentHttpClient
import ai.xiaole.app.agent.imagegen.ImageGenToolCatalog
import ai.xiaole.app.agent.imagegen.ImageGenToolExecutor
import ai.xiaole.app.agent.memory.AgentMemoryContext
import ai.xiaole.app.agent.memory.AgentMemoryContextBuilder
import ai.xiaole.app.agent.memory.ConversationMemoryPins
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.StructuredMemoryPins
import ai.xiaole.app.agent.companion.content.CompanionToolContext
import ai.xiaole.app.agent.companion.device.CompanionDeviceGuidance
import ai.xiaole.app.agent.companion.life.CompanionLifeRuntime
import ai.xiaole.app.agent.companion.relationships.CompanionRelationshipRuntime
import ai.xiaole.app.agent.memory.core.StructuredMemoryRuntime
import ai.xiaole.app.agent.roleplay.CharacterMemoryTools
import ai.xiaole.app.agent.roleplay.RoleplayRunContext
import ai.xiaole.app.agent.scheduler.ScheduledDecisionFlow
import ai.xiaole.app.agent.scheduler.ScheduledTaskRunContext
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.repository.ScheduledTaskRepository
import ai.xiaole.app.agent.scheduler.ScheduledTaskToolCatalog
import ai.xiaole.app.agent.scheduler.ScheduledTaskToolExecutor
import ai.xiaole.app.agent.subagent.AgentSubagentToolCatalog
import ai.xiaole.app.agent.subagent.SubagentExecutor
import ai.xiaole.app.agent.mcp.McpRunSnapshot
import ai.xiaole.app.agent.mcp.McpToolExecutor
import ai.xiaole.app.agent.mcp.RoutingToolExecutor
import ai.xiaole.app.agent.overlay.AgentOverlayVisibilityPolicy
import ai.xiaole.app.agent.skill.SkillCompatibilityChecker
import ai.xiaole.app.agent.skill.SkillContext
import ai.xiaole.app.agent.skill.SkillRuntime
import ai.xiaole.app.agent.skill.PublicGitHubSkillSource
import ai.xiaole.app.agent.tool.AgentLocalTools
import ai.xiaole.app.ui.MainActivity
import ai.xiaole.app.agent.companion.CompanionToolInvocationPolicy
import ai.xiaole.app.agent.companion.device.CompanionDeviceContextExecutor
import ai.xiaole.app.agent.tool.AgentToolRequirements
import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.agent.tool.StructuredMemoryToolContext
import ai.xiaole.app.agent.tool.PendingSkillConflictCapabilityParser
import ai.xiaole.app.agent.tool.ToolExecutionDecision
import ai.xiaole.app.agent.voice.XiaoleAssistantOverlayService
import ai.xiaole.app.config.Prefs
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.AppStrings
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.repository.AgentMemoryRepository
import ai.xiaole.app.data.repository.ImageGenSettingsRepository
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload
import ai.xiaole.app.agent.runtime.archive.AgentRunArchiveStore
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointRecorder
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.archive.recoveryProjection
import ai.xiaole.app.agent.runtime.PendingDecisionNotice
import ai.xiaole.app.agent.runtime.PendingDecisionNotificationCenter
import ai.xiaole.app.agent.runtime.DecisionRisk
import ai.xiaole.app.agent.runtime.DecisionDestination
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceipt
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceiptStore
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import ai.xiaole.app.agent.runtime.decision.RuntimeToolDecisionPolicy
import ai.xiaole.app.autonomy.AutonomyDomain
import ai.xiaole.app.autonomy.AutonomyPolicyStoreProvider
import ai.xiaole.app.autonomy.ActionRisk
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import ai.xiaole.app.agent.runtime.ipc.AgentEvent
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload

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
        var cancelled = false
        var checkpointRecorder: AgentRunCheckpointRecorder? = null
        val timing = AgentRunTiming(AndroidAgentLogger)

        // 失败清理需要在 try 外拿到会话 id。
        var memoryConversationId: String? = null
        val result = try {
            val contextWindow = request.config.knownContextWindow
            checkpointRecorder = AgentRunCheckpointRecorder.create(appContext, request)
            entrySurfaceGuard = EntrySurfaceGuard.from(
                handoff = request.handoff,
                logger = AndroidAgentLogger,
                voiceSurfaceDismissal = {
                    XiaoleAssistantOverlayService.dismissForForegroundOperation(appContext)
                },
            )
            val skillIndexService = SkillRuntime.createIndexService(appContext)
            val skillLoader = SkillRuntime.createLoader(appContext)
            val skillResourceReader = SkillRuntime.createResourceReader(appContext)
            val skillPackageInstaller = SkillRuntime.createPackageInstaller(appContext)
            val githubSkillSource = PublicGitHubSkillSource(
                cacheRoot = appContext.cacheDir,
                baseClient = AgentHttpClient.client,
            )
            val skillContext = SkillContext(
                installedSkills = skillIndexService.listInstalledSkills()
                    .filter { SkillCompatibilityChecker.evaluate(it).available },
            )
            val memoryEnabled = runBlocking { AgentMemoryRepository.isEnabled() }
            val uiPayload = request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
                ?.let { AgentUiHandoffPayload.from(it.payload) }
            val scheduledRunContext = request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE }
                ?.let { AgentExternalArchivePayload.from(it.payload)?.adapterPayload }
                ?.let(ScheduledTaskRunContext::fromAdapterPayload)
            val conversationId = uiPayload?.conversationId
                ?.takeIf { it.isNotBlank() }
            val originUserPrompt = if (uiPayload != null && !conversationId.isNullOrBlank()) {
                runCatching {
                    val messageId = uiPayload.promptMessageId(request.runId)
                    val stored = runBlocking(Dispatchers.IO) {
                        XiaoleDatabase.get(appContext).conversationDao()
                            .messageContents(conversationId, listOf(messageId))
                    }.firstOrNull()
                    stored?.content.orEmpty()
                }.getOrDefault("")
            } else {
                ""
            }
            val structuredMemoryEnabled =
                memoryEnabled && request.operation == AgentRuntimeWire.OP_CHAT &&
                    !conversationId.isNullOrBlank()
            // Manual compaction must publish the same tool catalog as chat so the Provider
            // prefix remains reusable. The compact request uses tool_choice=none, so these
            // tools are catalog-only in that operation and are never executed.
            val structuredMemoryToolCatalogEnabled =
                memoryEnabled && request.operation in setOf(
                    AgentRuntimeWire.OP_CHAT,
                    AgentRuntimeWire.OP_COMPACT,
                ) && !conversationId.isNullOrBlank()
            memoryConversationId = conversationId
            val roleplayContext = conversationId?.let { id ->
                runBlocking { RoleplayRunContext.resolve(appContext, id, contextWindow, memoryEnabled) }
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
                    XiaoleDatabase.get(appContext).conversationDao().hasAssistantMessage(conversationId, target)
                }) {
                    AppStrings.get(
                        R.string.runtime_err_rewrite_target_not_found,
                        "角色回复目标不存在或不属于当前会话",
                    )
                }
            }
            val characterMemoryTools = roleplayContext?.let { roleplay ->
                CharacterMemoryTools(appContext, roleplay.characterId) {
                    runBlocking { AgentMemoryRepository.isEnabled() }
                }
            }
            val memoryContext = if (memoryEnabled) {
                runCatching {
                    ConversationMemoryPins.contextFor(
                        conversationId = conversationId,
                        snapshot = AgentMemoryRepository.snapshot(),
                        contextWindow = request.config.contextWindow,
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
            if (request.config.terminalTools || request.config.deviceDirectTools) {
                // 启动探测由 App 拥有；模型首轮等待其结果，并在历史曾授权但临时未就绪时自动复检。
                runController.throwIfCancelled()
                ai.xiaole.app.agent.device.RootAccess.awaitOrRetryIfPreviouslyGranted(appContext)
            }
            val pendingSkillConflict = PendingSkillConflictCapabilityParser.parse(request.history)
            val mcpSnapshot = if (scheduledRunContext?.capabilities?.mcpTools == false) {
                McpRunSnapshot.EMPTY
            } else {
                runBlocking {
                    runCatching { McpRunSnapshot.load() }.getOrElse { throwable ->
                        AndroidAgentLogger.warnThrottled("agent_mcp_snapshot_failed") {
                            "MCP tool snapshot unavailable: type=${throwable.safeLogType()}"
                        }
                        McpRunSnapshot.EMPTY
                    }
                }
            }
            val mcpTools = JSONArray().also(mcpSnapshot::appendModelTools)
            val browserKey = AgentConversationIdentity.fromHandoff(request.handoff, request.runId)
            browserBinding = BrowserSessionRegistry.acquireRun(browserKey, request.runId)
            guiRun = guiControl.openRun(request.runId, runController) { status ->
                acceptEvent(
                    session, AgentEvent.GuiControlChanged(status), archivedEvents,
                    entrySurfaceGuard, checkpointRecorder,
                )
            }
            val planStore = AgentPlanStore()
            val executor = AgentLocalTools(
                context = appContext,
                logger = AndroidAgentLogger,
                browserRunId = request.runId,
                browserSession = BrowserSessionRegistry.get(browserKey),
                guiControl = guiRun,
                imageBudgetProvider = {
                    ai.xiaole.app.agent.media.ModelImageBudget.forProviderType(request.config.providerType)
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
                memoryToolsEnabled = {
                    runBlocking { AgentMemoryRepository.isEnabled() }
                },
                memoryWritable = roleplayContext == null,
                structuredMemory = conversationId?.takeIf { structuredMemoryEnabled }?.let { id ->
                    StructuredMemoryToolContext(
                        conversationId = id,
                        currentUserMessageId = uiPayload.promptMessageId(request.runId),
                        owner = roleplayContext?.characterId?.let(MemoryOwnerKey::character)
                            ?: MemoryOwnerKey.Assistant,
                        writable = roleplayContext == null,
                        explicitCurrentUserIntent = request.operation == AgentRuntimeWire.OP_CHAT &&
                            scheduledRunContext == null && originUserPrompt.isNotBlank(),
                        chatOperation = request.operation == AgentRuntimeWire.OP_CHAT && scheduledRunContext == null,
                        runId = request.runId,
                        taskId = uiPayload.taskIdOrFallback(request.runId),
                        originUserPrompt = originUserPrompt,
                        remoteReflectEventsEnabled = ai.xiaole.app.data.repository.memory.CompanionMemoryPolicyRepository(appContext)
                            .isRemoteReflectEventsEnabled(roleplayContext?.characterId?.let(MemoryOwnerKey::character) ?: MemoryOwnerKey.Assistant),
                        providerLocal = false,
                    )
                },
                companionToolsEnabled = true,
                companionWritesEnabled = request.operation == AgentRuntimeWire.OP_CHAT && scheduledRunContext == null,
                companionContent = roleplayContext?.characterId?.let { characterId ->
                    CompanionToolContext(
                        owner = MemoryOwnerKey.character(characterId),
                        conversationId = conversationId.orEmpty(),
                    )
                },
                companionUserPrompt = originUserPrompt,
                companionWritable = roleplayContext != null && request.operation == AgentRuntimeWire.OP_CHAT &&
                    uiPayload != null && scheduledRunContext == null && originUserPrompt.isNotBlank() &&
                    CompanionToolInvocationPolicy.allowsAnyCreativeWrite(originUserPrompt),
                deviceInvocationEvidence = {
                    val capabilities = if (uiPayload != null && scheduledRunContext == null &&
                        request.operation == AgentRuntimeWire.OP_CHAT && originUserPrompt.isNotBlank()
                    ) CompanionToolInvocationPolicy.explicitDeviceCapabilities(originUserPrompt) else emptySet()
                    CompanionDeviceContextExecutor.InvocationEvidence(
                        explicitUserRequest = capabilities.isNotEmpty(),
                        appForeground = MainActivity.isInForeground,
                        verifiedAtMillis = System.currentTimeMillis(),
                        allowedCapabilities = capabilities,
                    )
                },
                planStore = planStore,
                screenshotExcludedPackages = {
                    entrySurfaceGuard?.consumeScreenshotExcludedPackages().orEmpty()
                },
                beforeToolExecution = { toolName ->
                    val requiresAccessibility =
                        AgentToolRequirements.requiresAccessibility(toolName)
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
                skillLoader = skillLoader,
                skillResourceReader = skillResourceReader,
                githubSkillSource = githubSkillSource,
                skillPackageInstaller = skillPackageInstaller,
                runAvailableSkillIds = skillContext.installedSkills.mapTo(mutableSetOf()) { it.id },
                pendingSkillConflict = pendingSkillConflict,
                virtualDisplayEnabled = { currentPermissions().virtualDisplay },
            )
            val routingExecutor = RoutingToolExecutor(
                local = executor,
                mcp = McpToolExecutor(mcpSnapshot),
            )
            val gatedExecutor = AgentModelClient.ToolExecutor { call ->
                val gate = gateToolCall(
                    session = session,
                    request = request,
                    call = call,
                    checkpointRecorder = checkpointRecorder,
                    archivedEvents = archivedEvents,
                    entrySurfaceGuard = entrySurfaceGuard,
                )
                val blocked = gate.blocked
                if (blocked != null) return@ToolExecutor blocked
                val result = routingExecutor.execute(call)
                gate.receipt?.let { receipt ->
                    if (isSuccessfulToolResult(result)) {
                        AgentActionReceiptStore.record(appContext, receipt)
                    }
                }
                result
            }
            toolExecutor = routingExecutor
            toolsBinding = runController.register(routingExecutor::close)
            timing.preparationFinished(skillContext.installedSkills.size)
            // 手动压缩复用主会话工具目录以保持 Provider 前缀缓存，必须暴露与 OP_CHAT 一致的 conversation_history。
            val historyTool = if (supportsHistoryTool(request.operation)) {
                val id = conversationId
                if (id != null) {
                    ConversationHistoryTool {
                        val checkpoint = runBlocking { XiaoleDatabase.get(appContext).conversationDao().contextCheckpoint(id) }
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
                    ConversationHistoryTool { baseHistory + session.transcript }
                }
            } else null
            val subagentAllowed = {
                request.config.subagentTools && currentPermissions().subagentTools
            }
            val subagentExecutor = SubagentExecutor(
                conversationKey = browserKey,
                parentController = runController,
                configProvider = {
                    val rawSubagentConfig = runBlocking {
                        RuntimeConfigRepository.subagentRuntimeConfig(request.config)
                    }
                    AgentRuntimePolicy.constrain(rawSubagentConfig, currentPermissions())
                },
                capabilitiesProvider = { AgentToolCapabilities.capture(appContext) },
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
            )
            val scheduledToolExecutor = ScheduledTaskToolExecutor(
                context = appContext,
                activeRunContext = scheduledRunContext,
            )
            val imageGenEnabled = runBlocking {
                runCatching { ImageGenSettingsRepository.settings().enabled }.getOrDefault(false)
            } && Prefs.isToolEnabled(ImageGenToolCatalog.TOOL_NAME) &&
                request.operation == AgentRuntimeWire.OP_CHAT
            val isVoiceOverlay = request.handoff?.source == AgentRuntimeWire.XIAOLE_VOICE_HANDOFF_SOURCE
            val imageGenToolExecutor = ImageGenToolExecutor(
                context = appContext,
                conversationId = conversationId,
                sessionKey = conversationId ?: request.effectiveModelSessionId,
                currentTurnUserImages = {
                    // 助手浮层自动采集的屏幕截图不属于用户授权附件，避免误传给第三方生图服务。
                    if (isVoiceOverlay) emptyList()
                    else request.images.filterNot { it.preserveOriginal }
                },
                runController = runController,
                characterName = roleplayContext?.characterName,
                characterAppearance = roleplayContext?.card?.description.orEmpty().trim().take(1_200),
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
                includeCharacterImageModes = roleplayContext != null,
            )
            val scheduledToolFilter: ((JSONArray) -> JSONArray)? =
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
                if (call.name in ImageGenToolCatalog.names) {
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
                                .put("message", "Subagent 权限已关闭")
                                .toString(),
                        )
                    } else if (call.name == AgentSubagentToolCatalog.PROFILE_TOOL_NAME) {
                        subagentExecutor.executeProfileManagement(call)
                    } else {
                        subagentExecutor.execute(call.round, call)
                    }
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
                            ?.let { ConversationMemoryPins.recordOwnWrite(conversationId, it.optString("revision")) }
                    }
                    if (call.name == "memory_remember" || call.name == "memory_forget") {
                        StructuredMemoryPins.forget(conversationId)
                    }
                }
            }
            val structuredMemoryContext = if (structuredMemoryEnabled) {
                val owner = roleplayContext?.characterId?.let(MemoryOwnerKey::character)
                    ?: MemoryOwnerKey.Assistant
                try {
                    runBlocking(Dispatchers.IO) {
                        StructuredMemoryRuntime.recallForRun(
                            context = appContext,
                            conversationId = conversationId,
                            owner = owner,
                            query = request.prompt.takeLast(240),
                            writable = roleplayContext == null,
                        )
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    AndroidAgentLogger.warnThrottled("structured_memory_recall_failed") {
                        "Structured memory recall unavailable: type=${failure.safeLogType()}"
                    }
                    StructuredMemoryRuntime.disabled
                }
            } else {
                StructuredMemoryRuntime.disabled
            }
            val companionOwner = roleplayContext?.characterId?.let(MemoryOwnerKey::character)
                ?: MemoryOwnerKey.Assistant
            val companionLifeBlock = roleplayContext?.characterId?.let {
                try {
                    runBlocking(Dispatchers.IO) {
                        CompanionLifeRuntime.systemBlock(
                            context = appContext,
                            owner = MemoryOwnerKey.character(it),
                        )
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    AndroidAgentLogger.warnThrottled("companion_life_context_failed") {
                        "Companion life context unavailable: type=${failure.safeLogType()}"
                    }
                    ""
                }
            }.orEmpty()
            val companionDeviceGuidanceBlock = if (roleplayContext != null) {
                CompanionDeviceGuidance.systemBlock()
            } else {
                ""
            }
            val companionRelationshipBlock = try {
                runBlocking(Dispatchers.IO) {
                    CompanionRelationshipRuntime.systemBlock(appContext, companionOwner)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                AndroidAgentLogger.warnThrottled("companion_relationship_context_failed") {
                    "Companion relationship context unavailable: type=${failure.safeLogType()}"
                }
                ""
            }
            val extraSystemContext = listOf(
                scheduledRunContext?.buildSystemGuidance().orEmpty(),
                structuredMemoryContext.stable.systemBlock,
                companionLifeBlock,
                companionRelationshipBlock,
                companionDeviceGuidanceBlock,
            ).filter(String::isNotBlank).joinToString("\n\n")
            val completedResponse = AgentModelClient.complete(
                config = request.config,
                sessionId = request.effectiveModelSessionId,
                operationId = request.runId,
                initialUserMessageId = uiPayload?.promptMessageId(request.runId) ?: "user-${request.runId}",
                initialSupplementIndex = uiPayload?.lastSupplementIndex ?: 0,
                roleplayContext = roleplayContext,
                rewriteReply = request.operation == AgentRuntimeWire.OP_REWRITE_REPLY,
                structuredMemoryTools = structuredMemoryToolCatalogEnabled,
                companionTools = roleplayContext != null,
                structuredMemoryBlock = structuredMemoryContext.dynamicUserMessageBlock,
                compactOnly = request.operation == AgentRuntimeWire.OP_COMPACT,
                onContextSnapshot = { snapshot ->
                    // 压缩会把历史里的记忆写入摘要掉，下一轮需要重新注入最新记忆。
                    ConversationMemoryPins.forget(conversationId)
                    StructuredMemoryPins.forget(conversationId)
                    val committed = snapshot.copy(operationId = request.runId)
                    AgentRunCheckpointStore.saveContext(appContext, request.runId, committed)
                    session.updateContext(committed)
                },
                onTranscript = { transcript ->
                    AgentRunCheckpointStore.saveTranscript(appContext, request.runId, transcript)
                    session.updateTranscript(transcript)
                },
                capabilitiesProvider = { AgentToolCapabilities.capture(appContext) },
                prompt = request.prompt,
                assistantScreenContext = request.assistantScreenContext,
                extraSystemContext = extraSystemContext,
                toolFilter = scheduledToolFilter,
                toolExecutor = runToolExecutor,
                images = request.images,
                history = request.history,
                runController = runController,
                skillContext = skillContext,
                memoryContext = memoryContext,
                additionalTools = runTools,
                executionContext = executor.terminalExecutionContext,
                planStore = planStore,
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
                transcript = completedResponse.transcript,
                contextSnapshot = completedResponse.contextSnapshot?.copy(operationId = request.runId),
                operation = request.operation,
                rewriteTargetMessageId = request.rewriteTargetMessageId,
            )
        } catch (throwable: Throwable) {
            // 失败时历史是否完整落盘不确定，放弃固定的记忆快照；记忆未变时重新注入的内容逐字节相同。
            ConversationMemoryPins.forget(memoryConversationId)
            StructuredMemoryPins.forget(memoryConversationId)
            cancelled = runController.isCancelled || throwable is AgentRunCancelledException
            val modelFailure = throwable as? AgentModelExecutionException
            val message = if (cancelled) {
                AppStrings.get(R.string.runtime_err_stopped, "已停止")
            } else {
                throwable.message ?: throwable.javaClass.simpleName
            }
            if (cancelled) {
                AndroidAgentLogger.info("Agent runtime stopped")
            } else {
                val requestFailure = modelFailure?.cause as? AgentModelFailure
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
                reasoningContent = modelFailure?.reasoningContent.orEmpty(),
                transcript = modelFailure?.transcript.orEmpty(),
                contextSnapshot = modelFailure?.contextSnapshot?.copy(operationId = request.runId) ?: session.contextSnapshot,
                operation = request.operation,
                rewriteTargetMessageId = request.rewriteTargetMessageId,
            )
        } finally {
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

    /**
     * 动作边界门：只有需要确认的动作才创建 Decision。
     * Decision 与续行材料先原子落盘，再发布；裁决由 UI 写入同一 checkpoint，本 Run 原地等待，
     * 不新建 runId、不重新从 prompt 启动。
     */
    private data class GateOutcome(
        val blocked: AgentModelClient.ToolResult? = null,
        val receipt: AgentActionReceipt? = null,
    )

    private fun gateToolCall(
        session: AgentRuntimeSession,
        request: AgentRuntimeWire.RunRequest,
        call: AgentModelClient.ToolCall,
        checkpointRecorder: AgentRunCheckpointRecorder?,
        archivedEvents: MutableList<AgentEvent>?,
        entrySurfaceGuard: EntrySurfaceGuard?,
    ): GateOutcome {
        val action = RuntimeToolDecisionPolicy.classify(call) ?: return GateOutcome()
        val payload = request.handoff
            ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
            ?.let { AgentUiHandoffPayload.from(it.payload) }
        val scheduledTaskId = request.handoff
            ?.takeIf { it.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE }
            ?.let { AgentExternalArchivePayload.from(it.payload)?.adapterPayload }
            ?.let(ScheduledTaskRunContext::fromAdapterPayload)
            ?.taskId
        val taskId = payload?.taskIdOrFallback(request.runId) ?: scheduledTaskId ?: request.runId
        fun receipt(decisionId: String?): AgentActionReceipt = AgentActionReceiptStore.newReceipt(
            runId = request.runId,
            taskId = taskId,
            decisionId = decisionId,
            toolName = call.name,
            domain = action.domain,
            risk = action.risk,
            reversible = action.reversible,
            target = action.target,
            summary = action.actionScope,
        )

        val policy = AutonomyPolicyStoreProvider.get(appContext).policy.value
        if (!RuntimeToolDecisionPolicy.requiresConfirmation(policy, action, System.currentTimeMillis())) {
            return GateOutcome(receipt = receipt(decisionId = null))
        }
        val recorder = checkpointRecorder ?: return GateOutcome(blocked = decisionUnavailable("确认记录未启动"))
        val snapshot = session.contextSnapshot ?: return GateOutcome(blocked = decisionUnavailable("缺少续行上下文"))

        val decision = PendingDecision(
            decisionId = "${request.runId}:tool:${call.id}",
            taskId = taskId,
            runId = request.runId,
            nodeId = call.id,
            actionScope = action.actionScope,
            onReject = if (action.risk == ActionRisk.HIGH && !action.reversible) {
                OnReject.END_RUN
            } else {
                OnReject.SKIP_ACTION
            },
        )
        val notice = PendingDecisionNotice(
            decisionId = decision.decisionId,
            taskId = decision.taskId,
            runId = decision.runId,
            actionScope = decision.actionScope,
            risk = when {
                action.involvesPayment -> DecisionRisk.PAYMENT
                !action.reversible -> DecisionRisk.IRREVERSIBLE
                else -> DecisionRisk.STANDARD
            },
            conversationId = payload?.conversationId?.takeIf(String::isNotBlank),
            destination = if (!payload?.conversationId.isNullOrBlank()) {
                DecisionDestination.CONVERSATION
            } else if (scheduledTaskId != null) {
                DecisionDestination.SCHEDULED_TASK
            } else {
                DecisionDestination.APP_HOME
            },
        )
        val persisted = AgentRunCheckpointStore.requestPendingDecision(
            context = appContext,
            request = request,
            decision = decision,
            contextSnapshot = snapshot,
            transcript = session.transcript,
            publish = {
                PendingDecisionNotificationCenter.publish(appContext, notice)
            },
        )
        if (!persisted) return GateOutcome(blocked = decisionUnavailable("确认记录写入失败"))
        recorder.syncSortIndex()
        if (scheduledTaskId != null) {
            val scheduledRun = runBlocking {
                ScheduledTaskRepository.onDecisionRequested(
                    runId = request.runId,
                    decisionId = decision.decisionId,
                    context = appContext,
                )
            }
            if (scheduledRun?.status == ScheduledTaskRunStatus.SKIPPED) {
                runCatching {
                    AgentRunCheckpointStore.resolvePendingDecision(
                        context = appContext,
                        runId = request.runId,
                        resolution = ai.xiaole.app.agent.runtime.decision.DecisionResolution(
                            decisionId = decision.decisionId,
                            outcome = ai.xiaole.app.agent.runtime.decision.DecisionOutcome.REJECT,
                            resolvedAt = System.currentTimeMillis(),
                        ),
                    )
                }
                PendingDecisionNotificationCenter.resolve(appContext, decision.decisionId)
                session.controller.cancel()
                throw AgentRunCancelledException()
            }
        }
        emitPersistedEvent(
            session = session,
            event = AgentEvent.DecisionRequired(decision),
            archivedEvents = archivedEvents,
            entrySurfaceGuard = entrySurfaceGuard,
        )

        val resolution = try {
            awaitDecision(session.controller, request.runId, decision.decisionId)
        } catch (cancelled: AgentRunCancelledException) {
            // 用户停止时撤销待决卡，避免运行已结束后仍留在 P35/主页队列。
            runCatching {
                AgentRunCheckpointStore.resolvePendingDecision(
                    context = appContext,
                    runId = request.runId,
                    resolution = ai.xiaole.app.agent.runtime.decision.DecisionResolution(
                        decisionId = decision.decisionId,
                        outcome = ai.xiaole.app.agent.runtime.decision.DecisionOutcome.REJECT,
                        resolvedAt = System.currentTimeMillis(),
                    ),
                )
            }
            PendingDecisionNotificationCenter.resolve(appContext, decision.decisionId)
            throw cancelled
        }
        recorder.syncSortIndex()
        emitPersistedEvent(
            session = session,
            event = AgentEvent.DecisionResolved(resolution),
            archivedEvents = archivedEvents,
            entrySurfaceGuard = entrySurfaceGuard,
        )
        PendingDecisionNotificationCenter.resolve(appContext, decision.decisionId)

        if (scheduledTaskId != null) {
            runBlocking {
                ScheduledTaskRepository.applyDecisionResolution(
                    runId = request.runId,
                    action = ScheduledDecisionFlow.onDecisionResolved(resolution.outcome, decision.onReject),
                    context = appContext,
                )
            }
        }
        if (resolution.outcome == ai.xiaole.app.agent.runtime.decision.DecisionOutcome.ALLOW) {
            return GateOutcome(receipt = receipt(decision.decisionId))
        }
        if (decision.onReject == OnReject.END_RUN) {
            session.controller.cancel()
            throw AgentRunCancelledException()
        }
        return GateOutcome(
            blocked = AgentModelClient.ToolResult(
                content = JSONObject()
                    .put("ok", false)
                    .put("code", "DECISION_SKIPPED")
                    .put("message", "用户跳过此动作；本次未执行")
                    .apply {
                        resolution.reason?.takeIf { it.isNotBlank() }?.let { put("user_reason", it.take(500)) }
                    }
                    .toString(),
            ),
        )
    }

    private fun awaitDecision(
        controller: AgentRunController,
        runId: String,
        decisionId: String,
    ): ai.xiaole.app.agent.runtime.decision.DecisionResolution {
        val cancelled = CountDownLatch(1)
        val binding = controller.register { cancelled.countDown() }
        try {
            while (true) {
                AgentRunCheckpointStore.decisionResolution(appContext, runId, decisionId)?.let { return it }
                controller.throwIfCancelled()
                cancelled.await(200, TimeUnit.MILLISECONDS)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw AgentRunCancelledException()
        } finally {
            binding.close()
        }
    }

    private fun emitPersistedEvent(
        session: AgentRuntimeSession,
        event: AgentEvent,
        archivedEvents: MutableList<AgentEvent>?,
        entrySurfaceGuard: EntrySurfaceGuard?,
    ) {
        if (!session.emit(event)) return
        if (archivedEvents != null) {
            event.recoveryProjection()?.let { durable ->
                synchronized(archivedEvents) { archivedEvents.add(durable) }
            }
        }
        runCatching { onAcceptedEvent(event, entrySurfaceGuard) }
    }

    private fun isSuccessfulToolResult(result: AgentModelClient.ToolResult): Boolean =
        runCatching { JSONObject(result.content).optBoolean("ok") }.getOrDefault(false)

    private fun decisionUnavailable(reason: String): AgentModelClient.ToolResult =
        AgentModelClient.ToolResult(
            content = JSONObject()
                .put("ok", false)
                .put("code", "DECISION_UNAVAILABLE")
                .put("message", "$reason；本次未执行")
                .toString(),
        )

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
            includeCharacterImageModes: Boolean = false,
        ): JSONArray = JSONArray(mcpTools.toString()).also { tools ->
            if (subagentAllowed) AgentSubagentToolCatalog.appendSchemas(tools)
            if (includeHistoryTool) tools.put(AgentConversationToolCatalog.schema())
            if (includeScheduledManageTool && isToolEnabled(ScheduledTaskToolCatalog.TOOL_MANAGE)) {
                ScheduledTaskToolCatalog.appendManageTool(tools)
            }
            if (includeScheduledSelfRunTools) ScheduledTaskToolCatalog.appendSelfRunTools(tools)
            if (includeImageGenTool) {
                ImageGenToolCatalog.appendTo(tools, includeCharacterModes = includeCharacterImageModes)
            }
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
