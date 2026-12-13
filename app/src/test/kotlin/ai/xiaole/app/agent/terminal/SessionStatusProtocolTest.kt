package ai.xiaole.app.agent.terminal

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStatusProtocolTest {
    @Test fun readDoesNotConsumeStatusCommand() {
        val marker = "__XIAOLE_PROTOCOL_TEST__"
        val process = ProcessBuilder("sh").redirectErrorStream(true).start()
        try {
            val command = "read -r value; printf '<%s>\\n' \"\$value\""
            process.outputStream.bufferedWriter().use { writer ->
                writer.write(SessionStatusProtocol.commandLine(marker, command))
                writer.write("\n")
                writer.flush()
                writer.write("provided-input\n")
                writer.flush()
            }
            assertTrue(process.waitFor(3, TimeUnit.SECONDS))
            val lines = process.inputStream.bufferedReader().readText().lines()
            assertEquals("<provided-input>", lines.first())
            val status = lines.mapNotNull { SessionStatusProtocol.parseStatusLine(it, marker) }.single()
            assertEquals(0, status.exitCode)
            assertTrue(status.cwd!!.startsWith('/'))
        } finally {
            process.destroyForcibly()
        }
    }
}
