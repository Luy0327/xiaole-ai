package ai.xiaole.app.agent.terminal

import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class SessionStatusProtocolTest {
    @Test fun readDoesNotConsumeStatusCommand() {
        val process = ProcessBuilder("sh").start()
        try {
            process.outputStream.bufferedWriter().use { input ->
                input.write(SessionStatusProtocol.commandLine("RESULT", "read -r x; echo \"\$x\"; false") + "\n")
                input.flush()
                input.write("provided-input\n")
            }
            assertTrue(process.waitFor(3, TimeUnit.SECONDS))
            assertTrue(process.inputStream.bufferedReader().readText().startsWith("provided-input\n\nRESULT:1:"))
        } finally { process.destroy() }
    }

    @Test fun statusAndChineseOutputSurviveEveryChunkBoundary() {
        val bytes = "前面\n中文\nM:12:/目录:x\n".encodeToByteArray()
        for (split in 0..bytes.size) {
            val output = ByteArrayOutputStream()
            val decoder = SessionStatusDecoder("M", output::write)
            decoder.feed(bytes, split)
            decoder.feed(bytes.copyOfRange(split, bytes.size), bytes.size - split)
            assertEquals(SessionStatusProtocol.Status(12, "/目录:x"), decoder.finish())
            assertEquals("前面\n中文", output.toString("UTF-8"))
        }
    }

    @Test fun previewStaysBoundedAcross64MiB() {
        val journal = SessionOutputJournal(null)
        val block = ByteArray(8192) { 65 }
        repeat(8192) { journal.append(block, 0, block.size) }
        assertEquals(262144, journal.preview().length)
        assertEquals(67108864L, journal.total)
        assertEquals("LOG_UNAVAILABLE", journal.failure)
        journal.close()
    }
}
