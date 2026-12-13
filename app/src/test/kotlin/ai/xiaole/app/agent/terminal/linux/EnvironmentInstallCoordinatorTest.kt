package ai.xiaole.app.agent.terminal.linux

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnvironmentInstallCoordinatorTest {
    @get:Rule val folder = TemporaryFolder()
    private val record get() = File(folder.root, "install")

    @Test fun foregroundRefusalNeverStartsInstaller() {
        val started = AtomicInteger()
        val host = EnvironmentInstallCoordinator(record, { _, _ -> false }, { fail() })
        host.submit("root", "BASE") { started.incrementAndGet(); "done" }
        assertEquals(0, started.get())
        assertEquals("FOREGROUND_UNAVAILABLE", host.task.value?.detail)
        assertFalse(host.task.value!!.running)
    }

    @Test fun notificationCancellationStopsOnlyItsOwnTaskAndReleasesLease() = runBlocking {
        withTimeout(5000) {
            val released = CompletableDeferred<String>()
            lateinit var stop: () -> Unit
            val host = EnvironmentInstallCoordinator(record, { _, cancel -> stop = cancel; true }, { released.complete(it) })
            val id = host.submit("proot", "BASE") { progress -> progress("downloading"); awaitCancellation() }
            host.task.filterNotNull().first { it.detail == "downloading" }
            assertEquals(id, host.submit("chroot", "TOOLS") { error("second install started") })
            host.cancel("other")
            assertTrue(host.task.value!!.running)
            stop()
            assertEquals(id, released.await())
            assertEquals("CANCELLED", host.task.value?.stage)
            assertEquals("proot", host.task.value?.root)
        }
    }

    @Test fun interruptedRecordIsNotReplayed() = runBlocking {
        record.writeText("running=true\nid=old\ncomponent=BASE\nroot=proot\n")
        val host = EnvironmentInstallCoordinator(record, { _, _ -> error("unexpected restart") }, {})
        val status = withTimeout(5000) { host.task.filterNotNull().first() }
        assertEquals("INTERRUPTED", status.stage)
        assertFalse(status.running)
    }
}
