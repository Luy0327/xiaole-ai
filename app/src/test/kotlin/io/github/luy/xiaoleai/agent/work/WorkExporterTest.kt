package io.github.luy.xiaoleai.agent.work

import io.github.luy.xiaoleai.data.model.WorkFile
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WorkExporterTest {
    @Test
    fun zipKeepsEveryFileAtItsRelativePath() {
        val files = listOf(
            WorkFile("index.html", "<h1>hi</h1>"),
            WorkFile("game/main.js", "console.log('hi')"),
        )

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(WorkExporter.zip(files))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }

        assertEquals(mapOf("index.html" to "<h1>hi</h1>", "game/main.js" to "console.log('hi')"), entries)
    }

    @Test
    fun defaultFileNameIsSafeAndIncludesTheVersion() {
        val name = WorkExporter.defaultFileName("跳跃: 游戏/第2关", 3)
        assertEquals("跳跃_ 游戏_第2关-v3.zip", name)
        assertFalse(name.contains('/'))
        assertFalse(name.contains(':'))
        assertEquals("work-v1.zip", WorkExporter.defaultFileName("   ", 1))
    }
}
