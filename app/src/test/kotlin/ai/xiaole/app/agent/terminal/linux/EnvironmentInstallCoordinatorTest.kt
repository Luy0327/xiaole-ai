package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnvironmentInstallCoordinatorTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun leavingObserverDoesNotCancelApplicationOwnedInstall(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope)
        val entered = CompletableDeferred<Unit>()
        val continueInstall = CompletableDeferred<Unit>()
        try {
            val taskId = coordinator.submit(request(), "Debian base") { _, _ ->
                entered.complete(Unit)
                continueInstall.await()
                EnvironmentInstallCompletion(success = true, summary = "installed")
            }
            entered.await()
            val pageObserver = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            pageObserver.cancel()
            continueInstall.complete(Unit)
            val task = awaitTask(coordinator, taskId)
            assertEquals(EnvironmentInstallState.SUCCEEDED, task.state)
            assertEquals("installed", task.summary)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun requestKeepsTheSelectedEnvironmentSnapshotAfterSelectionChanges(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope)
        val submitted = request()
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val received = AtomicReference<EnvironmentInstallRequest>()
        try {
            val id = coordinator.submit(submitted, "Python") { captured, _ ->
                received.set(captured)
                entered.complete(Unit)
                finish.await()
                EnvironmentInstallCompletion(true, "done")
            }
            entered.await()
            val newlySelected = submitted.copy(
                key = submitted.key.copy(
                    distribution = LinuxDistribution.ALPINE,
                    backend = LinuxExecutionBackend.CHROOT,
                    rootfsPath = "/data/data/app/files/terminal/alpine/rootfs",
                    installationId = "different-install",
                ),
            )
            assertNotEquals(newlySelected.key, submitted.key)
            finish.complete(Unit)
            awaitTask(coordinator, id)
            assertEquals(submitted, received.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun notificationStopCancelsOnlyTheOwnedInstallTask(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val stopCallback = AtomicReference<(() -> Unit)?>(null)
        val leaseReleased = CompletableDeferred<Unit>()
        var leaseReleases = 0
        val started = CompletableDeferred<Unit>()
        val unrelatedStarted = CompletableDeferred<Unit>()
        val unrelatedJob = scope.launch {
            unrelatedStarted.complete(Unit)
            CompletableDeferred<Unit>().await()
        }
        val coordinator = EnvironmentInstallCoordinator(
            store = store(),
            applicationScope = scope,
            acquireLease = { _, _, onStop -> stopCallback.set(onStop); true },
            releaseLease = { leaseReleases++; leaseReleased.complete(Unit) },
        )
        try {
            val taskId = coordinator.submit(request(), "SSH") { _, _ ->
                started.complete(Unit)
                CompletableDeferred<Unit>().await()
                EnvironmentInstallCompletion(true, "unreachable")
            }
            started.await()
            unrelatedStarted.await()
            stopCallback.get()?.invoke()
            val task = awaitTask(coordinator, taskId)
            assertEquals(EnvironmentInstallState.CANCELLED, task.state)
            assertTrue(task.reasonCode == null || task.reasonCode == EnvironmentInstallCoordinator.CANCELLED_BY_USER)
            assertEquals(0, coordinator.tasks.value.count { it.state in EnvironmentInstallState.activeStates })
            assertTrue(unrelatedJob.isActive)
            leaseReleased.await()
            assertEquals(1, leaseReleases)
        } finally {
            unrelatedJob.cancel()
            scope.cancel()
        }
    }

    @Test
    fun duplicateRequestReturnsExistingTaskIdWithoutStartingAnotherExecutor(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope)
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var starts = 0
        try {
            val request = request()
            val first = coordinator.submit(request, "Node") { _, _ ->
                starts++
                entered.complete(Unit)
                finish.await()
                EnvironmentInstallCompletion(true, "done")
            }
            entered.await()
            val second = coordinator.submit(request, "Node") { _, _ ->
                starts++
                EnvironmentInstallCompletion(true, "duplicate")
            }
            assertEquals(first, second)
            finish.complete(Unit)
            awaitTask(coordinator, first)
            assertEquals(1, starts)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun foregroundLeaseMustBeAcquiredBeforeExecutorRuns(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = EnvironmentInstallCoordinator(
            store = store(),
            applicationScope = scope,
            acquireLease = { _, _, _ -> false },
            releaseLease = {},
        )
        var started = false
        try {
            val id = coordinator.submit(request(), "Base") { _, _ ->
                started = true
                EnvironmentInstallCompletion(true, "should not run")
            }
            val task = awaitTask(coordinator, id)
            assertFalse(started)
            assertEquals(EnvironmentInstallState.FAILED, task.state)
            assertEquals(EnvironmentInstallCoordinator.FOREGROUND_UNAVAILABLE, task.reasonCode)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun differentConcurrentInstallIsRejectedAndUnrelatedWorkIsNotOwned(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope)
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        try {
            coordinator.submit(request(), "Node") { _, _ ->
                entered.complete(Unit)
                finish.await()
                EnvironmentInstallCompletion(true, "done")
            }
            entered.await()
            val unrelated = AtomicReference<Boolean>(false)
            val rejected = runCatching {
                coordinator.submit(request(component = "ssh"), "SSH") { _, _ ->
                    unrelated.set(true)
                    EnvironmentInstallCompletion(true, "should not run")
                }
            }
            assertTrue(rejected.isFailure)
            assertFalse(unrelated.get())
            finish.complete(Unit)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun processRecreationMarksPersistedNonterminalTasksInterruptedWithoutReplay(): Unit = runBlocking {
        val taskStore = store()
        val request = request()
        val interrupted = EnvironmentInstallTask(
            id = "task-restarted",
            request = request,
            label = "Debian base",
            state = EnvironmentInstallState.DOWNLOADING,
            progressBytes = 20,
            totalBytes = 100,
            reasonCode = null,
            summary = null,
            startedAt = 10,
            updatedAt = 20,
        )
        taskStore.write(listOf(interrupted))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var leaseAcquired = false
        try {
            val coordinator = EnvironmentInstallCoordinator(
                store = taskStore,
                applicationScope = scope,
                acquireLease = { _, _, _ -> leaseAcquired = true; true },
                releaseLease = {},
            )
            val task = coordinator.tasks.value.single()
            assertEquals(EnvironmentInstallState.INTERRUPTED, task.state)
            assertEquals(EnvironmentInstallCoordinator.PROCESS_INTERRUPTED, task.reasonCode)
            assertFalse(leaseAcquired)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun interruptedActivationIsReconciledBeforeNewInstallsCanStart(): Unit = runBlocking {
        val taskStore = store()
        val frozenRequest = request(component = "node")
        taskStore.write(listOf(EnvironmentInstallTask(
            "activating-before-restart", frozenRequest, "Node", EnvironmentInstallState.ACTIVATING,
            0, null, null, null, 10, 20,
        )))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val entered = CompletableDeferred<EnvironmentInstallRequest>()
        val finishRecovery = CompletableDeferred<Unit>()
        try {
            val coordinator = EnvironmentInstallCoordinator(
                store = taskStore,
                applicationScope = scope,
                acquireLease = { _, _, _ -> true },
                releaseLease = {},
                recoverActivation = { recovered ->
                    entered.complete(recovered)
                    finishRecovery.await()
                    EnvironmentInstallCompletion(false, "Rolled back", "ACTIVATION_ROLLED_BACK")
                },
            )
            assertEquals(frozenRequest, kotlinx.coroutines.withTimeout(2000) { entered.await() })
            val blocked = runCatching {
                coordinator.submit(request(component = "ssh"), "SSH") { _, _ ->
                    EnvironmentInstallCompletion(true, "should not run")
                }
            }
            assertTrue(blocked.exceptionOrNull() is EnvironmentInstallBusyException)
            finishRecovery.complete(Unit)
            val task = awaitTask(coordinator, "activating-before-restart")
            assertEquals(EnvironmentInstallState.INTERRUPTED, task.state)
            assertEquals("ACTIVATION_ROLLED_BACK", task.reasonCode)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun progressStagesPersistImmediatelyAndByteProgressIsThrottled(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var now = 1000L
        val taskStore = store()
        val coordinator = EnvironmentInstallCoordinator(
            store = taskStore,
            applicationScope = scope,
            acquireLease = { _, _, _ -> true },
            releaseLease = {},
            clock = { now },
            progressPersistIntervalMillis = 100,
        )
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        try {
            val id = coordinator.submit(request(), "APK analysis") { _, report ->
                report.update(EnvironmentInstallState.DOWNLOADING, 1, 10)
                now += 10
                report.update(EnvironmentInstallState.DOWNLOADING, 2, 10)
                report.update(EnvironmentInstallState.EXTRACTING, 2, 10)
                entered.complete(Unit)
                finish.await()
                EnvironmentInstallCompletion(true, "done")
            }
            entered.await()
            val persisted = taskStore.read().single { it.id == id }
            assertEquals(EnvironmentInstallState.EXTRACTING, persisted.state)
            finish.complete(Unit)
            assertEquals(EnvironmentInstallState.SUCCEEDED, awaitTask(coordinator, id).state)
        } finally {
            scope.cancel()
        }
    }

    private fun coordinator(
        scope: CoroutineScope,
        taskStore: EnvironmentInstallRecordStore = store(),
    ) = EnvironmentInstallCoordinator(
        store = taskStore,
        applicationScope = scope,
        acquireLease = { _, _, _ -> true },
        releaseLease = {},
    )

    private fun store() = EnvironmentInstallRecordStore(File(temporary.root, "install-tasks.json"))

    private fun request(component: String = "base") = EnvironmentInstallRequest(
        key = EnvironmentKey(
            distribution = LinuxDistribution.DEBIAN,
            backend = LinuxExecutionBackend.PROOT,
            rootfsPath = "/data/user/0/app/files/terminal-user/proot/debian/rootfs",
            installationId = "installation-a",
        ),
        componentId = component,
        operation = EnvironmentInstallOperation.INSTALL,
    )

    private suspend fun awaitTask(
        coordinator: EnvironmentInstallCoordinator,
        taskId: String,
    ): EnvironmentInstallTask {
        repeat(200) {
            coordinator.tasks.value.firstOrNull { it.id == taskId }?.let { task ->
                if (task.state !in EnvironmentInstallState.activeStates) return task
            }
            kotlinx.coroutines.delay(5)
        }
        error("Install task did not reach a terminal state: $taskId")
    }
}
