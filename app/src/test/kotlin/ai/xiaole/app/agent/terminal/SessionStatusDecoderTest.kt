package ai.xiaole.app.agent.terminal

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionStatusDecoderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun markerSurvivesPreviewLimitAndEveryChunkBoundary() {
        val marker = "__XIAOLE_DECODER_TEST__"
        val outputPrefix = "x".repeat(64).encodeToByteArray()
        val statusBytes = "\n$marker:23:/tmp/目录\n".encodeToByteArray()
        val input = outputPrefix + statusBytes

        for (split in 0..statusBytes.size) {
            val journal = SessionOutputJournal(previewLimitBytes = 8, maxLogBytes = 0)
            val decoder = SessionStatusDecoder(marker, journal::append)
            decoder.feed(input, 0, outputPrefix.size + split)
            decoder.feed(input, outputPrefix.size + split, statusBytes.size - split)
            val status = decoder.finish()
            assertEquals(SessionStatusProtocol.Status(23, "/tmp/目录"), status)
            assertEquals(64L, journal.totalBytesRead)
            assertEquals(8, journal.retainedMemoryBytes)
            assertEquals("x".repeat(8), journal.text())
            journal.close()
        }
    }

    @Test
    fun utf8BytesSplitAcrossChunksArePreserved() {
        val marker = "__XIAOLE_UTF8_TEST__"
        val output = "开始🙂\n".encodeToByteArray()
        val markerLine = "\n$marker:0:/tmp/目录\n".encodeToByteArray()
        val received = ByteArrayOutputStream()
        val decoder = SessionStatusDecoder(marker) { bytes -> received.write(bytes) }
        val combined = output + markerLine

        combined.forEach { byte -> decoder.feed(byteArrayOf(byte)) }

        assertEquals(SessionStatusProtocol.Status(0, "/tmp/目录"), decoder.finish())
        assertEquals("开始🙂\n", received.toByteArray().decodeToString())
    }

    @Test
    fun diskWriteFailureDoesNotBlockExitStatus() {
        val marker = "__XIAOLE_DISK_FAILURE_TEST__"
        val journal = SessionOutputJournal(
            outputDirectory = temporary.newFolder("disk-full"),
            previewLimitBytes = 32,
            maxLogBytes = 64,
            openOutput = {
                object : OutputStream() {
                    override fun write(value: Int) {
                        throw IOException("No space left on device")
                    }

                    override fun write(bytes: ByteArray, offset: Int, length: Int) {
                        throw IOException("No space left on device")
                    }
                }
            },
        )
        val decoder = SessionStatusDecoder(marker, journal::append)
        try {
            decoder.feed("short output".encodeToByteArray())
            decoder.feed("\n$marker:7:/tmp\n".encodeToByteArray())
            assertEquals(SessionStatusProtocol.Status(7, "/tmp"), decoder.finish())
            assertFalse(journal.outputComplete)
            assertEquals("JOURNAL_WRITE_FAILED", journal.reasonCode)
            assertEquals("short output", journal.text())
        } finally {
            journal.close()
        }
    }

    @Test
    fun incompleteMarkerIsReturnedAsOutputWhenStreamEnds() {
        val marker = "__XIAOLE_PARTIAL_TEST__"
        val partial = "prefix\n__XIAOLE_PARTIAL".encodeToByteArray()
        val received = ByteArrayOutputStream()
        val decoder = SessionStatusDecoder(marker) { bytes -> received.write(bytes) }
        decoder.feed(partial)

        assertEquals(null, decoder.finish())
        assertTrue(received.toByteArray().contentEquals(partial))
    }
}
