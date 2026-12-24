package io.github.luy.xiaoleai.data.library

import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityArtifactCacheTest {
    @Test
    fun writesAndReadsVerifiedArtifactWithStablePath() {
        val directory = Files.createTempDirectory("community-artifact").toFile()
        val cache = CommunityArtifactCache(directory)
        val payload = "skill package".toByteArray()
        val artifact = artifact(payload)
        val item = manifest()

        val file = cache.write(item, artifact, payload)

        assertTrue(file.isFile)
        assertTrue(file.name.contains("sample-item"))
        assertTrue(file.name.contains("1.0.0"))
        assertArrayEquals(payload, cache.read(item, artifact))
        assertFalse(directory.resolve("sample-item-1.0.0-${artifact.sha256}.part").exists())
    }

    @Test
    fun refusesInvalidPayloadAndDoesNotLeaveFinalFile() {
        val directory = Files.createTempDirectory("community-artifact-invalid").toFile()
        val cache = CommunityArtifactCache(directory)
        val artifact = artifact("expected".toByteArray())

        val failure = runCatching { cache.write(manifest(), artifact, "wrong".toByteArray()) }.exceptionOrNull()

        assertTrue(failure is CommunityArtifactException)
        assertFalse(directory.resolve("sample-item").listFiles()?.any { it.isFile } == true)
    }

    @Test
    fun removesAcorruptCachedArtifactInsteadOfReturningIt() {
        val directory = Files.createTempDirectory("community-artifact-corrupt").toFile()
        val cache = CommunityArtifactCache(directory)
        val payload = "valid".toByteArray()
        val artifact = artifact(payload)
        val item = manifest()
        val file = cache.write(item, artifact, payload)
        file.writeText("corrupt")

        assertNull(cache.read(item, artifact))
        assertFalse(file.exists())
    }

    private fun artifact(payload: ByteArray) = CommunityArtifact(
        url = "https://github.com/owner/community/releases/download/v1/item.zip",
        size = payload.size.toLong(),
        sha256 = sha256Hex(payload),
        mediaType = "application/zip",
    )

    private fun manifest() = CommunityItemManifest(
        id = "sample-item",
        kind = CommunityItemKind.Skill.wireValue,
        title = "Sample",
        summary = "Sample",
        version = "1.0.0",
        author = CommunityAuthor("author"),
        license = "MIT",
        artifacts = listOf(artifact("valid".toByteArray())),
        source = CommunitySource("owner/community", "deadbeef"),
    )
}
