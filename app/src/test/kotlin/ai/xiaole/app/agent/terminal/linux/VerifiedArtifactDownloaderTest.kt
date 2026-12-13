package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.core.AgentLogger
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VerifiedArtifactDownloaderTest {
    @get:Rule val folder = TemporaryFolder()
    private val artifact = VerifiedArtifact("fixture", "1", "fixture.zip", "https://source.invalid/file",
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", 3)
    private val requests = mutableListOf<Request>()

    private fun download(target: File, code: Int, range: String = "bytes 2-2/3", tag: String = "one",
                         source: String = artifact.url, content: String = "abc"): Boolean = runBlocking {
        val transfer = ArtifactTransferRecord(target, artifact)
        transfer.part.writeText("ab")
        transfer.record(source, "\"one\"")
        requests.clear()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val resume = request.header("Range") != null
            Response.Builder().protocol(Protocol.HTTP_1_1).request(request).message("fixture")
                .header("ETag", "\"$tag\"").header("Content-Range", range)
                .code(if (resume) code else 200)
                .body((if (resume && code == 206) "c" else content).toResponseBody()).build()
        }.build()
        VerifiedArtifactDownloader(client, SilentLogger).download(artifact, target)
    }

    @Test fun invalidPartialResponsesRestartWithoutRange() {
        for ((code, range, tag) in listOf(Triple(416, "bytes */3", "one"), Triple(206, "bytes 2-2/4", "one"),
            Triple(206, "bytes 1-2/3", "one"), Triple(206, "bytes 2-2/3", "two"))) {
            val target = File(folder.newFolder(), "out")
            assertTrue(download(target, code, range, tag))
            assertEquals(listOf("bytes=2-", null), requests.map { it.header("Range") })
            assertEquals("abc", target.readText())
        }
    }

    @Test fun fullResponseReplacesPartialAndMirrorDoesNotReuseValidator() {
        val first = File(folder.root, "first")
        assertTrue(download(first, 200))
        assertEquals("abc", first.readText())
        assertEquals("bytes=2-", requests.single().header("Range"))
        assertTrue(download(File(folder.root, "other"), 200, source = "https://mirror.invalid/file"))
        assertNull(requests.single().header("If-Range"))
        assertNull(requests.single().header("Range"))
    }

    @Test fun wrongDigestNeverReplacesDestination() {
        val target = folder.newFile().apply { writeText("old") }
        assertFalse(download(target, 200, content = "bad"))
        assertEquals("old", target.readText())
    }

    private object SilentLogger : AgentLogger {
        override fun debug(message: () -> String) = Unit
        override fun info(message: String) = Unit
        override fun warn(message: String) = Unit
        override fun error(message: String, throwable: Throwable?) = Unit
    }
}
