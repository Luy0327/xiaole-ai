package ai.xiaole.app.ui.state

import android.os.Looper
import androidx.compose.runtime.MutableState
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.ui.model.AgentMemoryUiState
import ai.xiaole.app.ui.model.MemoryScopeUi
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Small pure seams for write ownership and stale UI completion decisions. */
@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class AgentMemoryStoreScopeTest {
    @Test
    fun completionIsCurrentOnlyForMatchingRevisionAndConversation() {
        assertFalse(memoryWriteCompletionIsCurrent(4, 5, "a", "a"))
        assertFalse(memoryWriteCompletionIsCurrent(4, 4, "a", "b"))
        assertEquals(true, memoryWriteCompletionIsCurrent(4, 4, "a", "a"))
    }

    @Test
    fun roleplayOwnerMustMatchTargetAndReadOnlyScopeIsNotWritable() {
        assertFalse(memoryWriteAllowed(MemoryScopeUi("role_a")))
        assertFalse(memorySummaryOwnerMatches(MemoryScopeUi("role_a"), "role_b"))
        assertEquals(true, memorySummaryOwnerMatches(MemoryScopeUi("role_a"), "role_a"))
        assertEquals(true, memorySummaryOwnerMatches(MemoryScopeUi.Assistant, null))
    }

    @Test
    fun staleClearAuditCompletionDoesNotRefreshOrReplaceCurrentConversationState() {
        val parentJob = SupervisorJob()
        val storeScope = CoroutineScope(parentJob + Dispatchers.Main.immediate)
        val conversationReads = AtomicInteger()
        val store = AgentMemoryStore(RuntimeEnvironment.getApplication(), storeScope) {
            if (conversationReads.incrementAndGet() == 1) "conversation-a" else "conversation-b"
        }
        val initialState = store.memoryState

        try {
            store.clearAudit()
            awaitStoreJobs(parentJob)

            assertEquals("stale completion must not trigger a refresh", 2, conversationReads.get())
            assertEquals(initialState, store.memoryState)
        } finally {
            storeScope.cancel()
            XiaoleDatabase.closeForTests()
        }
    }

    @Test
    fun staleProposalFailureDoesNotRefreshOrReplaceCurrentConversationState() {
        val parentJob = SupervisorJob()
        val storeScope = CoroutineScope(parentJob + Dispatchers.Main.immediate)
        val conversationReads = AtomicInteger()
        val store = AgentMemoryStore(RuntimeEnvironment.getApplication(), storeScope) {
            if (conversationReads.incrementAndGet() == 1) "conversation-a" else "conversation-b"
        }
        val initialState = store.memoryState

        try {
            store.acceptProposal("missing-proposal")
            awaitStoreJobs(parentJob)

            assertEquals("stale failure must not trigger a refresh", 2, conversationReads.get())
            assertEquals(initialState, store.memoryState)
        } finally {
            storeScope.cancel()
            XiaoleDatabase.closeForTests()
        }
    }

    @Test
    fun readOnlyCharacterScopeRejectsMemoryMutations() {
        val parentJob = SupervisorJob()
        val storeScope = CoroutineScope(parentJob + Dispatchers.Main.immediate)
        val store = AgentMemoryStore(RuntimeEnvironment.getApplication(), storeScope) { "conversation-a" }
        val readOnlyState = AgentMemoryUiState(
            scope = MemoryScopeUi("role_1", "Mira"),
            availableRoleScope = MemoryScopeUi("role_1", "Mira"),
            isLoading = false,
            draft = "unchanged draft",
            savedContent = "saved content",
            notice = "existing notice",
        )

        try {
            setMemoryState(store, readOnlyState)
            store.updateMemoryDraft("replacement")
            store.setMemoryEnabled(false)
            store.saveMemory()
            store.clearMemory()
            store.editPerson()
            store.updatePersonName("replacement")
            store.updatePersonAddress("replacement")
            store.updatePersonRelation("replacement")
            store.updatePersonNote("replacement")
            store.updatePersonWeight(99)
            store.savePerson()
            store.clearAudit()
            store.acceptProposal("proposal")
            store.rejectProposal("proposal")
            store.importFrom("invalid://archive")
            store.forgetStructuredFact("fact", 1)
            store.configureExternalSource("contacts", true, true)
            store.syncExternalSources()
            store.forgetExternalSource("source")
            store.forgetExternalAdapter()
            store.summarizeNow()

            assertEquals(readOnlyState, store.memoryState)
            assertTrue("read-only actions must not schedule work", parentJob.children.none())
        } finally {
            storeScope.cancel()
            XiaoleDatabase.closeForTests()
        }
    }

    private fun setMemoryState(store: AgentMemoryStore, state: AgentMemoryUiState) {
        val delegate = store.javaClass.getDeclaredField("memoryState\$delegate")
        delegate.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (delegate.get(store) as MutableState<AgentMemoryUiState>).value = state
    }

    private fun awaitStoreJobs(parentJob: Job) {
        val mainLooper = shadowOf(Looper.getMainLooper())
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (parentJob.children.any() && System.nanoTime() < deadline) {
            mainLooper.idle()
            Thread.sleep(5)
        }
        mainLooper.idle()
        assertTrue("memory store jobs did not complete", parentJob.children.none())
    }
}
