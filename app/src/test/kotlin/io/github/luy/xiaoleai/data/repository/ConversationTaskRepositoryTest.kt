package io.github.luy.xiaoleai.data.repository

import android.app.Application
import android.content.Context
import io.github.luy.xiaoleai.agent.goal.AgentGoalStatus
import io.github.luy.xiaoleai.agent.goal.AgentGoal
import io.github.luy.xiaoleai.agent.goal.AgentTaskCodec
import io.github.luy.xiaoleai.agent.goal.ConversationTaskState
import io.github.luy.xiaoleai.data.lore.AndroidAtomicFileRenameShadow
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], shadows = [AndroidAtomicFileRenameShadow::class])
class ConversationTaskRepositoryTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val conversationIds = mutableListOf<String>()

    @After
    fun tearDown() {
        conversationIds.forEach { ConversationTaskRepository.delete(context, it) }
    }

    @Test
    fun loadingAndUpdatingAnExistingGoalDropsObsoleteBudgets() {
        val id = newConversationId()
        stateFile(id).apply {
            parentFile?.mkdirs()
            writeText("""{"version":2,"max_continuations":1,"budget_override":{"modelRounds":1},
                "goal":{"id":"saved","objective":"已有目标","status":"active"}}""")
        }
        assertEquals("已有目标", ConversationTaskRepository.get(context, id).goal?.objective)
        val paused = ConversationTaskRepository.pauseGoal(context, id)
        val saved = stateFile(id).readText()
        assertEquals(AgentGoalStatus.PAUSED, paused.goal?.status)
        assertEquals(paused, AgentTaskCodec.decode(saved))
        assertFalse(saved.contains("max_continuations"))
        assertFalse(saved.contains("budget_override"))
    }

    @Test
    fun resumingAndSendingMoreMessagesKeepsTheOriginalGoalUntilCleared() {
        val id = newConversationId()
        val goal = ConversationTaskRepository.startGoal(context, id, "完成测试")
        ConversationTaskRepository.pauseGoal(context, id)
        val paused = ConversationTaskRepository.startGoal(context, id, "补充说明")
        assertEquals(AgentGoalStatus.PAUSED, paused.status)
        val resumed = ConversationTaskRepository.resumeGoal(context, id)
        assertEquals(AgentGoalStatus.ACTIVE, resumed.goal?.status)
        assertEquals(0, resumed.goal?.turnsSinceActivation)
        assertEquals(goal.id, ConversationTaskRepository.startGoal(context, id, "继续推进目标。").id)
        assertEquals(goal.objective, ConversationTaskRepository.get(context, id).goal?.objective)
        ConversationTaskRepository.editGoal(context, id, "完成全部测试")
        assertEquals("完成全部测试", ConversationTaskRepository.get(context, id).goal?.objective)
        ConversationTaskRepository.clearGoal(context, id)
        assertNull(ConversationTaskRepository.get(context, id).goal)
        assertEquals("下一项目标", ConversationTaskRepository.startGoal(context, id, "下一项目标").objective)
    }

    @Test
    fun goalChangesStayScopedToEachConversation() {
        val first = newConversationId()
        val second = newConversationId()
        ConversationTaskRepository.startGoal(context, first, "第一个目标")
        ConversationTaskRepository.startGoal(context, second, "另一个目标")
        ConversationTaskRepository.pauseGoal(context, first)
        assertEquals(AgentGoalStatus.PAUSED, ConversationTaskRepository.get(context, first).goal?.status)
        assertEquals(AgentGoalStatus.ACTIVE, ConversationTaskRepository.get(context, second).goal?.status)
    }

    @Test
    fun goalRecordsTheDeviceThatStartedIt() {
        DeviceRegistryRepository.init(context)
        val id = newConversationId()

        ConversationTaskRepository.startGoal(context, id, "记录执行设备")
        val state = ConversationTaskRepository.get(context, id)
        val device = DeviceRegistryRepository.state.value

        assertEquals(device?.selfId, state.executionDeviceId)
        assertEquals(device?.selfName, state.executionDeviceName)
        assertEquals(state, AgentTaskCodec.decode(stateFile(id).readText()))
    }

    @Test
    fun updatingALegacyGoalDoesNotInventItsExecutionDevice() {
        DeviceRegistryRepository.init(context)
        val id = newConversationId()
        val legacy = ConversationTaskState(
            goal = AgentGoal(
                id = "legacy-goal",
                objective = "旧任务不补造设备",
                status = AgentGoalStatus.ACTIVE,
                createdAtMs = 1L,
                updatedAtMs = 1L,
            ),
        )
        stateFile(id).apply {
            parentFile?.mkdirs()
            writeText(AgentTaskCodec.encode(legacy))
        }

        val updated = ConversationTaskRepository.pauseGoal(context, id)

        assertEquals(AgentGoalStatus.PAUSED, updated.goal?.status)
        assertEquals(null, updated.executionDeviceId)
        assertEquals(null, updated.executionDeviceName)
    }

    private fun newConversationId(): String = "goal-rounds-${UUID.randomUUID()}".also(conversationIds::add)

    private fun stateFile(conversationId: String): File {
        val name = MessageDigest.getInstance("SHA-256")
            .digest(conversationId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "conversation_tasks/$name.json")
    }
}
