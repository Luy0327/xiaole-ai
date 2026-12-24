package io.github.luy.xiaoleai.data.repository

import android.app.Application
import io.github.luy.xiaoleai.data.model.ExperienceStatus
import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecordStatus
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
class MemoryAndExperienceRepositoryTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun resetRepositories() {
        MemoryRecordRepository.init(context)
        MemoryRecordRepository.replaceAll(emptyList())
        ExperienceRepository.init(context)
        ExperienceRepository.replaceAll(emptyList())
    }

    @Test
    fun correctingMemoryIncrementsRevisionAndUpdatesOrigin() {
        val created = MemoryRecordRepository.create(
            kind = MemoryKind.FACT,
            text = "Use the compact layout",
            conditions = "On small screens",
            origin = MemoryOrigin.USER_STATED,
            sourceConversationId = "conversation-1",
            sourceTaskId = null,
            now = 10L,
        )
        assertNotNull(created)

        val corrected = MemoryRecordRepository.correct(
            id = created!!.id,
            text = "Use the compact layout after rotation",
            conditions = "On small screens after rotation",
            origin = MemoryOrigin.TOOL_OBSERVED,
            now = 20L,
        )

        assertNotNull(corrected)
        assertEquals("Use the compact layout after rotation", corrected!!.text)
        assertEquals(MemoryOrigin.TOOL_OBSERVED, corrected.origin)
        assertEquals(MemoryRecordStatus.ACTIVE, corrected.status)
        assertEquals(2, corrected.revision)
    }

    @Test
    fun correctingForgottenMemoryRestoresItToActive() {
        val created = MemoryRecordRepository.create(
            kind = MemoryKind.PROCEDURE,
            text = "Export as ZIP",
            conditions = "When sharing a work",
            origin = MemoryOrigin.TOOL_OBSERVED,
            sourceConversationId = null,
            sourceTaskId = "task-1",
        )!!
        MemoryRecordRepository.forget(created.id)

        val corrected = MemoryRecordRepository.correct(
            id = created.id,
            text = "Export as ZIP and keep the old version",
            conditions = "",
            origin = null,
        )

        assertEquals(MemoryRecordStatus.ACTIVE, corrected!!.status)
        assertEquals("Export as ZIP and keep the old version", corrected.text)
        assertEquals("", corrected.conditions)
    }

    @Test
    fun verifyingExperienceStoresTheEvidenceAndIncrementsRevision() {
        val created = ExperienceRepository.create(
            statement = "Stop recording when the app enters the background",
            conditions = "For recording tools",
            evidence = "",
            source = "Task review",
            sourceTaskId = "task-1",
            sourceConversationId = "conversation-1",
        )!!

        val verified = ExperienceRepository.verify(created.id, "Reproduced after a background transition")

        assertEquals(ExperienceStatus.VERIFIED, verified!!.status)
        assertEquals("Reproduced after a background transition", verified.evidence)
        assertEquals(2, verified.revision)
    }
}
