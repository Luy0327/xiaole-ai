package io.github.luy.xiaoleai.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityLocalProjectionTest {
    @Test
    fun keepsLocalOnlyItemsAndAddsCommunityItemsOnce() {
        val merged = CommunityLocalProjection.merge(
            kind = CommunityItemKind.Skill,
            local = listOf(
                CommunityLocalItem(
                    kind = CommunityItemKind.Skill,
                    id = "local-1",
                    title = "本地 Skill",
                    summary = "只在本地",
                ),
                CommunityLocalItem(
                    kind = CommunityItemKind.Skill,
                    id = "remote-1",
                    title = "",
                    summary = "",
                    communityId = "remote-1",
                ),
            ),
            community = listOf(
                manifest("remote-1", CommunityItemKind.Skill, "社区 Skill"),
                manifest("remote-2", CommunityItemKind.Skill, "另一个 Skill"),
                manifest("prompt", CommunityItemKind.SystemPrompt, "提示词"),
            ),
        )

        assertEquals(listOf("local-1", "remote-2", "remote-1"), merged.map { it.id })
        assertEquals(CommunityLocalSource.Community, merged.first { it.id == "remote-1" }.source)
        assertEquals("社区 Skill", merged.first { it.id == "remote-1" }.title)
        assertTrue(merged.none { it.kind != CommunityItemKind.Skill })
    }

    @Test
    fun localCommunityItemDoesNotDuplicateTheSameCommunityEntry() {
        val merged = CommunityLocalProjection.merge(
            kind = CommunityItemKind.SystemPrompt,
            local = listOf(
                CommunityLocalItem(
                    kind = CommunityItemKind.SystemPrompt,
                    id = "saved",
                    title = "保存的提示词",
                    summary = "",
                    communityId = "prompt",
                ),
            ),
            community = listOf(manifest("prompt", CommunityItemKind.SystemPrompt, "社区提示词")),
        )

        assertEquals(1, merged.size)
        assertEquals("保存的提示词", merged.single().title)
        assertEquals(CommunityLocalSource.Community, merged.single().source)
    }

    @Test
    fun installedPluginLinksToCommunityItemById() {
        val merged = CommunityLocalProjection.merge(
            kind = CommunityItemKind.Plugin,
            local = listOf(
                CommunityLocalItem(
                    kind = CommunityItemKind.Plugin,
                    id = "plugin-1",
                    title = "本地插件",
                    summary = "",
                    communityId = "plugin-1",
                ),
            ),
            community = listOf(manifest("plugin-1", CommunityItemKind.Plugin, "社区插件")),
            // “我的”只列本地内容；社区独有条目不在这里重复出现。
            includeCommunityOnly = false,
        )

        assertEquals(1, merged.size)
        assertEquals("plugin-1", merged.single().communityId)
        assertEquals("本地插件", merged.single().title)
        assertEquals(CommunityLocalSource.Community, merged.single().source)
    }

    @Test
    fun mineCanExcludeCommunityOnlyItems() {
        val merged = CommunityLocalProjection.merge(
            kind = CommunityItemKind.Skill,
            local = listOf(CommunityLocalItem(CommunityItemKind.Skill, "local", "本地", "")),
            community = listOf(manifest("remote", CommunityItemKind.Skill, "社区")),
            includeCommunityOnly = false,
        )

        assertEquals(listOf("local"), merged.map { it.id })
    }

    private fun manifest(id: String, kind: CommunityItemKind, title: String) = CommunityItemManifest(
        id = id,
        kind = kind.wireValue,
        title = title,
        summary = title,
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
