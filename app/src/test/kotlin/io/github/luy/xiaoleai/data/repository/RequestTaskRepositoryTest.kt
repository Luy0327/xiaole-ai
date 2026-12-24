package io.github.luy.xiaoleai.data.repository

import android.app.Application
import io.github.luy.xiaoleai.data.model.RequestTaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RequestTaskRepositoryTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun resetRepository() {
        RequestTaskRepository.init(context)
        RequestTaskRepository.replaceAll(emptyList())
    }

    @Test
    fun startPersistsTheActualExecutionDevice() {
        RequestTaskRepository.start(
            runId = "run-local-device",
            conversationId = "conversation-1",
            prompt = "build a game",
            executionDeviceId = "device-local",
            executionDeviceName = "Pixel test",
        )

        val record = RequestTaskRepository.state.value.single()
        assertEquals(RequestTaskStatus.RUNNING, record.status)
        assertEquals("device-local", record.executionDeviceId)
        assertEquals("Pixel test", record.executionDeviceName)
    }

    @Test
    fun legacyRecordsWithoutDeviceRemainUnrecorded() {
        RequestTaskRepository.start(
            runId = "run-legacy-shape",
            conversationId = "conversation-1",
            prompt = "legacy task",
        )

        val record = RequestTaskRepository.state.value.single()
        assertNotNull(record)
        assertEquals(null, record.executionDeviceId)
        assertEquals(null, record.executionDeviceName)
    }
}
