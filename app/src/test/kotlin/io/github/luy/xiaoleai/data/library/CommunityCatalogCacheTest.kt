package io.github.luy.xiaoleai.data.library

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityCatalogCacheTest {
    @Test
    fun writesAndReadsAValidatedIndex() {
        val directory = Files.createTempDirectory("community-catalog").toFile()
        val cache = CommunityCatalogCache(directory)
        val index = validIndex()

        assertTrue(cache.write(index))
        assertEquals(index, cache.read())
        assertTrue(directory.resolve("index.json").isFile)
        assertFalse(directory.resolve("index.json.tmp").exists())
    }

    @Test
    fun rejectsInvalidIndexAndKeepsNoPartialFile() {
        val directory = Files.createTempDirectory("community-catalog-invalid").toFile()
        val cache = CommunityCatalogCache(directory)
        val invalid = validIndex().copy(commit = "not-a-commit")

        assertFalse(cache.write(invalid))
        assertFalse(directory.resolve("index.json").exists())
    }

    @Test
    fun discardsCorruptOrOutdatedCache() {
        val directory = Files.createTempDirectory("community-catalog-corrupt").toFile()
        val file = directory.resolve("index.json")
        directory.mkdirs()
        file.writeText("{not-json}")

        assertNull(CommunityCatalogCache(directory).read())
    }

    private fun validIndex() = CommunityCatalogIndex(
        generatedAt = "2026-12-24T00:00:00Z",
        repository = "owner/community",
        commit = "deadbeef",
    )
}
