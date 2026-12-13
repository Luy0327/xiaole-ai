package ai.xiaole.app.data.repository.memory

import android.content.Context
import ai.xiaole.app.agent.memory.core.MemoryAtom
import ai.xiaole.app.agent.memory.core.MemoryEmbeddingText
import ai.xiaole.app.agent.memory.core.MemoryEmbeddingVectorCodec
import ai.xiaole.app.agent.memory.core.MemoryLocalEmbeddingSearch
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.agent.memory.core.MemoryVectorMath
import ai.xiaole.app.agent.terminal.linux.VerifiedArtifact
import ai.xiaole.app.agent.terminal.linux.VerifiedArtifactDownloader
import ai.xiaole.app.data.db.XiaoleDatabase
import androidx.room.withTransaction
import ai.xiaole.app.data.db.memory.MemoryEmbeddingEntity
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.EmbeddingEngine
import com.google.ai.edge.litertlm.EmbeddingEngineConfig
import com.google.ai.edge.litertlm.EmbeddingOptions
import com.google.ai.edge.litertlm.InputData
import java.io.Closeable
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class MemoryEmbeddingModelPhase {
    AVAILABLE,
    DOWNLOADING,
    INDEXING,
    READY,
    ERROR,
    REMOVING,
}

internal data class MemoryEmbeddingModelStatus(
    val phase: MemoryEmbeddingModelPhase = MemoryEmbeddingModelPhase.AVAILABLE,
    val installed: Boolean = false,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = MemoryEmbeddingModelRepository.MODEL_SIZE_BYTES,
    val indexedAtoms: Int = 0,
    val totalAtoms: Int = 0,
    val errorCode: String? = null,
)

internal interface MemoryEmbeddingModelDownloader {
    fun verify(target: File): Boolean
    suspend fun download(target: File, onProgress: suspend (Long, Long) -> Unit): Boolean
}

internal interface MemoryEmbeddingRuntime : Closeable {
    suspend fun embed(texts: List<String>): List<FloatArray>
}

internal fun interface MemoryEmbeddingRuntimeFactory {
    fun create(modelFile: File, cacheDirectory: File): MemoryEmbeddingRuntime
}

