package ai.xiaole.app.agent.companion.creative

import android.content.Context
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CreativeToolExecutorTest {
    private lateinit var root: File
    private lateinit var repository: CreativeProjectRepository
    private lateinit var executor: CreativeToolExecutor
    private val owner = MemoryOwnerKey.character("writer-a")
    private val otherOwner = MemoryOwnerKey.character("writer-b")

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        root = File(context.cacheDir, "creative-test-${System.nanoTime()}")
        repository = CreativeProjectRepository(root)
        executor = CreativeToolExecutor(owner, repository, writable = true)
    }

    @Test
    fun createListGetAndOwnerIsolation() {
        val created = call("create", "title" to "海边的信", "premise" to "一封迟到的信")
        assertTrue(created.getBoolean("ok"))
        val project = created.getJSONObject("project")
        val id = project.getString("id")
        assertEquals(1, project.getInt("version"))
        assertEquals("一封迟到的信", project.getString("premise"))

        val listed = call("list")
        assertEquals(1, listed.getInt("total"))
        assertEquals("海边的信", listed.getJSONArray("projects").getJSONObject(0).getString("title"))
        // A fresh repository instance reads the committed atomic file.
        val reopened = CreativeToolExecutor(owner, CreativeProjectRepository(root))
        val fetched = JSONObject(reopened.execute("companion_creative", JSONObject().put("action", "get").put("project_id", id)))
        assertEquals("海边的信", fetched.getJSONObject("project").getString("title"))

        val other = CreativeToolExecutor(otherOwner, repository).execute("companion_creative", JSONObject().put("action", "list"))
        assertEquals(0, JSONObject(other).getInt("total"))
        val hidden = JSONObject(CreativeToolExecutor(otherOwner, repository).execute(
            "companion_creative", JSONObject().put("action", "get").put("project_id", id),
        ))
        assertEquals("PROJECT_NOT_FOUND", hidden.getString("code"))
    }

    @Test
    fun createRetryIsIdempotentAndRejectsChangedPayload() {
        val args = JSONObject()
            .put("action", "create")
            .put("request_id", "turn-20-project")
            .put("title", "同一次创作")
            .put("premise", "月光下的车站")
        val first = JSONObject(executor.execute("companion_creative", args))
        assertTrue(first.getBoolean("ok"))
        assertFalse(first.optBoolean("duplicate"))
        val retry = JSONObject(executor.execute("companion_creative", JSONObject(args.toString())))
        assertTrue(retry.getBoolean("ok"))
        assertTrue(retry.getBoolean("duplicate"))
        assertEquals(first.getJSONObject("project").getString("id"), retry.getJSONObject("project").getString("id"))
        assertEquals(1, repository.list(owner).getInt("total"))
        val changed = JSONObject(args.toString()).put("title", "另一个项目")
        assertEquals("IDEMPOTENCY_KEY_REUSED", JSONObject(executor.execute("companion_creative", changed)).getString("code"))
    }

    @Test
    fun createIndexesOnlySafeProjectMetadataAndKeepsDomainWriteOnIndexFailure() {
        val events = mutableListOf<List<Any>>()
        val indexingExecutor = CreativeToolExecutor(
            owner = owner,
            repository = repository,
            writable = true,
            memoryEventRecorder = { eventOwner, id, type, content, occurredAt, importance ->
                events += listOf(eventOwner, id, type, content, occurredAt, importance)
                error("memory index unavailable")
            },
        )
        val create = JSONObject()
            .put("action", "create")
            .put("request_id", "create-request-1")
            .put("title", "海边的信")
            .put("premise", "never copy this premise into memory")
            .put("target_chars", 100)

        val first = JSONObject(indexingExecutor.execute("companion_creative", create))
        val retry = JSONObject(indexingExecutor.execute("companion_creative", JSONObject(create.toString())))

        assertTrue(first.getBoolean("ok"))
        assertTrue(retry.getBoolean("ok"))
        assertEquals(2, events.size)
        assertEquals(events[0][1], events[1][1])
        assertEquals(events[0][4], events[1][4])
        assertEquals("creative_project_created", events[0][2])
        assertTrue(events[0][3].toString().contains("海边的信"))
        assertFalse(events[0][3].toString().contains("never copy this premise"))
        assertEquals(1, repository.list(owner).getInt("total"))
    }

    @Test
    fun appendIndexesStableMilestonesWithoutCopyingDraftText() {
        val events = mutableListOf<List<Any>>()
        val indexingExecutor = CreativeToolExecutor(
            owner = owner,
            repository = repository,
            writable = true,
            memoryEventRecorder = { eventOwner, id, type, content, occurredAt, importance ->
                events += listOf(eventOwner, id, type, content, occurredAt, importance)
            },
        )
        val project = JSONObject(indexingExecutor.execute("companion_creative", JSONObject()
            .put("action", "create")
            .put("request_id", "milestone-project")
            .put("title", "进度测试")
            .put("target_chars", 100))).getJSONObject("project")
        events.clear()
        val args = JSONObject()
            .put("action", "append")
            .put("project_id", project.getString("id"))
            .put("expected_version", project.getInt("version"))
            .put("request_id", "milestone-chunk-1")
            .put("text", "private draft body that must never be copied")

        val first = JSONObject(indexingExecutor.execute("companion_creative", args))
        val retry = JSONObject(indexingExecutor.execute("companion_creative", JSONObject(args.toString())))

        assertTrue(first.getBoolean("ok"))
        assertTrue(retry.getBoolean("duplicate"))
        assertEquals(2, events.size)
        assertEquals(events[0][1], events[1][1])
        assertEquals("creative_milestone", events[0][2])
        assertTrue(events[0][3].toString().contains("25%"))
        assertFalse(events[0][3].toString().contains("private draft body"))
    }

    @Test
    fun appendIsIdempotentAndRejectsVersionConflict() {
        val project = call("create", "title" to "片段测试").getJSONObject("project")
        val id = project.getString("id")
        val args = JSONObject()
            .put("action", "append")
            .put("project_id", id)
            .put("expected_version", 1)
            .put("request_id", "turn-17-chunk-1")
            .put("text", "潮水退去后，信封留在湿沙上。")
        val first = JSONObject(executor.execute("companion_creative", args))
        assertTrue(first.getBoolean("ok"))
        assertFalse(first.getBoolean("duplicate"))
        assertEquals(2, first.getJSONObject("project").getInt("version"))

        val retry = JSONObject(executor.execute("companion_creative", JSONObject(args.toString())))
        assertTrue(retry.getBoolean("ok"))
        assertTrue(retry.getBoolean("duplicate"))
        assertEquals(1, retry.getJSONObject("project").getJSONArray("draft_chunks").length())

        val changedBody = JSONObject(args.toString()).put("text", "不一样的重试正文。")
        assertEquals("IDEMPOTENCY_KEY_REUSED", JSONObject(executor.execute("companion_creative", changedBody)).getString("code"))

        val stale = JSONObject(args.toString()).put("request_id", "turn-18-chunk-1")
        assertEquals("VERSION_CONFLICT", JSONObject(executor.execute("companion_creative", stale)).getString("code"))
    }

    @Test
    fun updateRequiresCurrentVersionAndPersistsSettings() {
        val project = call("create", "title" to "旧标题").getJSONObject("project")
        val id = project.getString("id")
        val updated = call(
            "update",
            "project_id" to id,
            "expected_version" to 1,
            "title" to "新标题",
            "tone" to "克制、温柔",
            "target_chars" to 3_000,
        )
        assertTrue(updated.getBoolean("ok"))
        assertEquals(2, updated.getJSONObject("project").getInt("version"))
        assertEquals("克制、温柔", updated.getJSONObject("project").getString("tone"))
        assertEquals(3_000, updated.getJSONObject("project").getInt("target_chars"))
        val stale = call("update", "project_id" to id, "expected_version" to 1, "title" to "覆盖")
        assertEquals("VERSION_CONFLICT", stale.getString("code"))
        assertEquals("新标题", call("get", "project_id" to id).getJSONObject("project").getString("title"))
    }

    @Test
    fun toolFailsClosedAndCatalogMarksOnlyMutationActions() {
        assertTrue(CreativeToolCatalog.isWriteAction(JSONObject().put("action", "create")))
        assertTrue(CreativeToolCatalog.isWriteAction(JSONObject().put("action", "update")))
        assertTrue(CreativeToolCatalog.isWriteAction(JSONObject().put("action", "append")))
        assertTrue(CreativeToolCatalog.isWriteAction(JSONObject()))
        assertFalse(CreativeToolCatalog.isWriteAction(JSONObject().put("action", "list")))
        assertFalse(CreativeToolCatalog.isWriteAction(JSONObject().put("action", "get")))
        assertTrue(CreativeToolCatalog.isRoleOwner(owner.value))
        assertFalse(CreativeToolCatalog.isRoleOwner("assistant"))
        assertFalse(CreativeToolCatalog.isRoleOwner("character:"))
        val readOnlyExecutor = CreativeToolExecutor(owner, repository)
        assertEquals(
            "READ_ONLY",
            JSONObject(readOnlyExecutor.execute(
                "companion_creative", JSONObject().put("action", "create").put("title", "未经授权"),
            )).getString("code"),
        )
        assertEquals(
            "READ_ONLY",
            JSONObject(readOnlyExecutor.execute(
                "companion_creative", JSONObject().put("action", "update"),
            )).getString("code"),
        )
        assertEquals(
            "READ_ONLY",
            JSONObject(readOnlyExecutor.execute(
                "companion_creative", JSONObject().put("action", "append"),
            )).getString("code"),
        )
        assertEquals(
            "ROLE_REQUIRED",
            JSONObject(CreativeToolExecutor(MemoryOwnerKey.Assistant, repository, writable = true).execute(
                "companion_creative", JSONObject().put("action", "list"),
            )).getString("code"),
        )

        val wrongTool = JSONObject(executor.execute("other", JSONObject()))
        assertEquals("UNKNOWN_TOOL", wrongTool.getString("code"))
        val badAction = JSONObject(executor.execute("companion_creative", JSONObject().put("action", "share")))
        assertEquals("INVALID_ACTION", badAction.getString("code"))
        assertEquals(
            "INVALID_ARGUMENT",
            JSONObject(executor.execute("companion_creative", JSONObject().put("action", "get").put("project_id", 17)))
                .getString("code"),
        )
        assertEquals(
            "INVALID_ARGUMENT",
            JSONObject(executor.execute("companion_creative", JSONObject().put("action", "list").put("offset", 1.5)))
                .getString("code"),
        )

        val tools = JSONArray()
        CreativeToolCatalog.appendTo(tools)
        assertEquals("companion_creative", tools.getJSONObject(0).getJSONObject("function").getString("name"))
    }

    private fun call(action: String, vararg values: Pair<String, Any>): JSONObject {
        val args = JSONObject().put("action", action)
        values.forEach { (key, value) -> args.put(key, value) }
        if (action == "create" && !args.has("request_id")) {
            args.put("request_id", "create-${System.nanoTime()}")
        }
        return JSONObject(executor.execute("companion_creative", args))
    }
}
