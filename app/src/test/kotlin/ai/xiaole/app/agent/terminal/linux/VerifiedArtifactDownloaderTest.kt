package ai.xiaole.app.agent.terminal.linux

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VerifiedArtifactDownloaderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun resumesWithExactRangeAndMatchingValidator() = runBlocking {
        val requests = mutableListOf<Request>()
        val responseIndex = intArrayOf(0)
        val client = client(requests) { request ->
            when (responseIndex[0]++) {
                0 -> response(request, 200, "abc".bytes(), mapOf("ETag" to "\"v1\""))
                else -> response(
                    request,
                    206,
                    "def".bytes(),
                    mapOf("ETag" to "\"v1\"", "Content-Range" to "bytes 3-5/6"),
                )
            }
        }
        val artifact = artifact("abcdef")
        val target = File(temporary.root, "artifact.zip")
        val downloader = VerifiedArtifactDownloader(client, NoopLogger)

        assertFalse(downloader.download(artifact, target))
        assertTrue(File(target.path + ".part").isFile)
        assertTrue(downloader.download(artifact, target))

        assertEquals("abcdef", target.readText())
        assertEquals(null, File(target.path + ".part").takeIf(File::exists))
        assertEquals(null, requests[0].header("Range"))
        assertEquals("bytes=3-", requests[1].header("Range"))
        assertEquals("\"v1\"", requests[1].header("If-Range"))
    }

    @Test
    fun rangeMismatchIsNotPromotedAndPartialRemainsBoundForRetry() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = client(requests) { request ->
            when (request.header("Range")) {
                null -> response(request, 200, "abc".bytes(), mapOf("ETag" to "\"v1\""))
                else -> response(
                    request,
                    206,
                    "def".bytes(),
                    mapOf("ETag" to "\"v1\"", "Content-Range" to "bytes 2-4/6"),
                )
            }
        }
        val target = File(temporary.root, "bad-range.bin")
        val downloader = VerifiedArtifactDownloader(client, NoopLogger)

        assertFalse(downloader.download(artifact("abcdef"), target))
        assertFalse(target.exists())
        assertTrue(File(target.path + ".part").isFile)
        assertTrue(ArtifactTransferRecordStore.read(File(target.path + ".part")) != null)
    }

    @Test
    fun changedValidatorRejectsPartialThenRestartsWithoutRange() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = client(requests) { request ->
            when {
                request.header("Range") == null && requests.size == 1 ->
                    response(request, 200, "abc".bytes(), mapOf("ETag" to "\"old\""))
                request.header("Range") != null ->
                    response(request, 206, "def".bytes(), mapOf("ETag" to "\"new\"", "Content-Range" to "bytes 3-5/6"))
                else -> response(request, 200, "abcdef".bytes(), mapOf("ETag" to "\"new\""))
            }
        }
        val target = File(temporary.root, "etag.bin")
        val downloader = VerifiedArtifactDownloader(client, NoopLogger)
        val artifact = artifact("abcdef")

        assertFalse(downloader.download(artifact, target))
        assertTrue(downloader.download(artifact, target))

        assertEquals("abcdef", target.readText())
        assertEquals("bytes=3-", requests[1].header("Range"))
        assertEquals(null, requests[2].header("Range"))
    }

    @Test
    fun serverReturning200ToRangeRestartsFromTheBodyStart() = runBlocking {
        val requests = mutableListOf<Request>()
        val responseIndex = intArrayOf(0)
        val client = client(requests) { request ->
            when (responseIndex[0]++) {
                0 -> response(request, 200, "abc".bytes(), mapOf("ETag" to "\"v1\""))
                else -> response(request, 200, "abcdef".bytes(), mapOf("ETag" to "\"v1\""))
            }
        }
        val target = File(temporary.root, "reset.bin")
        val downloader = VerifiedArtifactDownloader(client, NoopLogger)
        val artifact = artifact("abcdef")

        assertFalse(downloader.download(artifact, target))
        assertTrue(downloader.download(artifact, target))
        assertEquals("abcdef", target.readText())
        assertEquals("bytes=3-", requests[1].header("Range"))
    }

    @Test
    fun completeVerifiedPartialIsPromotedWithoutRequest() = runBlocking {
        val artifact = artifact("abcdef")
        val target = File(temporary.root, "already-complete.bin")
        val partial = File(target.path + ".part").apply { writeText("abcdef") }
        ArtifactTransferRecordStore.write(
            partialFile = partial,
            record = ArtifactTransferRecord(
                artifactId = artifact.id,
                version = artifact.version,
                url = artifact.url,
                sizeBytes = artifact.sizeBytes,
                sha256 = artifact.sha256,
                validator = ArtifactValidator(ArtifactValidatorType.ETAG, "\"v1\""),
            ),
        )
        val requests = mutableListOf<Request>()
        val client = client(requests) { request ->
            response(request, 416, ByteArray(0), mapOf("Content-Range" to "bytes */99"))
        }

        assertTrue(VerifiedArtifactDownloader(client, NoopLogger).download(artifact, target))
        assertEquals("abcdef", target.readText())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun incompletePartialOn416IsDiscardedAndRedownloaded() = runBlocking {
        val artifact = artifact("abcdef")
        val target = File(temporary.root, "incomplete-416.bin")
        val partial = File(target.path + ".part").apply { writeText("abc") }
        ArtifactTransferRecordStore.write(
            partial,
            ArtifactTransferRecord(artifact.id, artifact.version, artifact.url, artifact.sizeBytes, artifact.sha256,
                ArtifactValidator(ArtifactValidatorType.ETAG, "\"v1\"")),
        )
        val requests = mutableListOf<Request>()
        val client = client(requests) { request ->
            if (request.header("Range") != null) {
                response(request, 416, ByteArray(0), mapOf("Content-Range" to "bytes */99"))
            } else {
                response(request, 200, "abcdef".bytes(), mapOf("ETag" to "\"v1\""))
            }
        }

        assertTrue(VerifiedArtifactDownloader(client, NoopLogger).download(artifact, target))
        assertEquals("abcdef", target.readText())
        assertEquals("bytes=3-", requests[0].header("Range"))
        assertEquals(null, requests[1].header("Range"))
    }

    @Test
    fun fullLengthCorruptPartialOn416RestartsAndRequiresHashMatch() = runBlocking {
        val artifact = artifact("abcdef")
        val target = File(temporary.root, "corrupt-416.bin")
        val partial = File(target.path + ".part").apply { writeText("abcdeg") }
        ArtifactTransferRecordStore.write(
            partial,
            ArtifactTransferRecord(artifact.id, artifact.version, artifact.url, artifact.sizeBytes, artifact.sha256,
                ArtifactValidator(ArtifactValidatorType.ETAG, "\"v1\"")),
        )
        val requests = mutableListOf<Request>()
        val client = client(requests) { request ->
            if (request.header("Range") != null) {
                response(request, 416, ByteArray(0), mapOf("Content-Range" to "bytes */6"))
            } else {
                response(request, 200, "abcdef".bytes(), mapOf("ETag" to "\"v1\""))
            }
        }

        assertTrue(VerifiedArtifactDownloader(client, NoopLogger).download(artifact, target))
        assertEquals("abcdef", target.readText())
        assertEquals("bytes=6-", requests.first().header("Range"))
        assertEquals(null, requests.last().header("Range"))
    }

    @Test
    fun mirrorSwitchDoesNotReusePartialFromAnotherUrl() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = client(requests) { request ->
            if (request.url.host == "mirror.invalid") {
                response(request, 200, "abc".bytes(), mapOf("ETag" to "\"mirror\""))
            } else {
                response(request, 200, "abcdef".bytes(), mapOf("ETag" to "\"official\""))
            }
        }
        val artifact = artifact("abcdef").copy(preferredUrls = listOf("https://mirror.invalid/file"))
        val target = File(temporary.root, "mirror.bin")

        assertTrue(VerifiedArtifactDownloader(client, NoopLogger).download(artifact, target))
        assertEquals(listOf(null, null), requests.map { it.header("Range") })
        assertEquals("abcdef", target.readText())
    }

    @Test
    fun cancellingDownloadCancelsTheActiveOkHttpCallAndKeepsBoundPartial() = runBlocking {
        val client = OkHttpClient.Builder().readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS).build()
        val target = File(temporary.root, "cancel.bin")
        val server = StreamingArtifactServer().start()
        val expected = "a".repeat(512 * 1024)
        val partialBytes = 256 * 1024
        val artifact = artifact(expected).copy(url = server.url)
        val downloader = VerifiedArtifactDownloader(client, NoopLogger)
        val progressReached = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.IO) {
            downloader.download(artifact, target) { downloaded, _ ->
                if (downloaded >= partialBytes) progressReached.complete(Unit)
            }
        }

        try {
            assertTrue(server.awaitRequest())
            server.sendHeadersAndPartial("a".repeat(partialBytes), etag = "\"v1\"", totalBytes = expected.length)
            withTimeout(10_000) { progressReached.await() }
            job.cancel()
            withTimeout(10_000) { job.join() }

            assertFalse(job.isActive)
            assertFalse(target.exists())
            assertEquals(partialBytes.toLong(), File(target.path + ".part").length())
            assertTrue(ArtifactTransferRecordStore.read(File(target.path + ".part")) != null)
            assertTrue(server.awaitConnectionClosed())
            assertTrue(server.connectionClosed)
        } finally {
            server.close()
        }
    }

    @Test
    fun insufficientKnownSpaceAvoidsNetworkAndRetainsBoundPartial() = runBlocking {
        val artifact = artifact("abcdef")
        val target = File(temporary.root, "space.bin")
        val partial = File(target.path + ".part").apply { writeText("abc") }
        ArtifactTransferRecordStore.write(
            partial,
            ArtifactTransferRecord(
                artifact.id,
                artifact.version,
                artifact.url,
                artifact.sizeBytes,
                artifact.sha256,
                ArtifactValidator(ArtifactValidatorType.ETAG, "\"v1\""),
            ),
        )
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            response(chain.request(), 200, "abcdef".bytes())
        }.build()
        val downloader = VerifiedArtifactDownloader(
            httpClient = client,
            logger = NoopLogger,
            availableSpaceBytes = { 10 },
            minimumStorageReserveBytes = 8,
        )

        assertFalse(downloader.download(artifact, target))
        assertEquals(0, requests)
        assertEquals("abc", partial.readText())
        assertTrue(ArtifactTransferRecordStore.read(partial) != null)
        assertFalse(target.exists())
    }

    @Test
    fun discardPartialDeletesOnlyTheRequestedTransferFiles() {
        val artifact = artifact("abcdef")
        val firstTarget = File(temporary.root, "first.bin")
        val secondTarget = File(temporary.root, "second.bin")
        val firstPartial = File(firstTarget.path + ".part").apply { writeText("abc") }
        val secondPartial = File(secondTarget.path + ".part").apply { writeText("def") }
        ArtifactTransferRecordStore.write(firstPartial, ArtifactTransferRecord(artifact.id, artifact.version, artifact.url, artifact.sizeBytes, artifact.sha256, null))
        ArtifactTransferRecordStore.write(secondPartial, ArtifactTransferRecord(artifact.id, artifact.version, artifact.url, artifact.sizeBytes, artifact.sha256, null))

        assertTrue(VerifiedArtifactDownloader(OkHttpClient(), NoopLogger).discardPartial(firstTarget))
        assertFalse(firstPartial.exists())
        assertFalse(ArtifactTransferRecordStore.metadataFile(firstPartial).exists())
        assertTrue(secondPartial.isFile)
        assertTrue(ArtifactTransferRecordStore.metadataFile(secondPartial).isFile)
    }

    private object NoopLogger : ai.xiaole.app.core.AgentLogger {
        override fun debug(message: () -> String) = Unit
        override fun info(message: String) = Unit
        override fun warn(message: String) = Unit
        override fun error(message: String, throwable: Throwable?) = Unit
    }

    private fun artifact(content: String) = VerifiedArtifact(
        id = "fixture",
        version = "1",
        fileName = "fixture.bin",
        url = "https://origin.invalid/file",
        sha256 = content.bytes().sha256(),
        sizeBytes = content.toByteArray().size.toLong(),
    )

    private fun client(requests: MutableList<Request>, responder: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            synchronized(requests) { requests += request }
            responder(request)
        }).build()

    private fun response(request: Request, code: Int, bytes: ByteArray, headers: Map<String, String> = emptyMap()): Response {
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Range response")
            .body(bytes.toResponseBody())
        headers.forEach { (name, value) -> builder.header(name, value) }
        return builder.build()
    }

    private fun String.bytes(): ByteArray = toByteArray(Charsets.UTF_8)

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(this)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private class StreamingArtifactServer : AutoCloseable {
        private val socket = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        private val requestArrived = java.util.concurrent.CountDownLatch(1)
        private val bodyStarted = java.util.concurrent.CountDownLatch(1)
        private val connectionClosedLatch = java.util.concurrent.CountDownLatch(1)
        @Volatile
        private var client: java.net.Socket? = null
        @Volatile
        var connectionClosed: Boolean = false
            private set
        val url: String get() = "http://127.0.0.1:${socket.localPort}/artifact"
        private val worker = Thread {
            runCatching {
                socket.accept().use { accepted ->
                    client = accepted
                    val requestReader = accepted.getInputStream().bufferedReader()
                    while (true) {
                        val line = requestReader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    requestArrived.countDown()
                    connectionClosed = runCatching { accepted.getInputStream().read() < 0 }.getOrDefault(true)
                    connectionClosedLatch.countDown()
                }
            }
        }.apply { isDaemon = true }
        fun start(): StreamingArtifactServer {
            worker.start()
            return this
        }

        fun awaitRequest(): Boolean = requestArrived.await(5, java.util.concurrent.TimeUnit.SECONDS)

        fun sendHeadersAndPartial(bytes: String, etag: String, totalBytes: Int) {
            val stream = requireNotNull(client).getOutputStream()
            val header = "HTTP/1.1 200 OK\r\nContent-Length: $totalBytes\r\nETag: $etag\r\nConnection: keep-alive\r\n\r\n"
            stream.write(header.toByteArray())
            stream.write(bytes.toByteArray())
            stream.flush()
            bodyStarted.countDown()
        }

        fun awaitBodyStarted(): Boolean = bodyStarted.await(5, java.util.concurrent.TimeUnit.SECONDS)

        fun awaitConnectionClosed(): Boolean = connectionClosedLatch.await(5, java.util.concurrent.TimeUnit.SECONDS)

        override fun close() {
            runCatching { client?.close() }
            runCatching { socket.close() }
            worker.join(1000)
        }
    }
}
