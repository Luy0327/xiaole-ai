package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ManagedComponentActivationTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun rejectedPreflightNeverChangesCurrentAndKeepsPreviousVersion() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")
        val activation = fixture.activation(store)
        val staging = "/opt/xiaole/node/v2"

        val result = activation.activate(key(), "node", staging) { false }

        assertFalse(result.success)
        assertEquals("VERIFICATION_FAILED", result.reasonCode)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
        assertEquals(ManagedActivationStage.STAGED, store.read(key(), "node")?.stage)
    }

    @Test
    fun successfulActivationVerifiesBeforeAtomicCurrentSwitchAndKeepsOldVersion() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/uv", "/opt/xiaole/uv/0.1")
        val activation = fixture.activation(store)
        val result = activation.activate(key(), "uv", "/opt/xiaole/uv/0.2") { versionDir ->
            fixture.calls += "verify:$versionDir"
            true
        }

        assertTrue(result.success)
        assertEquals("0.2", result.activeVersion)
        assertEquals("/opt/xiaole/uv/0.2", fixture.currentTarget)
        assertEquals(listOf("verify:/opt/xiaole/uv/0.2", "activate:/opt/xiaole/uv/0.2", "verify:/opt/xiaole/uv/current"), fixture.calls)
        assertTrue(fixture.versions.containsAll(setOf("/opt/xiaole/uv/0.1", "/opt/xiaole/uv/0.2")))
        assertEquals(ManagedActivationStage.COMMITTED, store.read(key(), "uv")?.stage)
    }

    @Test
    fun recoveryRollsBackPartiallySwitchedCurrentAndNeverDeletesVersions() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")
        val taskKey = key()
        store.write(
            ManagedActivationRecord(
                key = taskKey,
                componentId = "node",
                transactionId = "tx-1",
                stage = ManagedActivationStage.ACTIVATING,
                versionDir = "/opt/xiaole/node/v2",
                previousTarget = "/opt/xiaole/node/v1",
                currentLink = "/opt/xiaole/node/current",
                updatedAt = 10L,
            ),
        )
        fixture.currentTarget = "/opt/xiaole/node/v2"
        fixture.versions += "/opt/xiaole/node/v2"
        val activation = fixture.activation(store)

        val result = activation.recover(taskKey, "node")

        assertFalse(result.success)
        assertEquals("ACTIVATION_ROLLED_BACK", result.reasonCode)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
        assertTrue(fixture.versions.containsAll(setOf("/opt/xiaole/node/v1", "/opt/xiaole/node/v2")))
        assertEquals(ManagedActivationStage.ROLLED_BACK, store.read(taskKey, "node")?.stage)
    }

    @Test
    fun recoveryCompletesVerifiedTransactionWhenCurrentAlreadyPointsToNewVersion() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/uv", "/opt/xiaole/uv/0.2")
        val taskKey = key()
        store.write(
            ManagedActivationRecord(
                key = taskKey,
                componentId = "uv",
                transactionId = "tx-verified",
                stage = ManagedActivationStage.ACTIVATING,
                versionDir = "/opt/xiaole/uv/0.2",
                previousTarget = "/opt/xiaole/uv/0.1",
                currentLink = "/opt/xiaole/uv/current",
                updatedAt = 10L,
            ),
        )
        val result = fixture.activation(store).recover(taskKey, "uv") { true }

        assertTrue(result.success)
        assertEquals("0.2", result.activeVersion)
        assertEquals(ManagedActivationStage.COMMITTED, store.read(taskKey, "uv")?.stage)
    }

    @Test
    fun stagingTransactionCanBeRecoveredWithoutActivatingUnverifiedVersion() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")
        val taskKey = key()
        store.write(
            ManagedActivationRecord(
                key = taskKey,
                componentId = "node",
                transactionId = "tx-staged",
                stage = ManagedActivationStage.STAGED,
                versionDir = "/opt/xiaole/node/v2",
                previousTarget = "/opt/xiaole/node/v1",
                currentLink = "/opt/xiaole/node/current",
                updatedAt = 10L,
            ),
        )
        val verified = AtomicBoolean(false)

        val result = fixture.activation(store).recover(taskKey, "node") { verified.set(true); false }

        assertFalse(result.success)
        assertFalse(verified.get())
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
        assertEquals(ManagedActivationStage.STAGED, store.read(taskKey, "node")?.stage)
    }

    @Test
    fun currentSwitchFailureRestoresPreviousTarget() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "switch-failure"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1").apply {
            activationFailure = true
        }
        val result = fixture.activation(store).activate(key(), "node", "/opt/xiaole/node/v2") { true }

        assertFalse(result.success)
        assertEquals("ACTIVATION_SWITCH_FAILED", result.reasonCode)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
        assertEquals(ManagedActivationStage.ROLLED_BACK, store.read(key(), "node")?.stage)
        assertTrue(fixture.versions.contains("/opt/xiaole/node/v1"))
    }

    @Test
    fun unwritableTransactionJournalPreventsAnyCurrentSwitch() = runBlocking {
        val notDirectory = temporary.newFile("activation-record-is-a-file")
        val store = ManagedActivationRecordStore(notDirectory)
        val fixture = ActivationFixture("/opt/xiaole/uv", "/opt/xiaole/uv/0.1")

        val result = fixture.activation(store).activate(key(), "uv", "/opt/xiaole/uv/0.2") { true }

        assertFalse(result.success)
        assertEquals("/opt/xiaole/uv/0.1", fixture.currentTarget)
        assertTrue(fixture.calls.isEmpty())
    }

    @Test
    fun transactionPathsMustStayUnderComponentVersionDirectory() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")

        val result = fixture.activation(store).activate(key(), "node", "/tmp/attacker-version") { true }

        assertFalse(result.success)
        assertEquals("INVALID_ACTIVATION_PATH", result.reasonCode)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
        assertNull(store.read(key(), "node"))
    }

    @Test
    fun reservedCurrentPathCannotBeActivatedAsAVersion() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")
        val result = fixture.activation(store).activate(key(), "node", "/opt/xiaole/node/current") { true }

        assertFalse(result.success)
        assertEquals("INVALID_ACTIVATION_PATH", result.reasonCode)
        assertTrue(fixture.calls.isEmpty())
        assertNull(store.read(key(), "node"))
    }

    @Test
    fun previousTargetTraversalCannotBecomeARollbackDestination() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val previous = "/opt/xiaole/node/../../../outside"
        val fixture = ActivationFixture("/opt/xiaole/node", previous)
        val result = fixture.activation(store).activate(key(), "node", "/opt/xiaole/node/v2") { true }

        assertFalse(result.success)
        assertEquals("UNSUPPORTED_CURRENT_TARGET", result.reasonCode)
        assertEquals(previous, fixture.currentTarget)
        assertTrue(fixture.calls.isEmpty())
    }

    @Test
    fun rollbackRejectsJournalWithCurrentLinkOutsideComponent() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        store.write(ManagedActivationRecord(
            key(), "node", "corrupt", ManagedActivationStage.COMMITTED,
            "/opt/xiaole/node/v2", "/opt/xiaole/node/v1", "/outside/current", 1L,
        ))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v2")
        val result = fixture.activation(store).rollbackActiveVersion(key(), "node", "POST_CHECK_FAILED")

        assertFalse(result.success)
        assertEquals("INVALID_ACTIVATION_PATH", result.reasonCode)
        assertEquals("/opt/xiaole/node/v2", fixture.currentTarget)
        assertTrue(fixture.calls.isEmpty())
    }

    @Test
    fun exceptionDuringActiveVerificationRestoresPreviousVersion() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")
        val result = fixture.activation(store).activate(key(), "node", "/opt/xiaole/node/v2") { candidate ->
            if (candidate.endsWith("/current")) throw java.io.IOException("probe unavailable")
            true
        }

        assertFalse(result.success)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
        assertEquals(ManagedActivationStage.ROLLED_BACK, store.read(key(), "node")?.stage)
    }

    @Test
    fun cancellationAfterSwitchRestoresPreviousVersionAndPropagates() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")
        val result = runCatching {
            fixture.activation(store).activate(key(), "node", "/opt/xiaole/node/v2") { candidate ->
                if (candidate.endsWith("/current")) throw CancellationException("cancel install")
                true
            }
        }

        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
        assertEquals(ManagedActivationStage.ROLLED_BACK, store.read(key(), "node")?.stage)
    }

    @Test
    fun journalFailureAfterSwitchRollsBackEvenWhenRollbackCannotBeRecorded() = runBlocking {
        val directory = File(temporary.root, "activation").apply { mkdirs() }
        val store = ManagedActivationRecordStore(directory)
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")
        val result = fixture.activation(store).activate(key(), "node", "/opt/xiaole/node/v2") { candidate ->
            if (candidate.endsWith("/current")) {
                directory.listFiles()!!.forEach { it.delete() }
                check(directory.delete())
                directory.writeText("disk failure fixture")
            }
            true
        }

        assertFalse(result.success)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
    }

    @Test
    fun activeVerificationFailureRestoresPreviousTarget() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v1")
        val result = fixture.activation(store).activate(key(), "node", "/opt/xiaole/node/v2") {
            !it.endsWith("/current")
        }

        assertFalse(result.success)
        assertEquals("ACTIVE_VERSION_VERIFICATION_FAILED", result.reasonCode)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
    }

    @Test
    fun recoveryVerificationExceptionRollsBackInsteadOfEscaping() = runBlocking {
        val store = ManagedActivationRecordStore(File(temporary.root, "activation"))
        store.write(ManagedActivationRecord(
            key(), "node", "recover-failure", ManagedActivationStage.ACTIVATING,
            "/opt/xiaole/node/v2", "/opt/xiaole/node/v1", "/opt/xiaole/node/current", 1L,
        ))
        val fixture = ActivationFixture("/opt/xiaole/node", "/opt/xiaole/node/v2")
        val result = fixture.activation(store).recover(key(), "node") { throw java.io.IOException("probe failed") }

        assertFalse(result.success)
        assertEquals("/opt/xiaole/node/v1", fixture.currentTarget)
        assertEquals(ManagedActivationStage.ROLLED_BACK, store.read(key(), "node")?.stage)
    }

    private fun key() = EnvironmentKey(
        distribution = LinuxDistribution.DEBIAN,
        backend = LinuxExecutionBackend.PROOT,
        rootfsPath = "/data/user/0/app/files/terminal-user/proot/debian/rootfs",
        installationId = "install-a",
    )

    private class ActivationFixture(componentRoot: String, initialTarget: String) {
        var currentTarget: String? = initialTarget
        val versions = mutableSetOf(initialTarget)
        private val currentLink = "$componentRoot/current"
        val calls = mutableListOf<String>()
        var activationFailure = false

        fun activation(store: ManagedActivationRecordStore) = ManagedComponentActivation(
            store = store,
            inspectCurrent = { _, _, _ -> currentTarget },
            activateCurrent = { _, _, _, versionDir ->
                calls += "activate:$versionDir"
                if (activationFailure) {
                    Result.failure(IllegalStateException("switch failed"))
                } else {
                    currentTarget = versionDir
                    versions += versionDir
                    Result.success(Unit)
                }
            },
            restoreCurrent = { _, _, _, previous ->
                calls += "restore:$previous"
                currentTarget = previous
                Result.success(Unit)
            },
        )
    }
}
