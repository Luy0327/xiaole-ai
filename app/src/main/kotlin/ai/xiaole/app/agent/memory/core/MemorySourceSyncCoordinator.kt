package ai.xiaole.app.agent.memory.core

import ai.xiaole.app.agent.device.RootAccess
import ai.xiaole.app.agent.memory.assertions.MemorySourceBatchExtractor
import ai.xiaole.app.agent.memory.assertions.MemorySummaryModel
import ai.xiaole.app.agent.rootworker.RootCommandGatewayAdapter
import ai.xiaole.app.agent.rootworker.RootWorkerRuntime
import ai.xiaole.app.agent.rootworker.RootWorkerTimeouts
import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.agent.tool.personal.AgentColorOsMemoryTools
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemorySourceSyncStateEntity
import ai.xiaole.app.data.db.memory.MemorySourceType
import ai.xiaole.app.data.repository.AgentMemoryRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceInput
import ai.xiaole.app.data.repository.memory.MemorySourcePage
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import ai.xiaole.app.ui.MainActivity
import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import org.json.JSONObject

internal class MemorySourceSyncCoordinator(
    context: Context,
    private val databaseProvider: () -> XiaoleDatabase = { XiaoleDatabase.get(context.applicationContext) },
    private val isForeground: () -> Boolean = { MainActivity.isInForeground },
    private val isRootGranted: () -> Boolean = { RootAccess.isGranted },
    private val isSupportedDevice: () -> Boolean = AgentToolCapabilities::isColorOsDevice,
    private val memoryEnabled: suspend () -> Boolean = AgentMemoryRepository::isEnabled,
    private val clock: () -> Long = System::currentTimeMillis,
    private val prepareReader: () -> Unit = {
        RootAccess.awaitOrRetryIfPreviouslyGranted(context.applicationContext)
        if (RootAccess.isGranted) {
            RootWorkerRuntime.get()?.ensureClient(RootWorkerTimeouts.CALL_TIMEOUT_MS)
        }
    },
    private val fetchPage: (String, String?) -> JSONObject = { type, cursor ->
        RootCommandGatewayAdapter().use { AgentColorOsMemoryTools(context.applicationContext, it).exportPage(type, cursor) }
    },
    private val modelCall: suspend (String) -> String? = MemorySummaryModel()::complete,
) {
    private val database get() = databaseProvider()
    private val owner = MemoryOwnerKey.Assistant

    suspend fun configure(type: MemorySourceType, enabled: Boolean? = null, autoAccept: Boolean? = null) {
        require(type in TYPES)
        database.withTransaction {
            val dao = database.memoryDao()
            val state = dao.sourceSyncState(owner.value, type.wire)
                ?: MemorySourceSyncStateEntity(owner.value, type.wire, updatedAt = 0)
            dao.upsertSourceSyncState(state.copy(
                enabled = enabled ?: state.enabled,
                autoAccept = autoAccept ?: state.autoAccept,
                lastSyncAt = if (enabled == true && !state.enabled) null else state.lastSyncAt,
                status = if (enabled == null) state.status else "idle",
                errorCode = if (enabled == null) state.errorCode else null,
                updatedAt = maxOf(clock(), state.updatedAt + 1),
            ))
        }
    }

    suspend fun sync(manual: Boolean) {
        if (!syncLock.tryLock()) return
        try {
            if (!isForeground() || !isSupportedDevice() || !memoryEnabled()) return
            val dao = database.memoryDao()
            val now = clock()
            val due = TYPES.mapNotNull { dao.sourceSyncState(owner.value, it.wire) }.filter {
                it.enabled && (manual || it.lastSyncAt?.let { at -> now - at in 0 until COOLDOWN_MS } != true)
            }
            if (due.isEmpty()) return
            currentCoroutineContext().ensureActive()
            try {
                prepareReader()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                for (state in due) {
                    updateIfCurrent(state, state.copy(status = "error", errorCode = "SOURCE_READ_FAILED"))
                }
                return
            }
            for (type in TYPES) syncType(type, manual)
        } finally {
            syncLock.unlock()
        }
    }

    private suspend fun syncType(type: MemorySourceType, manual: Boolean) {
        val dao = database.memoryDao()
        var state = dao.sourceSyncState(owner.value, type.wire) ?: return
        val now = clock()
        if (!state.enabled || !manual && state.lastSyncAt?.let { now - it in 0 until COOLDOWN_MS } == true) return
        if (!isRootGranted()) {
            updateIfCurrent(state, state.copy(status = "error", errorCode = "ROOT_REQUIRED"))
            return
        }
        val started = state.copy(lastSyncAt = now, status = "idle", errorCode = null)
        if (!updateIfCurrent(state, started)) return
        state = started
        try {
            val sourceRepository = MemorySourceRepository(database, clock)
            for (pageIndex in 0 until MAX_PAGES) {
                if (!authorized(state)) return
                val response = fetchPage(type.wire, state.cursorJson)
                if (!response.optBoolean("ok")) {
                    updateIfCurrent(state, state.copy(status = "error", errorCode = response.optString("code", "SOURCE_READ_FAILED")))
                    return
                }
                val page = decodePage(response)
                if (page.nextCursor != null && page.nextCursor == state.cursorJson) error("Source cursor did not advance")
                if (!authorized(state)) return
                val update = sourceRepository.ingestPage(state, page) ?: return
                state = update.state
                if (page.nextCursor == null) break
            }
            val pending = dao.pendingExternalSources(owner.value, type.wire, 8)
            if (pending.isNotEmpty() && authorized(state)) {
                val extractor = MemorySourceBatchExtractor(MemoryRepository(database, sourceRepository))
                val done = extractor.extract(owner, pending, state.autoAccept, { authorized(state) }, modelCall)
                if (!done) {
                    if (authorized(state)) updateIfCurrent(state, state.copy(status = "error", errorCode = "MEMORY_MODEL_UNAVAILABLE"))
                    return
                }
                if (!authorized(state)) return
                dao.markSourcesExtracted(pending.map { it.sourceId }, clock())
            }
            updateIfCurrent(state, state.copy(status = "synced", errorCode = null))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            updateIfCurrent(state, state.copy(status = "error", errorCode = "SOURCE_SYNC_FAILED"))
        }
    }

    private suspend fun authorized(state: MemorySourceSyncStateEntity): Boolean {
        currentCoroutineContext().ensureActive()
        return isForeground() && isRootGranted() && memoryEnabled() &&
            database.memoryDao().sourceSyncState(state.ownerKey, state.sourceType) == state
    }

    private suspend fun updateIfCurrent(expected: MemorySourceSyncStateEntity, next: MemorySourceSyncStateEntity): Boolean =
        database.withTransaction {
            val dao = database.memoryDao()
            if (dao.sourceSyncState(expected.ownerKey, expected.sourceType) != expected) return@withTransaction false
            dao.upsertSourceSyncState(next)
            true
        }

    private fun decodePage(response: JSONObject): MemorySourcePage {
        val records = response.getJSONArray("records")
        return MemorySourcePage((0 until records.length()).map { index ->
            val row = records.getJSONObject(index)
            MemorySourceInput(row.getString("source_key"), row.getString("content"),
                (row.opt("occurred_at") as? Number)?.toLong())
        }, response.opt("next_cursor") as? String)
    }

    companion object {
        val TYPES = listOf(MemorySourceType.XIAOBU_MEMORY, MemorySourceType.XIAOBU_ORDER, MemorySourceType.XIAOBU_PLACE)
        private val syncLock = Mutex()
        private const val COOLDOWN_MS = 30 * 60 * 1_000L
        private const val MAX_PAGES = 3
    }
}
