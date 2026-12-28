package io.github.luy.xiaoleai.data.repository

import android.app.Application
import android.content.Context
import io.github.luy.xiaoleai.data.model.WorkFile
import io.github.luy.xiaoleai.data.model.WorkAsset
import io.github.luy.xiaoleai.data.model.WorkKind
import io.github.luy.xiaoleai.data.model.WorkPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class WorkRepositoryTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val createdIds = mutableListOf<String>()

    @After
    fun tearDown() {
        runBlocking(Dispatchers.IO) {
            createdIds.forEach { WorkRepository.deleteWork(it, context) }
            createdIds.clear()
        }
    }

    @Test
    fun createWorkStoresFirstVersionAndCurrentPointer() = runBlocking(Dispatchers.IO) {
        val work = WorkRepository.createWork(
            title = "记账本",
            files = listOf(WorkFile("index.html", "<h1>v1</h1>")),
            conversationId = "conversation-1",
            sourceMessageId = "message-1",
            now = 1_000L,
            context = context,
        )
        createdIds += work.id

        val versions = WorkRepository.versions(work.id, context)
        assertEquals(1, versions.size)
        assertEquals(1, versions.single().version)
        assertEquals("message-1", versions.single().sourceMessageId)
        assertEquals(versions.single().id, work.currentVersionId)
        assertEquals("conversation-1", work.conversationId)
        assertEquals("<h1>v1</h1>", versions.single().files.single().content)
    }

    @Test
    fun versionsAppendAndRestoringOldVersionCreatesANewVersion() = runBlocking(Dispatchers.IO) {
        val work = WorkRepository.createWork(
            title = "跳跃游戏",
            files = listOf(WorkFile("index.html", "<h1>v1</h1>")),
            now = 1_000L,
            context = context,
        )
        createdIds += work.id
        val first = WorkRepository.versions(work.id, context).single()

        val second = WorkRepository.appendVersion(
            workId = work.id,
            files = listOf(WorkFile("index.html", "<h1>v2</h1>")),
            now = 2_000L,
            context = context,
        )!!
        assertEquals(2, second.version)
        assertEquals(second.id, WorkRepository.work(work.id, context)!!.currentVersionId)

        val restored = WorkRepository.restoreVersion(work.id, first.id, now = 3_000L, context = context)!!
        assertEquals(3, restored.version)
        assertEquals("<h1>v1</h1>", restored.files.single().content)
        assertEquals(restored.id, WorkRepository.work(work.id, context)!!.currentVersionId)

        assertEquals(listOf(3, 2, 1), WorkRepository.versions(work.id, context).map { it.version })
        assertEquals(3_000L, WorkRepository.work(work.id, context)!!.updatedAt)
    }

    @Test
    fun workDataSurvivesVersionChanges() = runBlocking(Dispatchers.IO) {
        val work = WorkRepository.createWork(
            title = "记账本",
            files = listOf(WorkFile("index.html", "<h1>v1</h1>")),
            now = 1_000L,
            context = context,
        )
        createdIds += work.id

        assertTrue(WorkRepository.saveData(work.id, "records", "[1,2]", now = 1_100L, context = context))
        WorkRepository.appendVersion(
            workId = work.id,
            files = listOf(WorkFile("index.html", "<h1>v2</h1>")),
            now = 2_000L,
            context = context,
        )
        assertEquals(mapOf("records" to "[1,2]"), WorkRepository.data(work.id, context))
        assertEquals(mapOf("records" to "[1,2]"), WorkRepository.observeData(work.id, context).first())
    }

    @Test
    fun appendVersionReturnsNullForAnUnknownWork() = runBlocking(Dispatchers.IO) {
        assertNull(
            WorkRepository.appendVersion(
                workId = "does-not-exist",
                files = listOf(WorkFile("index.html", "<h1>v1</h1>")),
                context = context,
            ),
        )
    }

    @Test
    fun createPayloadWorkKeepsTextAndAttachedAssetsAcrossReload() = runBlocking(Dispatchers.IO) {
        val work = WorkRepository.createWorkPayload(
            title = "海边小说",
            payload = WorkPayload(
                kind = WorkKind.NOVEL.wire,
                text = "第一章\n风从海上来",
                assets = listOf(WorkAsset(id = "img_cover", caption = "封面")),
            ),
            conversationId = "conversation-text",
            context = context,
        )
        createdIds += work.id

        val version = WorkRepository.versions(work.id, context).single()
        assertEquals(WorkKind.NOVEL, version.kind)
        assertEquals("第一章\n风从海上来", version.text)
        assertEquals("img_cover", version.assets.single().id)
    }
}

