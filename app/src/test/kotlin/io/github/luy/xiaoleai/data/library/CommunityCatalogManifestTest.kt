package io.github.luy.xiaoleai.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityCatalogManifestTest {
    @Test
    fun parsesFiveCommunityKindsAndKeepsPinnedArtifactMetadata() {
        CommunityItemKind.entries.forEach { kind ->
            val manifest = CommunityCatalogManifestParser.parseItem(
                validManifest(kind.wireValue),
            )

            assertEquals(kind, manifest.itemKind)
            assertEquals("1.2.3", manifest.version)
            assertEquals("a".repeat(64), manifest.artifacts.single().sha256)
            assertEquals("owner/community", manifest.source.repository)
            assertEquals("deadbeef", manifest.source.commit)
        }
    }

    @Test
    fun rejectsUnknownKindInvalidIdVersionAndArtifactHash() {
        val issues = CommunityCatalogManifestParser.validateItem(
            CommunityItemManifest(
                id = "Bad ID",
                kind = "unknown",
                title = "标题",
                summary = "说明",
                version = "latest",
                author = CommunityAuthor(name = "作者"),
                license = "MIT",
                artifacts = listOf(
                    CommunityArtifact(
                        url = "http://example.com/item.zip",
                        size = -1,
                        sha256 = "bad",
                        mediaType = "application/zip",
                    ),
                ),
                source = CommunitySource(repository = "owner/community", commit = ""),
            ),
        )

        assertTrue(issues.any { it.code == CommunityCatalogIssueCode.UNKNOWN_KIND })
        assertTrue(issues.any { it.code == CommunityCatalogIssueCode.INVALID_ID })
        assertTrue(issues.any { it.code == CommunityCatalogIssueCode.INVALID_VERSION })
        assertTrue(issues.any { it.code == CommunityCatalogIssueCode.INVALID_ARTIFACT })
        assertTrue(issues.any { it.code == CommunityCatalogIssueCode.INVALID_SOURCE })
    }

    @Test
    fun pluginRequiresZipExtensionPackage() {
        val raw = validManifest(CommunityItemKind.Plugin.wireValue).replace(
            "\"media_type\": \"application/zip\"",
            "\"media_type\": \"application/vnd.android.package-archive\"",
        )

        val failure = runCatching { CommunityCatalogManifestParser.parseItem(raw) }.exceptionOrNull()

        assertTrue(failure is CommunityCatalogFormatException)
        assertTrue(
            (failure as? CommunityCatalogFormatException)?.issues?.any { issue ->
                issue.code == CommunityCatalogIssueCode.PLUGIN_METADATA_MISSING
            } == true,
        )
    }

    @Test
    fun moduleRequiresModuleIdAndZipArtifact() {
        val raw = validManifest(CommunityItemKind.Module.wireValue).replace(
            "\"content\": {\"module_id\": \"sample_module\", \"root_manager\": \"magisk\"}",
            "\"content\": {}",
        )

        val failure = runCatching { CommunityCatalogManifestParser.parseItem(raw) }.exceptionOrNull()

        assertTrue(failure is CommunityCatalogFormatException)
        assertTrue(
            (failure as? CommunityCatalogFormatException)?.issues?.any { issue ->
                issue.code == CommunityCatalogIssueCode.MODULE_METADATA_INVALID
            } == true,
        )
    }

    @Test
    fun rejectsCommunityMcpWithNonHttpsEndpoint() {
        val raw = validManifest(CommunityItemKind.Mcp.wireValue).replace(
            "\"url\": \"https://example.com/mcp\"",
            "\"url\": \"http://example.com/mcp\"",
        )

        val failure = runCatching { CommunityCatalogManifestParser.parseItem(raw) }.exceptionOrNull()

        assertTrue(failure is CommunityCatalogFormatException)
        assertTrue(
            (failure as? CommunityCatalogFormatException)?.issues?.any { issue ->
                issue.field == "content.url"
            } == true,
        )
    }

    @Test
    fun rejectsCommunityMcpWithoutTransportOrToolScope() {
        val raw = validManifest(CommunityItemKind.Mcp.wireValue).replace(
            "\"content\": {\"transport\": \"http\", \"url\": \"https://example.com/mcp\", \"tool_scope\": [\"lookup\"]},",
            "\"content\": {},",
        )

        val failure = runCatching { CommunityCatalogManifestParser.parseItem(raw) }.exceptionOrNull()

        assertTrue(failure is CommunityCatalogFormatException)
        assertTrue(
            (failure as? CommunityCatalogFormatException)?.issues?.any { issue ->
                issue.field == "content.transport"
            } == true,
        )
        assertTrue(
            (failure as? CommunityCatalogFormatException)?.issues?.any { issue ->
                issue.field == "content.tool_scope"
            } == true,
        )
    }

    @Test
    fun rejectsCommunityMcpWithWildcardToolScope() {
        val raw = validManifest(CommunityItemKind.Mcp.wireValue).replace(
            "\"tool_scope\": [\"lookup\"]",
            "\"tool_scope\": [\"*\"]",
        )

        val failure = runCatching { CommunityCatalogManifestParser.parseItem(raw) }.exceptionOrNull()

        assertTrue(failure is CommunityCatalogFormatException)
        assertTrue(
            (failure as? CommunityCatalogFormatException)?.issues?.any { issue ->
                issue.field == "content.tool_scope"
            } == true,
        )
    }

    @Test
    fun rejectsDuplicateIdsInPinnedIndex() {
        val index = CommunityCatalogIndex(
            schema = CommunityCatalogIndex.SCHEMA,
            generatedAt = "2026-12-23T00:00:00Z",
            repository = "owner/community",
            commit = "deadbeef",
            items = listOf(
                CommunityCatalogManifestParser.parseItem(validManifest(CommunityItemKind.Skill.wireValue)),
                CommunityCatalogManifestParser.parseItem(
                    validManifest(CommunityItemKind.Skill.wireValue).replace(
                        "\"id\":\"sample-item\"",
                        "\"id\":\"sample-item\"",
                    ),
                ),
            ),
        )

        val issues = CommunityCatalogManifestParser.validateIndex(index)

        assertTrue(issues.any { it.code == CommunityCatalogIssueCode.DUPLICATE_ID })
    }

    private fun validManifest(kind: String): String {
        val mcpFields = if (kind == CommunityItemKind.Mcp.wireValue) {
            "\"content\": {\"transport\": \"http\", \"url\": \"https://example.com/mcp\", " +
                "\"tool_scope\": [\"lookup\"]},"
        } else {
            ""
        }
        val moduleFields = if (kind == CommunityItemKind.Module.wireValue) {
            """, "content": {"module_id": "sample_module", "root_manager": "magisk"}"""
        } else {
            ""
        }
        return """
        {
          "schema": "${CommunityItemManifest.SCHEMA}",
          "id": "sample-item",
          "kind": "$kind",
          "title": "Sample item",
          "summary": "A sample community item",
          "version": "1.2.3",
          "author": {"name": "作者", "url": "https://github.com/author"},
          "license": "MIT",
          "tags": ["demo"],
          "min_app_version": "3.1.1",
          "compatibility": {"android_min_sdk": 33, "agent_api": "v1"},
          "permissions": [],
          $mcpFields
          "artifacts": [{
            "url": "https://github.com/owner/community/releases/download/v1/item.zip",
            "size": 12,
            "sha256": "${"a".repeat(64)}",
            "media_type": "application/zip"
          }],
          "source": {"repository": "owner/community", "commit": "deadbeef"}$moduleFields
        }
        """.trimIndent()
    }
}
