package ai.xiaole.app.data.dsh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DshPluginTaskQueueTest {
    @Test
    fun tasksRunInOrderAndExposeTerminalState() = runBlocking {
        val queue = DshPluginTaskQueue(CoroutineScope(Dispatchers.Default))
        val order = mutableListOf<Int>()

        val first = queue.submit(DshPluginTaskKind.INSTALL, "first") {
            order += 1
            "ok"
        }
        val second = queue.submit(DshPluginTaskKind.INSTALL, "second") {
            order += 2
            "done"
        }

        assertEquals("ok", first.await())
        assertEquals("done", second.await())
        assertEquals(listOf(1, 2), order)
        assertTrue(queue.tasks.value.all { it.status == DshPluginTaskStatus.SUCCEEDED })
    }
}
