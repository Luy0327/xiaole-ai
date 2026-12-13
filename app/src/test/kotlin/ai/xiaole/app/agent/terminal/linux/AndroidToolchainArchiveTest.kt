package ai.xiaole.app.agent.terminal.linux

import java.io.File
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.zip.UnixStat
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AndroidToolchainArchiveTest {
    @get:Rule val folder = TemporaryFolder()

    private fun extract(vararg entries: Pair<String, String>, links: Boolean = false, limit: Long = 100): File {
        val archive = folder.newFile()
        ZipArchiveOutputStream(archive).use { zip ->
            entries.forEach { (name, value) ->
                val entry = ZipArchiveEntry(name.removePrefix("@"))
                if (name.startsWith('@')) entry.unixMode = UnixStat.LINK_FLAG or 511
                zip.putArchiveEntry(entry)
                zip.write(value.toByteArray())
                zip.closeArchiveEntry()
            }
        }
        val output = folder.newFolder()
        runBlocking { AndroidToolchainArchive.extract(archive, output, limit, allowLinks = links) }
        return output
    }

    @Test fun acceptsWrapperAndLocalNdkLinks() {
        val dir = extract("gradlew" to "run", "@bin/clang++" to "clang", "bin/clang" to "elf", links = true)
        assertTrue(File(dir, "gradlew").canExecute())
        assertEquals("elf", File(dir, "bin/clang++").readText())
    }

    @Test fun rejectsTraversalDuplicatesLinksAndCumulativeOverflow() {
        assertThrows(IllegalArgumentException::class.java) { extract("../outside" to "oops") }
        assertFalse(File(folder.root, "outside").exists())
        assertThrows(IllegalArgumentException::class.java) { extract("one" to "a", "one" to "b") }
        assertThrows(IllegalArgumentException::class.java) { extract("@link" to "file", "file" to "abc") }
        assertThrows(IllegalArgumentException::class.java) { extract("@link" to "../outside", links = true) }
        assertThrows(IllegalArgumentException::class.java) { extract("a" to "123", "b" to "45", limit = 4) }
    }
}
