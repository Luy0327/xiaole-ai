package ai.xiaole.app.agent.terminal

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TerminalOutputSpillTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun writesStdoutAndStderrToAReadableFile() {
        val dir = temporary.newFolder("spill")
        val path = TerminalOutputSpill.write(dir, "out\n", "err\n")
        val file = File(requireNotNull(path))
        assertTrue(file.isFile)
        assertEquals("out\n\n[stderr]\nerr\n", file.readText())
    }

    @Test
    fun oversizedOutputKeepsWholeLinesAndMarksTheCut() {
        val dir = temporary.newFolder("spill")
        val text = ("x".repeat(100) + "\n").repeat(50_000)
        val path = TerminalOutputSpill.write(dir, text, "")
        val file = File(requireNotNull(path))
        assertTrue(file.length() <= TerminalOutputSpill.MAX_BYTES + 128)
        assertTrue(file.readText().contains(Regex("\\[output truncated at \\d+ bytes\\]\\n$")))
        val beforeMarker = file.readText().substringBefore("\n...[output truncated")
        assertTrue(beforeMarker.lines().filter(String::isNotEmpty).all { it.length == 100 })
    }

    @Test
    fun eachSpillGetsItsOwnFile() {
        val dir = temporary.newFolder("spill")
        val first = TerminalOutputSpill.write(dir, "a", "")
        val second = TerminalOutputSpill.write(dir, "b", "")
        assertNotEquals(first, second)
    }

    @Test
    fun missingDirectoryIsNotFatal() {
        assertNull(TerminalOutputSpill.write(null, "a", ""))
        val file = temporary.newFile("not-a-dir")
        assertNull(TerminalOutputSpill.write(file, "a", ""))
    }
}