internal class MemoryEmbeddingModelRepository(
    context: Context,
    private val database: XiaoleDatabase = XiaoleDatabase.get(context.applicationContext),
    private val downloader: MemoryEmbeddingModelDownloader = PinnedMemoryEmbeddingModelDownloader(),
    private val runtimeFactory: MemoryEmbeddingRuntimeFactory = LiteRtMemoryEmbeddingRuntimeFactory,
    private val clock: () -> Long = System::currentTimeMillis,
    storageDirectory: File? = null,
    cacheDirectoryOverride: File? = null,
) : MemoryLocalEmbeddingSearch {
    private val appContext = context.applicationContext
    private val dao = database.memoryDao()
    private val modelDirectory = storageDirectory ?: File(appContext.noBackupFilesDir, "memory-models/embeddinggemma2")
    private val modelFile = File(modelDirectory, MODEL_FILE_NAME)
    private val stagingFile = File(modelDirectory, "$MODEL_FILE_NAME.part")
    private val cacheDirectory = cacheDirectoryOverride ?: File(appContext.cacheDir, "litertlm/$MODEL_ID")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val statusMutable = MutableStateFlow(MemoryEmbeddingModelStatus())
    private val verificationMutex = Mutex()
    private val workMutex = Mutex()
    private val removalMutex = Mutex()
    private val runtimeMutex = Mutex()
    @Volatile private var verifiedModelFile = false
    @Volatile private var removing = false
    @Volatile private var modelGeneration = 0L
    private var runtime: MemoryEmbeddingRuntime? = null
    @Volatile private var downloadJob: Job? = null
    @Volatile private var indexingJob: Job? = null

    val status: StateFlow<MemoryEmbeddingModelStatus> = statusMutable.asStateFlow()

    @Synchronized
    fun startDownloadAndIndex() {
        if (removing || downloadJob?.isActive == true || indexingJob?.isActive == true) return
        downloadJob = scope.launch { downloadAndIndex() }
    }

    suspend fun downloadAndIndex() {
        workMutex.withLock {
            if (removing) return
            var failureCode = "download_failed"
            try {
                if (!ensureModelVerified()) {
                    statusMutable.value = MemoryEmbeddingModelStatus(
                        phase = MemoryEmbeddingModelPhase.DOWNLOADING,
                        totalBytes = MODEL_SIZE_BYTES,
                    )
                    closeRuntimeAndClearCache()
                    check(modelDirectory.isDirectory || modelDirectory.mkdirs()) { "embedding_directory_unavailable" }
                    deleteFileChecked(stagingFile)
                    val downloaded = downloader.download(stagingFile) { bytes, total ->
                        statusMutable.update { status ->
                            status.copy(
                                phase = MemoryEmbeddingModelPhase.DOWNLOADING,
                                downloadedBytes = bytes,
                                totalBytes = total.takeIf { size -> size > 0 } ?: MODEL_SIZE_BYTES,
                                errorCode = null,
                            )
                        }
                    }
                    if (!downloaded || !downloader.verify(stagingFile)) {
                        deleteFileChecked(stagingFile)
                        statusMutable.value = MemoryEmbeddingModelStatus(
                            phase = MemoryEmbeddingModelPhase.ERROR,
                            errorCode = "download_failed",
                        )
                        return
                    }
                    deleteFileChecked(modelFile)
                    if (!stagingFile.renameTo(modelFile)) {
                        stagingFile.copyTo(modelFile, overwrite = true)
                        deleteFileChecked(stagingFile)
                    }
                    verifiedModelFile = false
                    failureCode = "model_verification_failed"
                    check(ensureModelVerified()) { failureCode }
                }
                failureCode = "index_failed"
                indexAllActiveAtoms()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                statusMutable.update {
                    it.copy(
                        phase = MemoryEmbeddingModelPhase.ERROR,
                        installed = verifiedModelFile && modelFile.isFile,
                        errorCode = failureCode,
                    )
                }
            }
        }
    }

    fun removeDownloadedModel() {
        scope.launch { removeModelNow() }
    }

    suspend fun removeModelNow() {
        removalMutex.withLock {
            removing = true
            modelGeneration++
            statusMutable.value = statusMutable.value.copy(phase = MemoryEmbeddingModelPhase.REMOVING)
            try {
                val jobs = synchronized(this) {
                    listOfNotNull(downloadJob, indexingJob).distinct().also { running -> running.forEach(Job::cancel) }
                }
                jobs.joinAll()
                workMutex.withLock {
                    closeRuntimeAndClearCache()
                    dao.deleteEmbeddingsForModel(MODEL_ID)
                    deleteFileChecked(modelFile)
                    deleteFileChecked(stagingFile)
                    verifiedModelFile = false
                }
                statusMutable.value = MemoryEmbeddingModelStatus()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                statusMutable.update {
                    it.copy(
                        phase = MemoryEmbeddingModelPhase.ERROR,
                        installed = modelFile.isFile,
                        errorCode = "remove_failed",
                    )
                }
            } finally {
                verifiedModelFile = false
                removing = false
            }
        }
    }

    suspend fun refreshStatus() {
        if (removing || statusMutable.value.phase in setOf(
                MemoryEmbeddingModelPhase.DOWNLOADING,
                MemoryEmbeddingModelPhase.INDEXING,
                MemoryEmbeddingModelPhase.REMOVING,
            )
        ) return
        if (!ensureModelVerified()) {
            statusMutable.value = MemoryEmbeddingModelStatus()
            return
        }
        val (indexed, total) = countIndexedAtoms()
        statusMutable.value = MemoryEmbeddingModelStatus(
            phase = if (indexed >= total) MemoryEmbeddingModelPhase.READY else MemoryEmbeddingModelPhase.INDEXING,
            installed = true,
            downloadedBytes = MODEL_SIZE_BYTES,
            indexedAtoms = indexed,
            totalAtoms = total,
        )
        if (indexed < total) startIndexingIfNeeded()
    }

    override suspend fun search(
        owner: MemoryOwnerKey,
        query: String,
        atoms: List<MemoryAtom>,
        limit: Int,
    ): List<Pair<MemoryAtom, Double>>? {
        val generation = modelGeneration
        if (removing || query.isBlank() || atoms.isEmpty() || limit <= 0 || !ensureModelVerified()) return null
        statusMutable.update { if (it.installed) it else it.copy(installed = true, phase = MemoryEmbeddingModelPhase.INDEXING) }
        return try {
            val queryVector = embed(listOf(MemoryEmbeddingText.query(query))).singleOrNull() ?: return emptyList()
            val ownerKey = MemoryOwners.storageKey(owner)
            val activeAtoms = atoms.take(MAX_SEARCH_ATOMS)
            val atomIds = activeAtoms.map { it.atomId }.distinct()
            val rows = if (atomIds.isEmpty()) emptyList() else dao.embeddingsForAtoms(ownerKey, MODEL_ID, atomIds)
            val atomById = activeAtoms.associateBy { it.atomId }
            val vectors = rows.asSequence()
                .mapNotNull { row ->
                    val atom = atomById[row.atomId]?.takeIf { it.revision == row.revision }
                        ?: return@mapNotNull null
                    val vector = decodeModelVector(row)
                        ?: return@mapNotNull null
                    atom.atomId to vector
                }
                .toMap()
                .toMutableMap()
            val missing = activeAtoms.filter { it.atomId !in vectors }.take(MAX_LAZY_INDEX_PER_QUERY)
            if (missing.isNotEmpty()) {
                statusMutable.update { it.copy(phase = MemoryEmbeddingModelPhase.INDEXING, installed = true) }
                startIndexingIfNeeded()
                try {
                    val computed = embed(missing.map { MemoryEmbeddingText.document(it.representation.take(MAX_DOCUMENT_CHARS)) })
                    val entries = missing.zip(computed).map { (atom, vector) ->
                        if (vector.size != EMBEDDING_DIMENSIONS) error("embedding_dimension_mismatch")
                        MemoryEmbeddingEntity(
                            ownerKey = ownerKey,
                            atomId = atom.atomId,
                            revision = atom.revision,
                            modelId = MODEL_ID,
                            dimensions = vector.size,
                            vectorBytes = MemoryEmbeddingVectorCodec.encode(vector),
                            createdAt = clock(),
                        )
                    }
                    storeCurrentEmbeddings(entries, generation).forEach { entry ->
                        vectors[entry.atomId] = MemoryEmbeddingVectorCodec.decode(entry.vectorBytes, entry.dimensions)!!
                    }
                    startIndexingIfNeeded()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    return null
                }
            }
            if (removing || generation != modelGeneration) return null
            val currentAtoms = dao.activeAtoms(ownerKey).associateBy { it.atomId }
            activeAtoms.mapNotNull { atom ->
                if (currentAtoms[atom.atomId]?.revision != atom.revision) return@mapNotNull null
                val vector = vectors[atom.atomId] ?: return@mapNotNull null
                val similarity = MemoryVectorMath.cosine(queryVector, vector)
                if (similarity < MIN_SIMILARITY) null else atom to similarity
            }
                .sortedWith(compareByDescending<Pair<MemoryAtom, Double>> { it.second }.thenBy { it.first.atomId })
                .take(limit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    internal fun closeForTests() {
        scope.cancel()
        runtime?.close()
        runtime = null
    }

    @Synchronized
    private fun startIndexingIfNeeded() {
        if (removing || indexingJob?.isActive == true || downloadJob?.isActive == true) return
        if (!statusMutable.value.installed) return
        indexingJob = scope.launch {
            try {
                workMutex.withLock { indexAllActiveAtoms() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                statusMutable.update {
                    it.copy(
                        phase = MemoryEmbeddingModelPhase.ERROR,
                        installed = true,
                        errorCode = "index_failed",
                    )
                }
            }
        }
    }

    private suspend fun ensureModelVerified(): Boolean = verificationMutex.withLock {
        if (removing) return@withLock false
        if (verifiedModelFile) return@withLock true
        val verified = withContext(Dispatchers.IO) { downloader.verify(modelFile) }
        verifiedModelFile = verified
        if (!verified && modelFile.exists()) modelFile.delete()
        verified
    }

    private suspend fun indexAllActiveAtoms() {
        while (true) {
            currentCoroutineContext().ensureActive()
            indexActiveSnapshot()
            val (indexed, total) = countIndexedAtoms()
            statusMutable.value = MemoryEmbeddingModelStatus(
                phase = if (indexed >= total) MemoryEmbeddingModelPhase.READY else MemoryEmbeddingModelPhase.INDEXING,
                installed = true,
                downloadedBytes = MODEL_SIZE_BYTES,
                indexedAtoms = indexed,
                totalAtoms = total,
            )
            if (indexed >= total) return
        }
    }

    private suspend fun indexActiveSnapshot() {
        val generation = modelGeneration
        val owners = dao.activeMemoryOwners()
        val atomsByOwner = owners.associateWith { owner -> dao.activeAtoms(owner) }
        val total = atomsByOwner.values.sumOf { it.size }
        var indexed = 0
        statusMutable.value = MemoryEmbeddingModelStatus(
            phase = MemoryEmbeddingModelPhase.INDEXING,
            installed = true,
            downloadedBytes = MODEL_SIZE_BYTES,
            indexedAtoms = 0,
            totalAtoms = total,
        )
        for ((ownerKey, atoms) in atomsByOwner) {
            val atomIds = atoms.map { it.atomId }
            if (atomIds.isEmpty()) {
                dao.deleteEmbeddingsForOwner(ownerKey, MODEL_ID)
                continue
            }
            dao.deleteEmbeddingsForOwnerExceptAtoms(ownerKey, MODEL_ID, atomIds)
            val cachedRows = dao.embeddingsForOwner(ownerKey, MODEL_ID)
            val rowsById = cachedRows.groupBy { it.atomId }
            val valid = atoms.filter { atom ->
                rowsById[atom.atomId].orEmpty().any { row ->
                    row.revision == atom.revision &&
                        decodeModelVector(row) != null
                }
            }.mapTo(mutableSetOf()) { it.atomId to it.revision }
            indexed += valid.size
            statusMutable.update { it.copy(indexedAtoms = indexed, totalAtoms = total) }
            val missing = atoms.filter { (it.atomId to it.revision) !in valid }
            for (batch in missing.chunked(INDEX_BATCH_SIZE)) {
                val vectors = embed(batch.map { MemoryEmbeddingText.document(it.representation.take(MAX_DOCUMENT_CHARS)) })
                if (vectors.size != batch.size) error("embedding_batch_size_mismatch")
                val rows = batch.zip(vectors).map { (atom, vector) ->
                    if (vector.size != EMBEDDING_DIMENSIONS) error("embedding_dimension_mismatch")
                    MemoryEmbeddingEntity(
                        ownerKey = ownerKey,
                        atomId = atom.atomId,
                        revision = atom.revision,
                        modelId = MODEL_ID,
                        dimensions = vector.size,
                        vectorBytes = MemoryEmbeddingVectorCodec.encode(vector),
                        createdAt = clock(),
                    )
                }
                indexed += storeCurrentEmbeddings(rows, generation).size
                statusMutable.update { it.copy(indexedAtoms = indexed, totalAtoms = total) }
            }
        }
    }

    private fun decodeModelVector(row: MemoryEmbeddingEntity): FloatArray? {
        if (row.dimensions != EMBEDDING_DIMENSIONS) return null
        return MemoryEmbeddingVectorCodec.decode(row.vectorBytes, EMBEDDING_DIMENSIONS)
            ?.takeIf { vector -> vector.any { it != 0f } }
    }

    private suspend fun storeCurrentEmbeddings(
        rows: List<MemoryEmbeddingEntity>,
        generation: Long,
    ): List<MemoryEmbeddingEntity> = database.withTransaction {
        currentCoroutineContext().ensureActive()
        if (removing || generation != modelGeneration) return@withTransaction emptyList()
        val currentRows = rows.filter { row ->
            val atom = dao.atom(row.ownerKey, row.atomId)
            atom?.state == "active" && atom.revision == row.revision
        }
        dao.upsertEmbeddings(currentRows)
        currentRows.forEach { row -> dao.deleteStaleEmbeddings(row.ownerKey, row.atomId, row.revision) }
        currentRows
    }

    private suspend fun countIndexedAtoms(): Pair<Int, Int> {
        var total = 0
        var indexed = 0
        for (ownerKey in dao.activeMemoryOwners()) {
            val atoms = dao.activeAtoms(ownerKey)
            total += atoms.size
            val rowsById = dao.embeddingsForOwner(ownerKey, MODEL_ID).groupBy { it.atomId }
            indexed += atoms.count { atom ->
                rowsById[atom.atomId].orEmpty().any { row ->
                    row.revision == atom.revision &&
                        decodeModelVector(row) != null
                }
            }
        }
        return indexed to total
    }

    private suspend fun embed(texts: List<String>): List<FloatArray> {
        if (texts.isEmpty()) return emptyList()
        return runtimeMutex.withLock {
            if (!ensureModelVerified()) error("embedding_model_unavailable")
            val activeRuntime = runtime ?: runtimeFactory.create(modelFile, cacheDirectory).also { runtime = it }
            activeRuntime.embed(texts).also { vectors ->
                check(vectors.size == texts.size) { "embedding_batch_size_mismatch" }
                check(vectors.all { vector ->
                    vector.size == EMBEDDING_DIMENSIONS && vector.all(Float::isFinite) && vector.any { it != 0f }
                }) { "embedding_invalid_vector" }
            }
        }
    }

    private suspend fun closeRuntimeAndClearCache() {
        runtimeMutex.withLock {
            val activeRuntime = runtime
            runtime = null
            try {
                activeRuntime?.close()
            } finally {
                check(!cacheDirectory.exists() || cacheDirectory.deleteRecursively()) { "embedding_cache_removal_failed" }
            }
        }
    }

    private fun deleteFileChecked(file: File) {
        check(!file.exists() || file.delete()) { "embedding_file_removal_failed" }
    }

    private class PinnedMemoryEmbeddingModelDownloader : MemoryEmbeddingModelDownloader {
        private val downloader = VerifiedArtifactDownloader()

        override fun verify(target: File): Boolean = downloader.verify(MODEL_ARTIFACT, target)

        override suspend fun download(target: File, onProgress: suspend (Long, Long) -> Unit): Boolean =
            downloader.download(MODEL_ARTIFACT, target, onProgress)
    }

    private object LiteRtMemoryEmbeddingRuntimeFactory : MemoryEmbeddingRuntimeFactory {
        override fun create(modelFile: File, cacheDirectory: File): MemoryEmbeddingRuntime {
            cacheDirectory.mkdirs()
            return LiteRtMemoryEmbeddingRuntime(modelFile, cacheDirectory)
        }
    }

    private class LiteRtMemoryEmbeddingRuntime(
        modelFile: File,
        cacheDirectory: File,
    ) : MemoryEmbeddingRuntime {
        private val engine = EmbeddingEngine(
            EmbeddingEngineConfig(
                modelPath = modelFile.absolutePath,
                backend = Backend.CPU(),
                cacheDir = cacheDirectory.absolutePath,
                maxInputLength = MAX_INPUT_TOKENS,
            ),
        ).apply { initialize() }

        override suspend fun embed(texts: List<String>): List<FloatArray> =
            engine.computeEmbeddingBatchAsync(
                contentsBatch = texts.map { listOf(InputData.Text(it)) },
                options = EmbeddingOptions(normalize = true, outputSize = EMBEDDING_DIMENSIONS),
            ).map { it.embedding }

        override fun close() = engine.close()
    }

    companion object {
        const val MODEL_ID = "embeddinggemma2-text270m-9be6e8b9-d768-promptv1"
        const val MODEL_SIZE_BYTES = 164_626_432L
        const val MODEL_SHA256 = "2d079ee2f6f066b1f368e8d7c819f55214eaef1d0513b312321901f30ab286fb"
        const val EMBEDDING_DIMENSIONS = 768
        private const val MODEL_FILE_NAME = "embeddinggemma-2-text-270m.litertlm"
        private const val MODEL_REVISION = "9be6e8b90982095dc05c2bd162e4b954ee4dbac7"
        private const val MAX_INPUT_TOKENS = 512
        private const val MAX_DOCUMENT_CHARS = 500
        private const val INDEX_BATCH_SIZE = 8
        private const val MAX_SEARCH_ATOMS = 500
        private const val MAX_LAZY_INDEX_PER_QUERY = 8
        private const val MIN_SIMILARITY = 0.12
        private const val MODEL_URL =
            "https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm/resolve/$MODEL_REVISION/$MODEL_FILE_NAME"
        private val MODEL_ARTIFACT = VerifiedArtifact(
            id = MODEL_ID,
            version = MODEL_REVISION,
            fileName = MODEL_FILE_NAME,
            url = MODEL_URL,
            sha256 = MODEL_SHA256,
            sizeBytes = MODEL_SIZE_BYTES,
        )
        @Volatile private var instance: MemoryEmbeddingModelRepository? = null

        fun get(context: Context): MemoryEmbeddingModelRepository = instance ?: synchronized(this) {
            instance ?: MemoryEmbeddingModelRepository(context.applicationContext).also { instance = it }
        }
    }
}
