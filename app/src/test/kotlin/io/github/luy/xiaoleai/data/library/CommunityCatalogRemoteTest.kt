package io.github.luy.xiaoleai.data.library

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityCatalogRemoteTest {
    @Test
    fun downloadsAndVerifiesAnArtifactWithoutForwardingGitHubCredentials() = runBlocking {
        val payload = "community package".toByteArray()
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("ok")
                .body(payload.toResponseBody())
                .build()
        }.build()
        val artifact = CommunityArtifact(
            url = "https://github.com/owner/community/releases/download/v1/item.zip",
            size = payload.size.toLong(),
            sha256 = sha256Hex(payload),
            mediaType = "application/zip",
        )
        val remote = CommunityCatalogRemote(
            http = GitHubHttp(client),
            repository = CommunityRepositoryRef(owner = "owner", name = "community"),
        )

        val result = remote.fetchArtifact(artifact, token = "secret-token")

        assertArrayEquals(payload, result)
        assertNull(requests.single().header("Authorization"))
    }

    @Test
    fun rejectsArtifactWhenHashDoesNotMatch() = runBlocking {
        val payload = "unexpected".toByteArray()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("ok")
                .body(payload.toResponseBody())
                .build()
        }.build()
        val artifact = CommunityArtifact(
            url = "https://github.com/owner/community/releases/download/v1/item.zip",
            size = payload.size.toLong(),
            sha256 = "a".repeat(64),
            mediaType = "application/zip",
        )
        val remote = CommunityCatalogRemote(
            http = GitHubHttp(client),
            repository = CommunityRepositoryRef(owner = "owner", name = "community"),
        )

        val failure = runCatching { remote.fetchArtifact(artifact, token = null) }.exceptionOrNull()

        assertTrue(failure is CommunityArtifactException)
        assertEquals(CommunityArtifactFailure.HashMismatch, (failure as CommunityArtifactException).code)
    }

    @Test
    fun rejectsArtifactThatExceedsTheDownloadBudgetBeforeRequestingIt() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("ok")
                .body("unused".toResponseBody())
                .build()
        }.build()
        val artifact = CommunityArtifact(
            url = "https://github.com/owner/community/releases/download/v1/item.zip",
            size = 100,
            sha256 = "a".repeat(64),
            mediaType = "application/zip",
        )
        val remote = CommunityCatalogRemote(
            http = GitHubHttp(client),
            repository = CommunityRepositoryRef(owner = "owner", name = "community"),
        )

        val failure = runCatching {
            remote.fetchArtifact(artifact, token = null, maxBytes = 10)
        }.exceptionOrNull()

        assertTrue(failure is CommunityArtifactException)
        assertEquals(CommunityArtifactFailure.TooLarge, (failure as CommunityArtifactException).code)
    }

    @Test
    fun fetchesIndexFromConfiguredRepositoryAndParsesPinnedItems() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("ok")
                .body(indexJson().toResponseBody())
                .build()
        }.build()

        val remote = CommunityCatalogRemote(
            http = GitHubHttp(client),
            repository = CommunityRepositoryRef(owner = "owner", name = "community"),
        )

        val index = remote.fetchIndex(token = null)

        assertEquals("owner/community", index.repository)
        assertEquals("deadbeef", index.commit)
        assertEquals("sample-item", index.items.single().id)
        assertEquals(
            "/repos/owner/community/contents/catalog/index.json",
            requests.single().url.encodedPath,
        )
        assertEquals("main", requests.single().url.queryParameter("ref"))
    }

    @Test
    fun rejectsAnIndexThatDoesNotUseTheCommunitySchema() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("ok")
                .body(indexJson().replace(CommunityCatalogIndex.SCHEMA, "old.schema").toResponseBody())
                .build()
        }.build()
        val remote = CommunityCatalogRemote(
            http = GitHubHttp(client),
            repository = CommunityRepositoryRef(owner = "owner", name = "community"),
        )

        val failure = runCatching { remote.fetchIndex(token = null) }.exceptionOrNull()

        assertTrue(failure is CommunityCatalogFormatException)
        assertTrue(
            (failure as CommunityCatalogFormatException).issues.any {
                it.code == CommunityCatalogIssueCode.SCHEMA_MISMATCH
            },
        )
    }

    private fun indexJson(): String =
        """
        {
          "schema": "${CommunityCatalogIndex.SCHEMA}",
          "generated_at": "2026-12-24T00:00:00Z",
          "repository": "owner/community",
          "commit": "deadbeef",
          "items": [
            {
              "schema": "${CommunityItemManifest.SCHEMA}",
              "id": "sample-item",
              "kind": "skill",
              "title": "Sample item",
              "summary": "A sample community item",
              "version": "1.0.0",
              "author": {"name": "作者"},
              "license": "MIT",
              "artifacts": [{
                "url": "https://github.com/owner/community/releases/download/v1/item.zip",
                "size": 1,
                "sha256": "${"a".repeat(64)}",
                "media_type": "application/zip"
              }],
              "source": {"repository": "owner/community", "commit": "deadbeef"}
            }
          ]
        }
        """.trimIndent()
}
