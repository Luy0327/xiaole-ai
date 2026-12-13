package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryAtom
import ai.xiaole.app.agent.memory.core.MemoryAtomState
import ai.xiaole.app.agent.memory.core.MemoryEmbeddingVectorCodec
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemoryAtomEntity
import ai.xiaole.app.data.db.memory.MemoryEmbeddingEntity
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemoryEmbeddingModelRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var modelFile: File
    private lateinit var downloader: FakeModelDownloader
    private lateinit var repository: MemoryEmbeddingModelRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        modelFile = File(context.cacheDir, "test-embedding-model-dir/embeddinggemma-2-text-270m.litertlm")
        downloader = FakeModelDownloader()
        repository = MemoryEmbeddingModelRepository(
            context = context,
            database = database,
            downloader = downloader,
            runtimeFactory = FakeEmbeddingRuntimeFactory,
            storageDirectory = File(context.cacheDir, "test-embedding-model-dir"),
            cacheDirectoryOverride = File(context.cacheDir, "test-embedding-cache"),
        )
    }

    @After
    fun tearDown() {
        repository.closeForTests()
        database.close()
        modelFile.delete()
        File(contextCacheDirectory(), "test-embedding-model-dir").deleteRecursively()
        File(contextCacheDirectory(), "test-embedding-cache").deleteRecursively()
    }

    @Test
    fun downloadIsExplicitAndIndexedVectorsDriveLocalRecall(): Unit = runBlocking(Dispatchers.IO) {
        val shanghai = atom("atom-shanghai", "用户喜欢上海生煎")
        val beijing = atom("atom-beijing", "用户喜欢北京烤鸭")
        database.memoryDao().insertAtom(shanghai.toEntity())
        database.memoryDao().insertAtom(beijing.toEntity())

        assertEquals(MemoryEmbeddingModelPhase.AVAILABLE, repository.status.value.phase)
        assertEquals(0, downloader.downloadCalls)

        repository.downloadAndIndex()
        val recalled = repository.search(
            owner = MemoryOwnerKey.Assistant,
            query = "上海",
            atoms = listOf(shanghai, beijing),
            limit = 5,
        )

        assertEquals(1, downloader.downloadCalls)
        assertEquals(MemoryEmbeddingModelPhase.READY, repository.status.value.phase)
        assertEquals(listOf("atom-shanghai"), recalled?.map { it.first.atomId })
        assertEquals(2, repository.status.value.indexedAtoms)
    }

    @Test
    fun removingDownloadedModelDeletesItsVectorsAndFile(): Unit = runBlocking(Dispatchers.IO) {
        val memory = atom("atom-1", "用户喜欢上海生煎")
        database.memoryDao().insertAtom(memory.toEntity())
        repository.downloadAndIndex()

        repository.removeModelNow()

        assertFalse(modelFile.exists())
        assertTrue(database.memoryDao().embeddingsForOwner("assistant", MemoryEmbeddingModelRepository.MODEL_ID).isEmpty())
        assertEquals(MemoryEmbeddingModelPhase.AVAILABLE, repository.status.value.phase)
    }

    @Test
    fun removingModelCancelsAndJoinsAnActiveDownload(): Unit = runBlocking(Dispatchers.IO) {
        val blockingDownloader = FakeModelDownloader(blockUntilCancelled = true)
        val cancellableRepository = MemoryEmbeddingModelRepository(
            context = RuntimeEnvironment.getApplication() as Context,
            database = database,
            downloader = blockingDownloader,
            runtimeFactory = FakeEmbeddingRuntimeFactory,
            storageDirectory = modelFile.parentFile,
            cacheDirectoryOverride = File(modelFile.parentFile, "cache"),
        )
        cancellableRepository.startDownloadAndIndex()
        blockingDownloader.started.await()

        cancellableRepository.removeModelNow()

        assertTrue(blockingDownloader.cancelled)
        assertEquals(MemoryEmbeddingModelPhase.AVAILABLE, cancellableRepository.status.value.phase)
        cancellableRepository.closeForTests()
    }

    @Test
    fun indexingReplacesCachedVectorsWithTheWrongModelDimensions(): Unit = runBlocking(Dispatchers.IO) {
        val memory = atom("atom-1", "用户喜欢上海生煎")
        database.memoryDao().insertAtom(memory.toEntity())
        database.memoryDao().upsertEmbedding(
            MemoryEmbeddingEntity(
                ownerKey = "assistant",
                atomId = memory.atomId,
                revision = 1,
                modelId = MemoryEmbeddingModelRepository.MODEL_ID,
                dimensions = 2,
                vectorBytes = MemoryEmbeddingVectorCodec.encode(floatArrayOf(1f, 0f)),
                createdAt = 1L,
            ),
        )

        repository.downloadAndIndex()

        val cached = database.memoryDao().embedding("assistant", memory.atomId, 1, MemoryEmbeddingModelRepository.MODEL_ID)
        assertEquals(768, cached?.dimensions)
        assertEquals(listOf("atom-1"), repository.search(MemoryOwnerKey.Assistant, "上海", listOf(memory), 5)?.map { it.first.atomId })
    }

    @Test
    fun indexingDoesNotWriteAnOldRevisionAfterTheFactIsCorrected(): Unit = runBlocking(Dispatchers.IO) {
        val memory = atom("atom-1", "用户喜欢上海生煎")
        database.memoryDao().insertAtom(memory.toEntity())
        replaceRuntimeBeforeEmbedding {
            database.memoryDao().updateAtom(memory.toEntity().copy(revision = 2, representation = "用户改为喜欢北京烤鸭"))
        }

        repository.downloadAndIndex()

        assertNull(database.memoryDao().embedding("assistant", memory.atomId, 1, MemoryEmbeddingModelRepository.MODEL_ID))
        assertEquals(2, database.memoryDao().atom("assistant", memory.atomId)?.revision)
        assertEquals(768, database.memoryDao().embedding("assistant", memory.atomId, 2, MemoryEmbeddingModelRepository.MODEL_ID)?.dimensions)
        assertEquals(MemoryEmbeddingModelPhase.READY, repository.status.value.phase)
    }

    @Test
    fun indexingDoesNotRestoreVectorsAfterTheFactIsForgotten(): Unit = runBlocking(Dispatchers.IO) {
        val memory = atom("atom-1", "用户喜欢上海生煎")
        database.memoryDao().insertAtom(memory.toEntity())
        replaceRuntimeBeforeEmbedding {
            database.memoryDao().updateAtom(memory.toEntity().copy(revision = 2, state = "retracted"))
            database.memoryDao().deleteEmbeddingsForAtom("assistant", memory.atomId)
        }

        repository.downloadAndIndex()

        assertTrue(database.memoryDao().embeddingsForOwner("assistant", MemoryEmbeddingModelRepository.MODEL_ID).isEmpty())
        assertEquals(0, repository.status.value.totalAtoms)
        assertEquals(0, repository.status.value.indexedAtoms)
    }

    @Test
    fun failedLazyDocumentEmbeddingAllowsTheCallerToFallBack(): Unit = runBlocking(Dispatchers.IO) {
        replaceRuntimeBeforeEmbedding { texts ->
            if (texts.any { it.startsWith("title:") }) error("document_inference_failed")
        }
        repository.downloadAndIndex()
        val memory = atom("atom-1", "用户喜欢上海生煎")
        database.memoryDao().insertAtom(memory.toEntity())

        val result = repository.search(MemoryOwnerKey.Assistant, "上海", listOf(memory), 5)

        assertNull(result)
    }

    @Test
    fun runtimeCloseFailureDoesNotLeaveRemovalPermanentlyBlocked(): Unit = runBlocking(Dispatchers.IO) {
        repository.closeForTests()
        repository = MemoryEmbeddingModelRepository(
            context = RuntimeEnvironment.getApplication() as Context,
            database = database,
            downloader = downloader,
            runtimeFactory = MemoryEmbeddingRuntimeFactory { model, cache ->
                val delegate = FakeEmbeddingRuntimeFactory.create(model, cache)
                object : MemoryEmbeddingRuntime {
                    override suspend fun embed(texts: List<String>) = delegate.embed(texts)
                    override fun close() { error("native_close_failed") }
                }
            },
            storageDirectory = modelFile.parentFile,
            cacheDirectoryOverride = File(contextCacheDirectory(), "test-embedding-cache"),
        )
        val memory = atom("atom-1", "用户喜欢上海生煎")
        database.memoryDao().insertAtom(memory.toEntity())
        repository.downloadAndIndex()

        repository.removeModelNow()

        assertEquals(MemoryEmbeddingModelPhase.ERROR, repository.status.value.phase)
        repository.removeModelNow()
        assertEquals(MemoryEmbeddingModelPhase.AVAILABLE, repository.status.value.phase)
        assertFalse(modelFile.exists())
    }

    @Test
    fun modelFileDeletionFailureReportsAnErrorAndCanBeRetried(): Unit = runBlocking(Dispatchers.IO) {
        modelFile.mkdirs()
        val blocker = File(modelFile, "blocker").apply { writeText("test") }

        repository.removeModelNow()

        assertEquals(MemoryEmbeddingModelPhase.ERROR, repository.status.value.phase)
        assertTrue(modelFile.exists())
        blocker.delete()
        repository.removeModelNow()
        assertEquals(MemoryEmbeddingModelPhase.AVAILABLE, repository.status.value.phase)
    }

    @Test
    fun modelInstallFileFailureReportsAnErrorInsteadOfThrowing(): Unit = runBlocking(Dispatchers.IO) {
        modelFile.mkdirs()
        File(modelFile, "blocker").writeText("test")

        repository.downloadAndIndex()

        assertEquals(MemoryEmbeddingModelPhase.ERROR, repository.status.value.phase)
    }

    private fun replaceRuntimeBeforeEmbedding(beforeEmbedding: suspend (List<String>) -> Unit) {
        repository.closeForTests()
        repository = MemoryEmbeddingModelRepository(
            context = RuntimeEnvironment.getApplication() as Context,
            database = database,
            downloader = downloader,
            runtimeFactory = MemoryEmbeddingRuntimeFactory { model, cache ->
                val delegate = FakeEmbeddingRuntimeFactory.create(model, cache)
                object : MemoryEmbeddingRuntime {
                    override suspend fun embed(texts: List<String>): List<FloatArray> {
                        beforeEmbedding(texts)
                        return delegate.embed(texts)
                    }

                    override fun close() = delegate.close()
                }
            },
            storageDirectory = modelFile.parentFile,
            cacheDirectoryOverride = File(contextCacheDirectory(), "test-embedding-cache"),
        )
    }

    private fun MemoryAtom.toEntity() = MemoryAtomEntity(
        atomId = atomId,
        ownerKey = owner.value,
        subject = subject,
        predicate = predicate,
        objectText = objectText,
        representation = representation,
        confidence = confidence,
        importance = importance,
        state = state.name.lowercase(),
        revision = revision,
        singleValue = false,
        factKey = null,
        activeSingleKey = null,
        validFrom = null,
        validTo = null,
        pinned = pinned,
        searchText = representation,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun atom(id: String, text: String) = MemoryAtom(
        atomId = id,
        owner = MemoryOwnerKey.Assistant,
        subject = "user",
        predicate = "preference",
        objectText = text,
        representation = text,
        confidence = 0.9,
        importance = 40,
        pinned = false,
        state = MemoryAtomState.ACTIVE,
        revision = 1,
        factKey = null,
        validFrom = null,
        validTo = null,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun contextCacheDirectory() = (RuntimeEnvironment.getApplication() as Context).cacheDir

    private class FakeModelDownloader(
        private val blockUntilCancelled: Boolean = false,
    ) : MemoryEmbeddingModelDownloader {
        val started = CompletableDeferred<Unit>()
        var cancelled = false
            private set
        var downloadCalls = 0
            private set

        override fun verify(target: File): Boolean = target.isFile && target.readText() == "test-model"

        override suspend fun download(target: File, onProgress: suspend (Long, Long) -> Unit): Boolean {
            downloadCalls++
            started.complete(Unit)
            if (blockUntilCancelled) {
                try { awaitCancellation() } finally { cancelled = true }
            }
            target.parentFile?.mkdirs()
            target.writeText("test-model")
            onProgress(10, 10)
            return true
        }
    }

    private object FakeEmbeddingRuntimeFactory : MemoryEmbeddingRuntimeFactory {
        override fun create(modelFile: File, cacheDirectory: File): MemoryEmbeddingRuntime = object : MemoryEmbeddingRuntime {
            override suspend fun embed(texts: List<String>): List<FloatArray> = texts.map { text ->
                if (text.contains("上海")) FloatArray(MemoryEmbeddingModelRepository.EMBEDDING_DIMENSIONS) { index -> if (index == 0) 1f else 0f }
                else FloatArray(MemoryEmbeddingModelRepository.EMBEDDING_DIMENSIONS) { index -> if (index == 1) 1f else 0f }
            }

            override fun close() = Unit
        }
    }
}
