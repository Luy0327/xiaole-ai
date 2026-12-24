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

class CommunityLegacyProjectionTest {
    @Test
    fun legacyIndexProjectsToUnifiedKindsAndMarksItems() {
        val index = LibraryIndex(
            schema = 1,
            kind = LibraryKind.Skills.itemsDir,
            generatedAt = "2026-12-24T00:00:00Z",
            commit = "deadbeef",
            repository = "FengQiuFQ/Maple_Skills",
            items = listOf(
                LibraryItem(
                    id = "official/demo",
                    author = "official",
                    slug = "demo",
                    name = "Demo Skill",
                    description = "A demo",
                    path = "skills/official/demo",
                    size = 12,
                    files = listOf(LibraryFile("SKILL.md", 12, "b".repeat(64))),
                ),
            ),
        )

        val projected = CommunityLegacyProjection.fromLibrary(CommunityItemKind.Skill, index)

        assertEquals(1, projected.size)
        assertEquals(CommunityItemKind.Skill, projected.single().itemKind)
        assertTrue(projected.single().legacy)
        assertEquals("official-demo", projected.single().id)
    }

    @Test
    fun migrationReportListsMigratedAndSkippedItems() {
        val item = CommunityItemManifest(
            id = "skill-1",
            kind = CommunityItemKind.Skill.wireValue,
            title = "Skill",
            summary = "Skill",
            version = "1.0.0",
            author = CommunityAuthor("author"),
            license = "MIT",
            artifacts = listOf(
                CommunityArtifact("https://github.com/o/r/releases/download/v1/s.zip", 1, "a".repeat(64), "application/zip"),
            ),
            source = CommunitySource("o/r", "deadbeef"),
            legacy = true,
        )

        val report = CommunityLegacyProjection.migrationReport(listOf(item), listOf("skills:bad"))

        assertTrue(report.contains("migrated=1"))
        assertTrue(report.contains("item=skill/skill-1"))
        assertTrue(report.contains("skip=skills:bad"))
    }
}
