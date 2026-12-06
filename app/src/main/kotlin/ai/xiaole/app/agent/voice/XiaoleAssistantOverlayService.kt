package ai.xiaole.app.agent.voice

import ai.xiaole.app.data.model.TtsProvider
import ai.xiaole.app.data.model.SpeechSettings
import ai.xiaole.app.data.repository.SpeechSettingsRepository
import ai.xiaole.app.ui.components.openSpeechSettings
import ai.xiaole.app.ui.components.SpeechPlaybackErrors
import ai.xiaole.app.ui.components.LocalSpeechPlayback
import ai.xiaole.app.ui.components.LocalSpeechPlaybackEnabled
import android.os.PowerManager
import android.Manifest
import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import ai.xiaole.app.R
import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.agent.overlay.AgentOverlayVisibilityPolicy
import ai.xiaole.app.agent.runtime.AssistantCommandState
import ai.xiaole.app.agent.runtime.AssistantPermission
import ai.xiaole.app.agent.runtime.AssistantPermissionHealth
import ai.xiaole.app.agent.runtime.AssistantSurfaceInput
import ai.xiaole.app.agent.runtime.AssistantSurfaceProjection
import ai.xiaole.app.agent.runtime.AssistantTask
import ai.xiaole.app.agent.runtime.AssistantPendingDecision
import ai.xiaole.app.agent.runtime.DecisionDestination
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.agent.runtime.ipc.AgentEvent
import ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeClient
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.repository.AppearanceSettingsRepository
import ai.xiaole.app.ui.MainActivity
import ai.xiaole.app.ui.conversationHandoffStartMode
import ai.xiaole.app.ui.components.ui2.AssistantSystemSurface
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.state.AgentRunEventCoalescer
import ai.xiaole.app.ui.state.AgentRunMessageProjector
import ai.xiaole.app.ui.model.AgentChatMessageUi
import ai.xiaole.app.ui.model.AgentMessageUi
import ai.xiaole.app.ui.model.SystemNoticeCode
import ai.xiaole.app.ui.model.UserMessageUi
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import ai.xiaole.app.agent.voice.ui.XiaoleSpeechPhase
import ai.xiaole.app.agent.voice.ui.XiaoleSpeechState
import ai.xiaole.app.agent.voice.ui.XiaoleVoicePanel
import ai.xiaole.app.agent.voice.ui.XiaoleVoicePhase
import ai.xiaole.app.agent.voice.ui.XiaoleVoiceUiState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ai.xiaole.app.agent.voice.asr.SpeechInputController
import ai.xiaole.app.agent.voice.tts.SpeechPlaybackController

/**
 * Xiaole 数字助理的用户界面窗口。
 *
 * 系统助理会话承接电源键入口并采集上下文；这里固定使用全屏 TYPE_APPLICATION_OVERLAY，
 * 让输入法、动画和厂商助手式浮窗拥有同一个窗口生命周期。
 */
