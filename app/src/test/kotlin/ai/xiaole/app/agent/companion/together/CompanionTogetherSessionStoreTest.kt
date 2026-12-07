package ai.xiaole.app.agent.companion.together

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanionTogetherSessionStoreTest {
    @Test
    fun survivesStoreRecreationAndIsolatesOwnerAndConversation() {
        val root = File(RuntimeEnvironment.getApplication().noBackupFilesDir, "together_store_test")
        root.deleteRecursively()
        val store = CompanionTogetherSessionStore(root)
        val scope = CompanionTogetherScope(MemoryOwnerKey.character("c1"), "conversation-1")
        val session = CompanionTogetherSession(
            sessionId = "session-1",
            mode = CompanionTogetherMode.WORK,
            state = CompanionTogetherSessionState.ACTIVE,
            startedAt = 10,
            updatedAt = 11,
            goal = "Review the patch",
            progress = "Found a possible issue",
            currentStep = "Check state transitions",
        )

        store.write(scope, session)

        assertEquals(session, CompanionTogetherSessionStore(root).read(scope))
        assertNull(store.read(scope.copy(conversationId = "conversation-2")))
        assertNull(store.read(scope.copy(owner = MemoryOwnerKey.character("c2"))))
    }

    @Test
    fun recordOnlyModeAndStatusReadPermissionAreExplicit() {
        assertEquals(CompanionTogetherMode.WATCH, CompanionTogetherMode.fromWire("watch"))
        assertNull(CompanionTogetherMode.fromWire("phone_call"))
        assertEquals(CompanionTogetherSessionState.ACTIVE, CompanionTogetherSessionState.fromWire("active"))
        assertTrue(!CompanionTogetherSessionState.ACTIVE.let { it == CompanionTogetherSessionState.ENDED })
    }
}
