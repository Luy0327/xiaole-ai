package io.github.luy.xiaoleai.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityCenterProjectionTest {
    @Test
    fun projectsOnlyItemsForTheSelectedModule() {
        val index = CommunityCatalogIndex(
            generatedAt = "2026-12-24T00:00:00Z",
            repository = "owner/community",
            commit = "deadbeef",
            items = listOf(
                item("prompt", CommunityItemKind.SystemPrompt),
                item("skill", CommunityItemKind.Skill),
                item("mcp", CommunityItemKind.Mcp),
                item("character", CommunityItemKind.Character),
                item("plugin", CommunityItemKind.Plugin),
            ),
        )

        assertEquals(listOf("skill"), CommunityCenterProjection.itemsFor(index, CommunityItemKind.Skill).map { it.id })
        assertEquals(listOf("mcp"), CommunityCenterProjection.itemsFor(index, CommunityItemKind.Mcp).map { it.id })
    }

    @Test
    fun acceptsOnlyAnOwnerAndRepositoryPair() {
        assertEquals("owner/community", CommunityRepositoryRef.fromFullName("owner/community")?.fullName)
        assertNull(CommunityRepositoryRef.fromFullName(""))
        assertNull(CommunityRepositoryRef.fromFullName("owner"))
        assertNull(CommunityRepositoryRef.fromFullName("owner/community/extra"))
        assertNull(CommunityRepositoryRef.fromFullName("owner name/community"))
    }

    private fun item(id: String, kind: CommunityItemKind) = CommunityItemManifest(
        id = id,
        kind = kind.wireValue,
        title = id,
        summary = id,
        version = "1.0.0",
        author = CommunityAuthor("author"),
        license = "MIT",
        artifacts = listOf(
            CommunityArtifact(
                url = "https://github.com/owner/community/releases/download/v1/$id.zip",
                size = 1,
                sha256 = "a".repeat(64),
                mediaType = "application/zip",
            ),
        ),
        source = CommunitySource("owner/community", "deadbeef"),
    )
}
