package io.github.luy.xiaoleai.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkFilesTest {
    @Test
    fun encodesAndDecodesFiles() {
        val files = listOf(
            WorkFile("index.html", "<h1>hello</h1>"),
            WorkFile("app.js", "console.log('hi')"),
        )

        assertEquals(files, WorkFiles.decode(WorkFiles.encode(files)))
    }

    @Test
    fun rejectsMissingEntryFileAndUnsafePaths() {
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalize(listOf(WorkFile("app.js", "console.log('hi')")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalize(listOf(WorkFile("../index.html", "<h1>hello</h1>")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalize(listOf(WorkFile("/index.html", "<h1>hello</h1>")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalize(
                listOf(
                    WorkFile("index.html", "<h1>hello</h1>"),
                    WorkFile("index.html", "<h1>again</h1>"),
                ),
            )
        }
    }

    @Test
    fun normalizesTitleWhitespaceAndKeepsCase() {
        assertEquals("Jump Game", WorkFiles.normalizeTitle("  Jump   Game\n"))
    }
}
