package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.AgentLogger
import ai.xiaole.app.core.safeLogType
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class VerifiedArtifact(
    val id: String,
    val version: String,
    val fileName: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    /** 在官方地址前尝试的镜像；镜像只改变传输路径，完整大小和摘要校验仍以制品清单为准。 */
    val preferredUrls: List<String> = emptyList(),
    val fallbackUrls: List<String> = emptyList(),
)

internal class VerifiedArtifactDownloader(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val logger: AgentLogger = AndroidAgentLogger,
) {
    suspend fun download(
        artifact: VerifiedArtifact,
        target: File,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Boolean {
        target.parentFile?.mkdirs()
        if (verify(artifact, target)) return true
        val transfer = ArtifactTransferRecord(target, artifact)
        val candidates = (artifact.preferredUrls + artifact.url + artifact.fallbackUrls).distinct()
        for (url in candidates) {
            coroutineContext.ensureActive()
            try {
                if (transfer.part.length() == artifact.sizeBytes && verify(artifact, transfer.part)) return transfer.publish()
                val validator = transfer.validator(url)
                val result = request(artifact, transfer, url, validator, onProgress)
                if (result == Transfer.RESTART && validator != null) {
                    transfer.discard()
                    if (request(artifact, transfer, url, null, onProgress) != Transfer.COMPLETE) continue
                } else if (result != Transfer.COMPLETE) continue
                coroutineContext.ensureActive()
                if (verify(artifact, transfer.part)) return transfer.publish()
                transfer.discard()
                logger.warn("Artifact digest mismatch: ${artifact.id}")
            } catch (e: CancellationException) { throw e }
            catch (e: java.io.IOException) {
                coroutineContext.ensureActive()
                logger.warn("Artifact ${artifact.id} transfer failed: ${e.safeLogType()}")
            }
        }
        return false
    }

    private enum class Transfer { COMPLETE, RESTART, INCOMPLETE }

    private suspend fun request(
        artifact: VerifiedArtifact, transfer: ArtifactTransferRecord, url: String, validator: String?,
        onProgress: suspend (Long, Long) -> Unit,
    ): Transfer = kotlinx.coroutines.coroutineScope {
        val start = if (validator == null) 0L else transfer.part.length()
        val builder = Request.Builder().url(url).header("Accept-Encoding", "identity")
        if (validator != null) builder.header("Range", "bytes=$start-").header("If-Range", validator)
        val call = httpClient.newCall(builder.build())
        val seconds = (artifact.sizeBytes / 65536 + 120).coerceIn(600L, 10800L)
        call.timeout().timeout(seconds, TimeUnit.SECONDS)
        val cancellation = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            try { kotlinx.coroutines.awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { response ->
                val tag = response.header("ETag")?.takeIf { it.startsWith('"') && it.endsWith('"') }
                    ?: response.header("Last-Modified")?.takeIf { it.isNotBlank() }
                val append = response.code == 206
                when (response.code) {
                    416 -> return@use Transfer.RESTART
                    206 -> {
                        val range = "bytes $start-${artifact.sizeBytes - 1}/${artifact.sizeBytes}"
                        if (validator == null || tag != validator || response.header("Content-Range") != range) return@use Transfer.RESTART
                    }
                    200 -> transfer.discard()
                    else -> return@use Transfer.INCOMPLETE
                }
                var offset = if (append) start else 0L
                val remaining = artifact.sizeBytes - offset
                if (response.body.contentLength() > remaining || transfer.part.parentFile!!.usableSpace < remaining) return@use Transfer.INCOMPLETE
                if (tag != null) transfer.record(url, tag)
                var reported = offset
                java.io.FileOutputStream(transfer.part, append).buffered().use write@{ output ->
                    val input = response.body.byteStream()
                    val buffer = ByteArray(65536)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count > artifact.sizeBytes - offset) return@write Transfer.RESTART
                        output.write(buffer, 0, count)
                        offset += count
                        if (offset - reported >= PROGRESS_INTERVAL_BYTES || offset == artifact.sizeBytes) {
                            onProgress(offset, artifact.sizeBytes)
                            reported = offset
                        }
                    }
                    if (offset == artifact.sizeBytes) Transfer.COMPLETE else Transfer.INCOMPLETE
                }
            }
        } finally { cancellation.cancel() }
    }

    fun verify(artifact: VerifiedArtifact, file: File): Boolean {
        if (!file.isFile || file.length() != artifact.sizeBytes) return false
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            digest.digest().toHexString() == artifact.sha256
        }.getOrDefault(false)
    }

    companion object {
        private const val PROGRESS_INTERVAL_BYTES = 256L * 1024L

        fun defaultHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(10, TimeUnit.MINUTES)
                .build()
    }
}

private fun ByteArray.toHexString(): String =
    joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