internal class XiaoleAssistantOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancellationExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "XiaoleAssistantRuntimeCancel")
    }
    private val runtimeClient = AgentRuntimeClient(this, AndroidAgentLogger)
    private val runMessageProjector = AgentRunMessageProjector()
    private val eventCoalescer = AgentRunEventCoalescer()
    private var deltaFlushJob: Job? = null
    private var speechLevel by mutableFloatStateOf(0f)
    private var speechState by mutableStateOf(XiaoleSpeechState())
    private var speechSettings by mutableStateOf<SpeechSettings?>(null)
    private var speechHeld = false
    private val speechForeground by lazy { AssistantSpeechForeground(this) }
    private val playback by lazy {
        SpeechPlaybackController(this, scope, beforePlayback = speechForeground::playback, afterPlayback = speechForeground::stop)
    }
    private val speechInput by lazy {
        SpeechInputController(
            context = this,
            scope = scope,
            automaticEndpoint = true,
            beforeCapture = speechForeground::recording,
            afterCapture = speechForeground::stop,
            onResult = { text ->
                speechState = XiaoleSpeechState()
                submitPromptInternal(text, fromSpeech = true)
            },
        )
    }
    private val conversationKey = "xiaole_assistant_${UUID.randomUUID()}"
    private var conversationHistory = emptyList<AgentModelClient.ConversationMessage>()

    private var windowManager: WindowManager? = null
    private var windowView: ComposeView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var detachingWindowView: View? = null
    private val windowDetachCallbacks = mutableListOf<(Boolean) -> Unit>()
    private var backInvokedDispatcher: OnBackInvokedDispatcher? = null
    private var backInvokedCallback: OnBackInvokedCallback? = null
    private var runJob: Job? = null
    private var dismissalJob: Job? = null
    private var activeRunId: String? = null
    private var entryGeneration = 0L
    private var presentedEntryGeneration = -1L
    @Volatile
    private var entryShownUptimeMs = 0L
    private var entryInputPending = false
    private var entryEntranceComplete by mutableStateOf(false)
    private var entryContentReady = false
    private var entryScreenContext: XiaoleAssistantScreenContext? = null
    private var hiddenForForegroundOperation = false
    private var handoffInProgress by mutableStateOf(false)
    private var handoffExitRequested by mutableStateOf(false)
    private var assistantCommand by mutableStateOf<AssistantCommandState>(AssistantCommandState.Idle)
    private var assistantTaskStopping by mutableStateOf(false)
    private val inputText = TextFieldState()
    private var inputFocusRequestKey by mutableIntStateOf(-1)
    private var uiState by mutableStateOf(XiaoleVoiceUiState())

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        activeService = this
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        scope.launch(Dispatchers.Main.immediate) {
            SpeechSettingsRepository.settingsFlow().collect { settings ->
                val wasEnabled = speechSettings?.recognitionEnabled == true
                speechSettings = settings
                if (wasEnabled && !settings.recognitionEnabled) {
                    cancelSpeech()
                    if (windowView != null && activeRunId == null) entryInputPending = true
                }
                presentEntryInput()
            }
        }
        scope.launch(Dispatchers.Main.immediate) {
            speechInput.state.collect { state ->
                speechLevel = state.level
                if (state.preview.isNotBlank() && state.preview != inputText.text.toString()) {
                    inputText.setTextAndPlaceCursorAtEnd(state.preview)
                }
                speechState = XiaoleSpeechState(
                    phase = state.phase,
                    // 连接、聆听、识别中的阶段播报由语音条目与波形承担，反馈条只保留错误提示，
                    // 避免与语音界面重复叙事。
                    message = state.error,
                    configureAvailable = state.configureAvailable,
                    feedbackIsError = state.error != null,
                    holdToTalk = speechHeld && state.active,
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            AssistantSpeechForeground.ACTION_STOP -> { speechInput.cancel(); playback.stop() }
            ACTION_SHOW -> showEntry(intent.getStringExtra(EXTRA_SCREEN_CONTEXT_ID))
            ACTION_HANDOFF_READY -> finishHandoff()
            else -> Unit
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        entryGeneration++
        entryShownUptimeMs = 0L
        XiaoleAssistantScreenContexts.release(entryScreenContext?.id)
        entryScreenContext = null
        cancelCurrentRun()
        removeWindow()
        scope.cancel()
        cancellationExecutor.shutdown()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun showEntry(screenContextId: String?) {
        if (!Settings.canDrawOverlays(this)) {
            XiaoleAssistantScreenContexts.release(screenContextId)
            AndroidAgentLogger.warnThrottled("xiaole_assistant_overlay_permission_missing") {
                "Xiaole assistant overlay permission is missing"
            }
            stopSelf()
            return
        }
        // 长按电源键的按下/松开或双路派发可能跨越 1s 去重窗后再次到达，
        // 浮窗仍处于刚唤起的初始空闲态时直接合并，避免重建窗口重播入场光效。
        if (isFreshVisibleEntry()) {
            if (entryScreenContext == null && screenContextId != null) {
                entryScreenContext = XiaoleAssistantScreenContexts.find(screenContextId)
            } else if (entryScreenContext?.id != screenContextId) {
                XiaoleAssistantScreenContexts.release(screenContextId)
            }
            return
        }
        dismissalJob?.cancel()
        dismissalJob = null
        cancelCurrentRun()
        if (entryScreenContext?.id != screenContextId) {
            XiaoleAssistantScreenContexts.release(entryScreenContext?.id)
            entryScreenContext = XiaoleAssistantScreenContexts.find(screenContextId)
        }
        removeWindow()
        val generation = ++entryGeneration
        presentedEntryGeneration = -1L
        entryInputPending = true
        entryEntranceComplete = false
        entryContentReady = false
        inputFocusRequestKey = -1
        inputText.clearText()
        uiState = XiaoleVoiceUiState()
        hiddenForForegroundOperation = false
        handoffInProgress = false
        handoffExitRequested = false
        assistantCommand = AssistantCommandState.Idle
        assistantTaskStopping = false
        presentEntry(generation)
    }

    private fun presentEntry(generation: Long) {
        if (generation != entryGeneration || presentedEntryGeneration == generation) return
        presentedEntryGeneration = generation
        showWindow()
        if (windowView == null) {
            entryShownUptimeMs = 0L
            stopSelf()
            return
        }
        entryShownUptimeMs = SystemClock.uptimeMillis()
        presentEntryInput()
    }

    private fun isFreshVisibleEntry(nowUptimeMs: Long = SystemClock.uptimeMillis()): Boolean =
        shouldCoalesceFreshEntry(
            hasWindow = windowView != null,
            isDetaching = detachingWindowView != null,
            isDismissing = dismissalJob != null,
            hiddenForForegroundOperation = hiddenForForegroundOperation,
            handoffInProgress = handoffInProgress,
            handoffExitRequested = handoffExitRequested,
            hasActiveRun = activeRunId != null,
            hasMessages = uiState.messages.isNotEmpty(),
            entryShownUptimeMs = entryShownUptimeMs,
            nowUptimeMs = nowUptimeMs,
        )

    private fun presentEntryInput() {
        if (!entryInputPending || windowView == null || activeRunId != null) return
        val settings = speechSettings ?: return
        val canRecord = settings.recognitionEnabled &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        // 文字模式先完成唤醒光效和输入栏显现，最后才交接焦点并请求键盘。
        if (!canRecord && (!entryEntranceComplete || !entryContentReady)) return
        entryInputPending = false
        if (canRecord) {
            startSpeech()
        } else {
            if (settings.recognitionEnabled) {
                speechState = XiaoleSpeechState(errorRes = R.string.voice_audio_permission)
            }
            showKeyboard()
        }
    }

    private fun startSpeech(holdToTalk: Boolean = false) {
        if (activeRunId != null || speechSettings?.recognitionEnabled != true) return
        entryInputPending = false
        playback.stop()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                dismissAndStop()
            } catch (_: RuntimeException) {
                speechState = XiaoleSpeechState(errorRes = R.string.voice_audio_permission)
            }
            return
        }
        inputFocusRequestKey = -1
        inputText.clearText()
        updateSoftInput(visible = false)
        windowView?.let { view ->
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
            view.clearFocus()
        }
        speechLevel = 0f
        speechHeld = holdToTalk
        speechState = XiaoleSpeechState(phase = XiaoleSpeechPhase.STARTING, holdToTalk = holdToTalk)
        speechInput.start(holdToTalk = holdToTalk)
    }

    private fun cancelSpeech() {
        speechInput.cancel()
        speechHeld = false
        speechState = XiaoleSpeechState()
    }

    private fun switchToKeyboard() {
        speechInput.cancel()
        speechState = XiaoleSpeechState()
        showKeyboard()
    }

    private fun showWindow() {
        if (windowView != null) return
        val generation = entryGeneration
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val view = createComposeView {
            val appearance by AppearanceSettingsRepository.settingsFlow()
                .collectAsStateWithLifecycle(initialValue = AppearanceSettings())
            AgentAppTheme(
                appearance = appearance,
            ) {
                // ColorOS 在 Overlay 窗口切换期间可能短暂使用软件画布；RuntimeShader
                // 无法在该画布绘制，因此浮窗统一使用 Miuix 的圆角回退路径。
                CompositionLocalProvider(LocalSquircleEnabled provides false,
                    LocalSpeechPlayback provides playback,
                    LocalSpeechPlaybackEnabled provides (speechSettings?.let { it.tts != TtsProvider.NONE } == true)) {
                    SpeechPlaybackErrors(playback)
                    val pendingDecisions by produceState(
                        initialValue = emptyList<AssistantPendingDecision>(),
                        activeRunId,
                    ) {
                        while (currentCoroutineContext().isActive) {
                            value = withContext(Dispatchers.IO) {
                                AgentRunCheckpointStore.list(this@XiaoleAssistantOverlayService)
                                    .mapNotNull { checkpoint ->
                                        val decision = AgentRunCheckpointStore
                                            .findPendingDecision(checkpoint.events)
                                            ?: return@mapNotNull null
                                        val conversationId = AgentUiHandoffPayload
                                            .from(checkpoint.handoff.payload)
                                            .conversationId
                                            .takeIf(String::isNotBlank)
                                        AssistantPendingDecision(
                                            decisionId = decision.decisionId,
                                            conversationId = conversationId,
                                            destination = if (conversationId != null) {
                                                DecisionDestination.CONVERSATION
                                            } else {
                                                DecisionDestination.SCHEDULED_TASK
                                            },
                                            actionScope = decision.actionScope,
                                        )
                                    }
                            }
                            delay(1_000)
                        }
                    }
                    val assistantSurface = AssistantSurfaceProjection.project(
                        AssistantSurfaceInput(
                            pendingDecisionsAvailable = true,
                            pendingDecisions = pendingDecisions,
                            currentTasks = activeRunId?.let { runId ->
                                listOf(
                                    AssistantTask(
                                        id = runId,
                                        title = uiState.messages
                                            .filterIsInstance<AgentMessageUi>()
                                            .lastOrNull()
                                            ?.content
                                            .orEmpty(),
                                        stopping = assistantTaskStopping,
                                    ),
                                )
                            }.orEmpty(),
                            health = AssistantPermissionHealth(
                                overlayGranted = true,
                                microphoneGranted = speechSettings?.recognitionEnabled != true ||
                                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                                notificationsGranted = getSystemService(NotificationManager::class.java)
                                    ?.areNotificationsEnabled() != false,
                            ),
                            command = assistantCommand,
                        ),
                    )
                    Box(modifier = Modifier.fillMaxSize()) {
                        XiaoleVoicePanel(
                        state = uiState,
                        speech = speechState,
                        recognitionEnabled = speechSettings?.recognitionEnabled,
                        entranceComplete = entryEntranceComplete,
                        onEntranceFinished = {
                            if (generation == entryGeneration) {
                                entryEntranceComplete = true
                                presentEntryInput()
                            }
                        },
                        onContentReady = {
                            if (generation == entryGeneration) {
                                entryContentReady = true
                                presentEntryInput()
                            }
                        },
                        onInputFocus = {
                            entryInputPending = false
                            if (!speechState.active && speechState.hasFeedback) {
                                speechState = XiaoleSpeechState()
                            }
                        },
                        speechLevel = { speechLevel },
                        onMicrophone = ::startSpeech,
                        onCancelSpeech = ::cancelSpeech,
                        onFinishSpeech = { speechInput.finish() },
                        onOpenSpeechSettings = {
                            openSpeechSettings(this@XiaoleAssistantOverlayService)
                            dismissAndStop()
                        },
                        onKeyboard = ::switchToKeyboard,
                        input = inputText,
                        inputFocusRequestKey = inputFocusRequestKey,
                        onInputEdited = {
                            if (!speechState.active && speechState.hasFeedback) {
                                speechState = XiaoleSpeechState()
                            }
                        },
                        onSuggestionClick = ::submitPrompt,
                        onSubmit = ::submitInput,
                        onStop = ::stopCurrentRun,
                        onClose = ::dismissAndStop,
                        canOpenConversation = activeRunId == null &&
                            uiState.messages.any { message ->
                                message is AgentMessageUi && message.content.isNotBlank()
                            },
                        handoffRunning = handoffInProgress,
                        exitRequested = handoffExitRequested,
                        onOpenConversation = ::openConversation,
                    )
                        if (assistantSurface.hasContent) {
                            AssistantSystemSurface(
                                state = assistantSurface,
                                onOpenDecision = { decisionId, conversationId ->
                                    openDecision(decisionId, conversationId)
                                },
                                onOpenTask = { openActiveTask() },
                                onEnablePermission = ::openPermissionSettings,
                                modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp),
                            )
                        }
                    }
                }
            }
        }
        // 窗口由 Service 通过 WindowManager 挂载，Activity.setShowWhenLocked 无法作用于该窗口。
        @Suppress("DEPRECATION")
        val showWhenLocked = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                showWhenLocked or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            dimAmount = 0f
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            title = "XiaoleAssistantOverlay"
        }
        runCatching { wm.addView(view, params) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("xiaole_assistant_overlay_add_failed") {
                "Xiaole assistant overlay addView failed: type=${throwable.javaClass.simpleName}"
            }
            return
        }
        windowManager = wm
        windowView = view
        windowParams = params
        registerSystemBackCallback(view)
        view.requestFocus()
    }

    private fun createComposeView(content: @Composable () -> Unit): ComposeView =
        ComposeView(this).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isFocusableInTouchMode = true
            setViewTreeLifecycleOwner(this@XiaoleAssistantOverlayService)
            setViewTreeSavedStateRegistryOwner(this@XiaoleAssistantOverlayService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent(content)
        }

    private fun registerSystemBackCallback(view: View) {
        unregisterSystemBackCallback()
        val dispatcher = view.findOnBackInvokedDispatcher()
        if (dispatcher == null) {
            AndroidAgentLogger.warn("Xiaole assistant overlay back dispatcher unavailable")
            return
        }
        val callback = OnBackInvokedCallback(::dismissAndStop)
        dispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_OVERLAY,
            callback,
        )
        backInvokedDispatcher = dispatcher
        backInvokedCallback = callback
    }

    private fun unregisterSystemBackCallback() {
        val dispatcher = backInvokedDispatcher
        val callback = backInvokedCallback
        backInvokedDispatcher = null
        backInvokedCallback = null
        if (dispatcher != null && callback != null) {
            dispatcher.unregisterOnBackInvokedCallback(callback)
        }
    }

    private fun showKeyboard() {
        entryInputPending = false
        uiState = uiState.copy(phase = XiaoleVoicePhase.READY)
        updateSoftInput(visible = true)
        inputFocusRequestKey++
    }

    private fun submitInput() {
        val prompt = inputText.text.toString().trim()
        if (prompt.isBlank() || activeRunId != null) return
        submitPrompt(prompt)
    }

    private fun submitPrompt(prompt: String) = submitPromptInternal(prompt, fromSpeech = false)

    private fun submitPromptInternal(prompt: String, fromSpeech: Boolean) {
        val normalized = prompt.trim()
        if (normalized.isBlank() || activeRunId != null) return
        entryInputPending = false
        inputFocusRequestKey = -1
        speechInput.cancel()
        speechState = XiaoleSpeechState()
        playback.stop()
        val capture = entryScreenContext
        inputText.clearText()
        activeRunId = UUID.randomUUID().toString()
        val runId = activeRunId ?: return
        assistantCommand = AssistantCommandState.Sending
        assistantTaskStopping = false
        uiState = uiState.copy(
            phase = XiaoleVoicePhase.PROCESSING,
            messages = uiState.messages + UserMessageUi(
                id = "user-$runId",
                content = normalized,
            ),
        )
        updateSoftInput(visible = false)
        runJob = scope.launch {
            val speechConfig = if (fromSpeech) SpeechSettingsRepository.settings() else null
            val screen = capture?.snapshot() ?: XiaoleAssistantScreenContext.Snapshot()
            val runImages = listOfNotNull(screen.image)
            val config = AgentModelClient.loadConfig()
            val payload = AgentExternalArchivePayload(
                userText = normalized,
                conversationKey = conversationKey,
                title = normalized.take(40),
            )
            val result = runtimeClient.run(
                request = AgentRuntimeWire.RunRequest(
                    runId = runId,
                    prompt = normalized,
                    assistantScreenContext = screen.text,
                    config = config,
                    images = runImages,
                    history = conversationHistory,
                    modelSessionId = conversationKey,
                    handoff = AgentRuntimeWire.EntryHandoff(
                        id = "$conversationKey:$runId",
                        source = AgentRuntimeWire.XIAOLE_VOICE_HANDOFF_SOURCE,
                        payload = payload.toJson(),
                        dismissEntrySurfaceOnForegroundOperation = true,
                    ),
                ),
                onEvent = { event -> handleRuntimeEvent(runId, event) },
            )
            val shouldStopAfterResult = withContext(Dispatchers.Main.immediate) {
                if (activeRunId != runId) return@withContext false
                flushPendingDelta(runId)
                activeRunId = null
                runJob = null
                assistantTaskStopping = false
                assistantCommand = if (
                    result.ok ||
                    result.error == LEGACY_STOPPED_ERROR ||
                    result.error == SYNTHETIC_STOPPED ||
                    result.error == "Stopped" ||
                    result.error == getString(R.string.runtime_err_stopped)
                ) {
                    AssistantCommandState.Created
                } else {
                    AssistantCommandState.Failed(result.error.orEmpty().ifBlank { SYNTHETIC_RUNTIME_FAILED })
                }
                if (result.contextSnapshot != null) {
                    conversationHistory = result.contextSnapshot.messages
                } else if (result.ok) {
                    conversationHistory = conversationHistory +
                        AgentModelClient.buildUserHistoryMessage(normalized, runImages) + result.transcript
                }
                if (result.ok) {
                    uiState = uiState.copy(
                        phase = XiaoleVoicePhase.READY,
                        messages = finishRunMessages(runId, result),
                    )
                } else {
                    uiState = uiState.copy(
                        phase = XiaoleVoicePhase.ERROR,
                        messages = finishRunMessages(runId, result),
                    )
                }
                if (!hiddenForForegroundOperation && windowView?.isShown == true && result.ok &&
                    getSystemService(PowerManager::class.java).isInteractive &&
                    speechConfig?.autoSpeak == true && speechConfig.tts != TtsProvider.NONE) {
                    val messageId = uiState.messages.filterIsInstance<AgentMessageUi>().lastOrNull()?.id ?: runId
                    playback.speak(messageId, result.content, settings = speechConfig)
                }
                if (!hiddenForForegroundOperation) {
                    updateSoftInput(visible = false)
                }
                hiddenForForegroundOperation
            }
            runtimeClient.ackResult(runId)
            if (shouldStopAfterResult) {
                withContext(Dispatchers.Main.immediate) {
                    if (activeRunId == null) {
                        removeWindow()
                        stopSelf()
                    }
                }
            }
        }
    }

    private fun handleRuntimeEvent(runId: String, event: AgentEvent) {
        scope.launch(Dispatchers.Main.immediate) {
            if (activeRunId != runId) return@launch
            if (AgentOverlayVisibilityPolicy.shouldDismissEntrySurfaceFor(event)) {
                hideForForegroundOperation()
            }
            if (event is AgentEvent.AssistantBlockDelta) {
                if (event.kind == AgentEvent.AssistantBlockKind.TOOL_CALL || event.delta.isEmpty()) return@launch
                eventCoalescer.append(runId, event)?.let { ready ->
                    uiState = projectRuntimeEvent(runId, ready, uiState)
                }
                if (deltaFlushJob?.isActive != true) {
                    deltaFlushJob = scope.launch(Dispatchers.Main.immediate) {
                        delay(50)
                        deltaFlushJob = null
                        if (activeRunId == runId) flushPendingDelta(runId)
                    }
                }
            } else {
                flushPendingDelta(runId)
                uiState = projectRuntimeEvent(runId, event, uiState)
            }
        }
    }

    private fun flushPendingDelta(runId: String) {
        deltaFlushJob?.cancel()
        deltaFlushJob = null
        eventCoalescer.flush(runId)?.let { event ->
            uiState = projectRuntimeEvent(runId, event, uiState)
        }
    }

    private fun projectRuntimeEvent(
        runId: String,
        event: AgentEvent,
        state: XiaoleVoiceUiState,
    ): XiaoleVoiceUiState {
        var messages = runMessageProjector.applyEvent(runId, event, state.messages)
        var phase = state.phase
        when (event) {
            is AgentEvent.UserSupplementReceived -> {
                val id = "user-$runId-supplement-${event.index}"
                if (messages.none { it.id == id }) {
                    messages = messages + UserMessageUi(id = id, content = event.text)
                }
            }
            is AgentEvent.RunStarted -> {
                assistantCommand = AssistantCommandState.Waiting
                assistantTaskStopping = false
            }
            is AgentEvent.RunFailed -> phase = XiaoleVoicePhase.ERROR
            else -> Unit
        }
        return state.copy(messages = messages, phase = phase)
    }

    private fun finishRunMessages(
        runId: String,
        result: AgentRuntimeWire.RunResult,
    ): List<AgentChatMessageUi> {
        var messages = runMessageProjector.finalizeText(
            runId,
            runMessageProjector.finalizeThinking(runId, uiState.messages),
        )
        if (!result.ok) {
            messages = runMessageProjector.failRunningTools(
                result.error ?: SYNTHETIC_RUNTIME_FAILED,
                messages,
            )
        }
        val notice = when {
            result.ok && result.content.isBlank() -> SystemNoticeCode.EmptyResult
            !result.ok && (
                result.error == LEGACY_STOPPED_ERROR ||
                    result.error == SYNTHETIC_STOPPED ||
                    result.error == "Stopped" ||
                    result.error == getString(R.string.runtime_err_stopped)
                ) -> SystemNoticeCode.Stopped
            !result.ok -> SystemNoticeCode.RuntimeFailed
            else -> null
        }
        messages = AgentRunMessageProjector.applyResult(
            runId, messages, result.content, notice,
            detail = result.error.takeIf { notice == SystemNoticeCode.RuntimeFailed },
        )
        runMessageProjector.clearRun(runId)
        return messages
    }

    private fun stopCurrentRun() {
        val runId = activeRunId
        if (runId != null) {
            flushPendingDelta(runId)
            activeRunId = null
            requestRuntimeCancellation(runId)
            runJob?.cancel()
            runJob = null
            uiState = uiState.copy(
                phase = XiaoleVoicePhase.READY,
                messages = runMessageProjector.failRunningTools(
                    SYNTHETIC_STOPPED,
                    runMessageProjector.finalizeText(
                        runId,
                        runMessageProjector.finalizeThinking(runId, uiState.messages),
                    ),
                ),
            )
            runMessageProjector.clearRun(runId)
            updateSoftInput(visible = true)
            inputFocusRequestKey++
        } else {
            dismissAndStop()
        }
    }

    private fun cancelCurrentRun() {
        playback.stop()
        speechInput.cancel()
        speechState = XiaoleSpeechState()
        val runId = activeRunId ?: return
        flushPendingDelta(runId)
        activeRunId = null
        requestRuntimeCancellation(runId)
        runJob?.cancel()
        runJob = null
    }

    private fun requestRuntimeCancellation(runId: String) {
        runCatching {
            cancellationExecutor.execute { runtimeClient.cancelRun(runId) }
        }
    }

    private fun updateSoftInput(visible: Boolean) {
        val wm = windowManager ?: return
        val view = windowView ?: return
        val params = windowParams ?: return
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
            if (visible) {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            }
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun hideForForegroundOperation(onComplete: ((Boolean) -> Unit)? = null) {
        hiddenForForegroundOperation = true
        XiaoleVoiceInteractionSession.requestHideForForegroundOperation(this)
        removeWindow(onComplete)
    }

    private fun removeWindow(onComplete: ((Boolean) -> Unit)? = null) {
        entryShownUptimeMs = 0L
        entryInputPending = false
        playback.stop()
        speechInput.cancel()
        speechState = XiaoleSpeechState()
        unregisterSystemBackCallback()
        detachingWindowView?.let { detachingView ->
            onComplete?.let(windowDetachCallbacks::add)
            if (!detachingView.isAttachedToWindow) {
                finishWindowDetach(success = true)
            }
            return
        }

        val view = windowView
        val wm = windowManager
        if (view == null || wm == null || !view.isAttachedToWindow) {
            windowView = null
            windowParams = null
            windowManager = null
            onComplete?.invoke(true)
            return
        }

        onComplete?.let(windowDetachCallbacks::add)
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) {
                view.removeOnAttachStateChangeListener(this)
                finishWindowDetach(success = true)
            }
        }
        detachingWindowView = view
        view.addOnAttachStateChangeListener(attachListener)

        val removed = runCatching {
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
            wm.removeView(view)
            view.disposeComposition()
            true
        }.getOrElse { throwable ->
            view.removeOnAttachStateChangeListener(attachListener)
            AndroidAgentLogger.warnThrottled("xiaole_assistant_overlay_remove_failed") {
                "Xiaole assistant overlay removeView failed: type=${throwable.javaClass.simpleName}"
            }
            false
        }
        if (!removed) {
            finishWindowDetach(success = false)
            return
        }

        windowView = null
        windowParams = null
        windowManager = null
        if (!view.isAttachedToWindow) {
            view.removeOnAttachStateChangeListener(attachListener)
            finishWindowDetach(success = true)
        }
    }

    private fun finishWindowDetach(success: Boolean) {
        detachingWindowView = null
        val callbacks = windowDetachCallbacks.toList()
        windowDetachCallbacks.clear()
        callbacks.forEach { callback -> callback(success) }
    }

    private fun dismissAndStop() {
        if (dismissalJob?.isActive == true) return
        entryGeneration++
        XiaoleAssistantScreenContexts.release(entryScreenContext?.id)
        entryScreenContext = null
        cancelCurrentRun()
        handoffExitRequested = true
        dismissalJob = scope.launch(Dispatchers.Main.immediate) {
            delay(HANDOFF_EXIT_DURATION_MS)
            removeWindow()
            stopSelf()
        }
    }

    private fun openAppNotificationSettings() {
        runCatching {
            startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        dismissAndStop()
    }

    private fun openPermissionSettings(permission: AssistantPermission) {
        val intent = when (permission) {
            AssistantPermission.OVERLAY -> Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            AssistantPermission.MICROPHONE ->
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            AssistantPermission.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        dismissAndStop()
    }

    /** S06 待决策行：复用 MainActivity 的会话深链；decisionId 供 P32/P21 宿主定位同一 Decision。 */
    private fun openDecision(decisionId: String, conversationId: String?) {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_CONVERSATION_ID)
            .putExtra(MainActivity.EXTRA_CONVERSATION_ID, conversationId.orEmpty())
            .putExtra(ai.xiaole.app.agent.runtime.PendingDecisionNotificationCenter.EXTRA_DECISION_ID, decisionId)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        runCatching { startActivity(intent) }
        dismissAndStop()
    }

    /**
     * 当前任务行：有运行态时打开归档会话，但不取消任务。
     * 先隐藏入口并摘掉窗口，run 完成回调会自行收尾 Service。
     */
    private fun openActiveTask() {
        if (activeRunId == null) {
            openConversation()
            return
        }
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_ARCHIVED_CONVERSATION)
            .putExtra(MainActivity.EXTRA_HANDOFF_SOURCE, AgentRuntimeWire.XIAOLE_VOICE_HANDOFF_SOURCE)
            .putExtra(MainActivity.EXTRA_CONVERSATION_KEY, conversationKey)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
        val pendingIntent = PendingIntent.getActivity(
            this,
            HANDOFF_REQUEST_CODE + 2,
            intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        hiddenForForegroundOperation = true
        entryGeneration++
        XiaoleAssistantScreenContexts.release(entryScreenContext?.id)
        entryScreenContext = null
        removeWindow()
        runCatching { pendingIntent.send() }
    }

    private fun openConversation() {        if (handoffInProgress || activeRunId != null || uiState.messages.isEmpty()) return
        handoffInProgress = true
        AndroidAgentLogger.info("Xiaole assistant handoff requested")
        updateSoftInput(visible = false)
        val intent = Intent(this, MainActivity::class.java)
            .setAction(ACTION_OPEN_CONVERSATION)
            .putExtra(EXTRA_CONVERSATION_KEY, conversationKey)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
        val creatorOptions = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                pendingIntentCreatorBackgroundActivityStartMode = conversationHandoffStartMode()
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            HANDOFF_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            creatorOptions.toBundle(),
        )
        val senderOptions = ActivityOptions.makeBasic().apply {
            pendingIntentBackgroundActivityStartMode = conversationHandoffStartMode()
        }
        runCatching { pendingIntent.send(this, 0, null, null, null, null, senderOptions.toBundle()) }
            .onFailure {
                handoffInProgress = false
                AndroidAgentLogger.warn("Xiaole assistant handoff activity launch failed")
                return
            }
        scope.launch(Dispatchers.Main.immediate) {
            delay(HANDOFF_TIMEOUT_MS)
            if (handoffInProgress) {
                AndroidAgentLogger.warn("Xiaole assistant handoff timed out waiting for chat")
                handoffInProgress = false
            }
        }
    }

    private fun finishHandoff() {
        if (!handoffInProgress) return
        if (handoffExitRequested) return
        AndroidAgentLogger.info("Xiaole assistant handoff chat ready")
        handoffExitRequested = true
        scope.launch(Dispatchers.Main.immediate) {
            delay(HANDOFF_EXIT_DURATION_MS)
            handoffInProgress = false
            removeWindow()
            stopSelf()
        }
    }

    internal companion object {
        const val ACTION_SHOW = "ai.xiaole.app.agent.voice.SHOW"
        const val ACTION_OPEN_CONVERSATION = "ai.xiaole.app.agent.voice.OPEN_CONVERSATION"
        const val EXTRA_CONVERSATION_KEY = "ai.xiaole.app.agent.voice.extra.CONVERSATION_KEY"
        private const val EXTRA_SCREEN_CONTEXT_ID = "assistant_screen_context_id"
        private const val ACTION_HANDOFF_READY = "ai.xiaole.app.agent.voice.HANDOFF_READY"
        private const val HANDOFF_TIMEOUT_MS = 5_000L
        private const val HANDOFF_EXIT_DURATION_MS = 220L
        private const val HANDOFF_REQUEST_CODE = 0x455441
        private const val LEGACY_STOPPED_ERROR = "已停止"
        private const val SYNTHETIC_STOPPED = "xiaole_status:stopped"
        private const val SYNTHETIC_RUNTIME_FAILED = "xiaole_status:runtime_failed"
        private const val FOREGROUND_DISMISS_TIMEOUT_MS = 2_000L
        internal const val FRESH_ENTRY_COALESCE_WINDOW_MS = 5_000L
        private val mainHandler = Handler(Looper.getMainLooper())

        @Volatile
        private var activeService: XiaoleAssistantOverlayService? = null

        fun hasFreshVisibleEntry(nowUptimeMs: Long = SystemClock.uptimeMillis()): Boolean =
            activeService?.isFreshVisibleEntry(nowUptimeMs) == true

        internal fun shouldCoalesceFreshEntry(
            hasWindow: Boolean,
            isDetaching: Boolean,
            isDismissing: Boolean,
            hiddenForForegroundOperation: Boolean,
            handoffInProgress: Boolean,
            handoffExitRequested: Boolean,
            hasActiveRun: Boolean,
            hasMessages: Boolean,
            entryShownUptimeMs: Long,
            nowUptimeMs: Long,
            coalesceWindowMs: Long = FRESH_ENTRY_COALESCE_WINDOW_MS,
        ): Boolean {
            if (!hasWindow || isDetaching || isDismissing) return false
            if (hiddenForForegroundOperation || handoffInProgress || handoffExitRequested) return false
            if (hasActiveRun || hasMessages) return false
            if (entryShownUptimeMs <= 0L) return false
            return nowUptimeMs - entryShownUptimeMs in 0L..coalesceWindowMs
        }

        /**
         * Xiaole 自己拥有入口浮层，直接关闭并等待具体 View detach；不能按包名猜测，
         * 因为入口、Runtime 与结果浮层都属于同一个包。
         */
        fun dismissForForegroundOperation(context: Context): Boolean {
            val service = activeService
            if (service == null) {
                XiaoleVoiceInteractionSession.requestHideForForegroundOperation(context)
                return true
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                service.hideForForegroundOperation()
                return service.windowView == null && service.detachingWindowView == null
            }

            val completed = CountDownLatch(1)
            val dismissed = AtomicBoolean(false)
            mainHandler.post {
                val current = activeService
                if (current == null) {
                    XiaoleVoiceInteractionSession.requestHideForForegroundOperation(context)
                    dismissed.set(true)
                    completed.countDown()
                } else if (current !== service) {
                    completed.countDown()
                } else {
                    current.hideForForegroundOperation { success ->
                        dismissed.set(success)
                        completed.countDown()
                    }
                }
            }
            return try {
                completed.await(FOREGROUND_DISMISS_TIMEOUT_MS, TimeUnit.MILLISECONDS) &&
                    dismissed.get()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
        }

        fun show(context: Context, screenContextId: String?) {
            context.applicationContext.startService(
                Intent(context.applicationContext, XiaoleAssistantOverlayService::class.java)
                    .setAction(ACTION_SHOW)
                    .putExtra(EXTRA_SCREEN_CONTEXT_ID, screenContextId),
            )
        }

        fun dismiss(context: Context) {
            context.applicationContext.stopService(
                Intent(context.applicationContext, XiaoleAssistantOverlayService::class.java),
            )
        }

        fun notifyHandoffReady(context: Context) {
            context.applicationContext.startService(
                Intent(context.applicationContext, XiaoleAssistantOverlayService::class.java)
                    .setAction(ACTION_HANDOFF_READY),
            )
        }
    }
}
