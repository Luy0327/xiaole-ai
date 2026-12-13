package ai.xiaole.app.agent.terminal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionOutputJournalTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun largeOutputDoesNotGrowRetainedMemory() {
        val journal = SessionOutputJournal(
            outputDirectory = temporary.newFolder("journal"),
            previewLimitBytes = 256 * 1024,
            maxLogBytes = 64L * 1024 * 1024,
        )
        val chunk = ByteArray(8 * 1024) { (it % 251).toByte() }
        try {
            repeat(8 * 1024) { journal.append(chunk) }
            assertEquals(64L * 1024 * 1024, journal.totalBytesRead)
            assertEquals(64L * 1024 * 1024, journal.loggedBytes)
            assertEquals(256 * 1024, journal.retainedMemoryBytes)
            assertTrue(journal.outputComplete)

            val firstPage = journal.read(journal.cursorAt(0), maxBytes = 4 * 1024)
            val secondPage = journal.read(firstPage.next, maxBytes = 4 * 1024)
            assertArrayEquals(chunk.copyOfRange(0, 4 * 1024), firstPage.bytes)
            assertArrayEquals(chunk.copyOfRange(4 * 1024, 8 * 1024), secondPage.bytes)
            assertEquals(8L * 1024, secondPage.next.offsetBytes)
            assertFalse(firstPage.lostBefore)
            assertTrue(journal.read(journal.cursorAt(64L * 1024 * 1024 - chunk.size), chunk.size).bytes.contentEquals(chunk))
        } finally {
            journal.close()
        }
    }

    @Test
    fun outputLimitIsReportedWithoutStoppingAppendAccounting() {
        val journal = SessionOutputJournal(
            outputDirectory = temporary.newFolder("limited"),
            previewLimitBytes = 4,
            maxLogBytes = 6,
        )
        try {
            journal.append("abcdefghij".encodeToByteArray())
            assertEquals(10L, journal.totalBytesRead)
            assertEquals(6L, journal.loggedBytes)
            assertEquals(4, journal.retainedMemoryBytes)
            assertFalse(journal.outputComplete)
            assertEquals("OUTPUT_LIMIT", journal.reasonCode)
        } finally {
            journal.close()
        }
    }

    @Test
    fun sharedBudgetCapsStdoutAndStderrTogether() {
        val directory = temporary.newFolder("shared-budget")
        val budget = OutputWriteBudget(6)
        val stdout = SessionOutputJournal(directory, previewLimitBytes = 16, maxLogBytes = 6, sharedBudget = budget)
        val stderr = SessionOutputJournal(directory, previewLimitBytes = 16, maxLogBytes = 6, sharedBudget = budget)
        try {
            stdout.append("abcd".encodeToByteArray())
            stderr.append("efgh".encodeToByteArray())
            assertEquals(4L, stdout.loggedBytes)
            assertEquals(2L, stderr.loggedBytes)
            assertFalse(stderr.outputComplete)
            assertEquals("OUTPUT_LIMIT", stderr.reasonCode)
            assertEquals(6L, stdout.loggedBytes + stderr.loggedBytes)
        } finally {
            stdout.close()
            stderr.close()
        }
    }

    @Test
    fun cursorSkipsBytesThatCouldNotBeLoggedWithoutLooping() {
        val journal = SessionOutputJournal(previewLimitBytes = 2, maxLogBytes = 2)
        try {
            journal.append("abcdefgh".encodeToByteArray())
            val page = journal.read(journal.cursorAt(2), maxBytes = 4)
            assertTrue(page.lostBefore)
            assertEquals(8L, page.next.offsetBytes)
            assertTrue(page.bytes.isEmpty())
        } finally {
            journal.close()
        }
    }

    @Test
    fun cursorFromAnotherJournalReportsLostHistory() {
        val journal = SessionOutputJournal(previewLimitBytes = 32, maxLogBytes = 0)
        try {
            journal.append("output".encodeToByteArray())
            val page = journal.read(OutputCursor("another-generation", 0), maxBytes = 32, processExited = true)
            assertTrue(page.lostBefore)
            assertTrue(page.processExited)
            assertEquals("output", page.bytes.decodeToString())
        } finally {
            journal.close()
        }
    }
}
