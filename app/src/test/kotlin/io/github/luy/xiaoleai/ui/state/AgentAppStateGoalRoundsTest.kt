package io.github.luy.xiaoleai.ui.state

import android.content.Context
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.goal.AgentGoalContinuationController
import io.github.luy.xiaoleai.config.Prefs
import io.github.luy.xiaoleai.data.datastore.SettingsDataStore
import io.github.luy.xiaoleai.data.db.EtaDatabase
import io.github.luy.xiaoleai.data.lore.AndroidAtomicFileRenameShadow
import io.github.luy.xiaoleai.data.model.AgentTaskMode
import io.github.luy.xiaoleai.data.model.Model
import io.github.luy.xiaoleai.data.model.OpenAiCompatibleProviderSetting
import io.github.luy.xiaoleai.data.repository.AgentBehaviorSettingsRepository
import io.github.luy.xiaoleai.data.repository.ConversationTaskRepository
import io.github.luy.xiaoleai.data.repository.ProviderRepository
import io.github.luy.xiaoleai.data.repository.RuntimeConfigRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS", shadows = [AndroidAtomicFileRenameShadow::class])
class AgentAppStateGoalRoundsTest {
    private lateinit var context: Context
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Main.immediate)
    private val conversationIds = mutableSetOf<String>()

    @Before
    fun setUp() = runBlocking {
        context = RuntimeEnvironment.getApplication()
        configureUnboundRuntimeForStateTest(context)
        EtaDatabase.closeForTests()
        context.deleteDatabase("eta.db")
        Prefs.initLocal(context)
        Prefs.localAgentPreferences()?.edit()?.clear()?.commit()
        SettingsDataStore.init(context)
        ProviderRepository.init(context)
        ProviderRepository.addProvider(
            OpenAiCompatibleProviderSetting(
                id = "provider-goal-rounds",
                name = "Goal rounds fixture",
                baseUrl = "https://example.invalid/v1",
                apiKey = "test-key",
                models = listOf(Model(id = "goal-model", modelId = "test-model", displayName = "Test Model")),
            ),
        )
        RuntimeConfigRepository.setSelectedModelId("goal-model")
    }

    @After
    fun tearDown() {
        AgentBehaviorSettingsRepository.setTaskMode(AgentTaskMode.DEFAULT)
        scope.cancel()
        try {
            configureUnboundRuntimeForStateTest(context)
            awaitCondition { job.isCompleted }
            conversationIds.forEach { ConversationTaskRepository.delete(context, it) }
        } finally {
            Prefs.localAgentPreferences()?.edit()?.clear()?.commit()
            EtaDatabase.closeForTests()
        }
    }

    @Test
    fun goalSelectionStartsWorkWithoutASeparateSwitchOrRoundCount() {
        val state = newState()
        AgentBehaviorSettingsRepository.setTaskMode(AgentTaskMode.GOAL)
        state.sendCurrentMessage("Finish the requested work")
        val id = checkNotNull(state.conversationPaneState.selectedConversationId).also(conversationIds::add)
        awaitCondition { ConversationTaskRepository.get(context, id).goal != null }
        assertEquals("Finish the requested work", ConversationTaskRepository.get(context, id).goal?.objective)
        val controller = AgentGoalContinuationController(ConversationTaskRepository.storeFor(context, id))
        controller.onRunStart()
        repeat(4) { assertEquals(it + 1, controller.next(listOf("terminal"))?.turn) }
    }

    @Test
    fun defaultAndRulesDoNotStartGoalsButSwitchingToGoalDoes() {
        val state = newState()
        AgentBehaviorSettingsRepository.setTaskMode(AgentTaskMode.PLAN)
        state.sendCurrentMessage("Make a plan")
        val id = checkNotNull(state.conversationPaneState.selectedConversationId).also(conversationIds::add)
        awaitCondition { !state.homeState.isStreaming }
        assertNull(ConversationTaskRepository.get(context, id).goal)
        AgentBehaviorSettingsRepository.setTaskMode(AgentTaskMode.DEFAULT)
        state.sendCurrentMessage("A normal message")
        awaitCondition { !state.homeState.isStreaming }
        assertNull(ConversationTaskRepository.get(context, id).goal)
        AgentBehaviorSettingsRepository.setTaskMode(AgentTaskMode.GOAL)
        state.sendCurrentMessage("Start a goal")
        awaitCondition { ConversationTaskRepository.get(context, id).goal != null && !state.homeState.isStreaming }
        val goal = ConversationTaskRepository.get(context, id).goal
        assertEquals("Start a goal", goal?.objective)
        ConversationTaskRepository.pauseGoal(context, id)
        ConversationTaskRepository.resumeGoal(context, id)
        state.sendCurrentMessage(context.getString(R.string.goal_resume_prompt))
        awaitCondition { !state.homeState.isStreaming }
        assertEquals(goal?.id, ConversationTaskRepository.get(context, id).goal?.id)
    }

    private fun newState(): AgentAppState = AgentAppState(context, scope).also { state ->
        awaitCondition { state.modelPickerState.selectedModel?.id == "goal-model" }
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition() && System.nanoTime() < deadline) {
            ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
            Thread.sleep(1)
        }
        assertTrue("Condition did not become true before timeout", condition())
    }
}
