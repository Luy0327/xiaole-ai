package io.github.luy.xiaoleai.agent.work

import android.app.Application
import io.github.luy.xiaoleai.agent.model.provider.AgentModelClient
import io.github.luy.xiaoleai.data.repository.WorkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class WorkToolExecutorTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val createdIds = mutableListOf<String>()

    @Before
    fun setUp() {
        WorkRepository.init(context)
    }

    @After
    fun tearDown() = runBlocking(Dispatchers.IO) {
        createdIds.forEach { WorkRepository.deleteWork(it, context) }
        createdIds.clear()
    }

    @Test
    fun showWorkStoresNovelTextAndAttachedAssetReference() = runBlocking(Dispatchers.IO) {
        val result = WorkToolExecutor("conversation-1", context).execute(
            AgentModelClient.ToolCall(
                id = "call-1",
                name = WorkToolCatalog.TOOL_NAME,
                argumentsJson = JSONObject()
                    .put("title", "海边小说")
                    .put("kind", "novel")
                    .put("text", "第一章\n风从海上来")
                    .put("assets", org.json.JSONArray().put(JSONObject().put("id", "cover_asset").put("caption", "封面")))
                    .toString(),
            ),
        )
        val content = JSONObject(result.content)
        assertTrue(result.content, content.getBoolean("ok"))
        assertEquals("novel", content.getString("kind"))
        val workId = content.getString("work_id")
        createdIds += workId

        val version = WorkRepository.versions(workId, context).single()
        assertEquals("第一章\n风从海上来", version.text)
        assertEquals("cover_asset", version.assets.single().id)
    }
}
