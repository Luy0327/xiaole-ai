package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.AgentLogger
import ai.xiaole.app.core.safeLogType
import java.io.File
import java.io.IOException
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class VerifiedArtifact(
    val id: String,
    val version: String,
    val fileName: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    /** 镜像只改变传输路径；最终文件仍用清单固定的大小和 SHA-256 校验。 */
    val preferredUrls: List<String> = emptyList(),
    val fallbackUrls: List<String> = emptyList(),
)

internal class VerifiedArtifactDownloader(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val logger: AgentLogger = AndroidAgentLogger,
    private val availableSpaceBytes: (File) -> Long = { it.usableSpace },
    private val minimumStorageReserveBytes: Long = DEFAULT_STORAGE_RESERVE_BYTES,
) {
    init {
        require(minimumStorageReserveBytes >= 0)
    }

    fun discardPartial(target: File): Boolean = runCatching {
        ArtifactTransferRecordStore.delete(partialFile(target))
        true
    }.getOrDefault(false)

    suspend fun download(
        artifact: VerifiedArtifact,
        target: File,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Boolean {
        require(artifact.id.isNotBlank() && artifact.version.isNotBlank())
        require(artifact.sizeBytes > 0)
        require(artifact.sha256.matches(SHA256_PATTERN))
        val parent = target.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        if (verify(artifact, target)) return true

        val partial = partialFile(target)
        val candidates = (artifact.preferredUrls + artifact.url + artifact.fallbackUrls).distinct()
        for ((attemptIndex, url) in candidates.withIndex()) {
            coroutineContext.ensureActive()
            var record = ArtifactTransferRecordStore.read(partial)
            val canResume = record.isBoundTo(artifact, url) &&
                record?.validator != null &&
                partial.isFile && partial.length() in 1..artifact.sizeBytes
            if (!canResume) {
                ArtifactTransferRecordStore.delete(partial)
                record = null
            }
            val knownAvailableSpace = runCatching { availableSpaceBytes(parent) }.getOrDefault(0L)
            val bytesToDownload = (artifact.sizeBytes - if (canResume) partial.length() else 0L).coerceAtLeast(0L)
            val requiredSpace = if (Long.MAX_VALUE - bytesToDownload < minimumStorageReserveBytes) {
                Long.MAX_VALUE
            } else {
                bytesToDownload + minimumStorageReserveBytes
            }
            if (knownAvailableSpace > 0L && knownAvailableSpace < requiredSpace) return false

            var restartFromZero = true
            var restarted = false
            while (restartFromZero) {
                restartFromZero = false
                val offset = if (canResume && record?.url == url && partial.isFile) partial.length() else 0L
                if (offset == artifact.sizeBytes && verify(artifact, partial)) {
                    if (promote(partial, target)) return true
                    break
                }
                if (offset > artifact.sizeBytes) {
                    ArtifactTransferRecordStore.delete(partial)
                    record = null
                    continue
                }
                val result = downloadOnce(
                    artifact = artifact,
                    target = target,
                    partial = partial,
                    url = url,
                    offset = offset,
                    existingRecord = record,
                    attempt = attemptIndex + 1,
                    onProgress = onProgress,
                )
                when (result) {
                    DownloadAttempt.COMPLETE -> return true
                    DownloadAttempt.RESTART_FROM_ZERO -> {
                        ArtifactTransferRecordStore.delete(partial)
                        record = null
                        if (!restarted) {
                            restarted = true
                            restartFromZero = true
                        }
                    }
                    DownloadAttempt.FAILED -> {
                        record = ArtifactTransferRecordStore.read(partial)
                        break
                    }
                }
            }
            record = ArtifactTransferRecordStore.read(partial)
            if (record?.url != url) continue
        }
        return false
    }

    @OptIn(InternalCoroutinesApi::class)
    private suspend fun downloadOnce(
        artifact: VerifiedArtifact,
        target: File,
        partial: File,
        url: String,
        offset: Long,
        existingRecord: ArtifactTransferRecord?,
        attempt: Int,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): DownloadAttempt {
        val requestBuilder = Request.Builder().url(url).get()
        if (offset > 0) {
            val validator = existingRecord?.validator ?: return DownloadAttempt.RESTART_FROM_ZERO
            requestBuilder.header("Range", "bytes=$offset-")
            requestBuilder.header("If-Range", validator.value)
        }
        val request = requestBuilder.build()
        val callTimeoutMillis = callTimeoutMillis(artifact.sizeBytes)
        val call: Call = httpClient.newBuilder()
            .callTimeout(callTimeoutMillis, TimeUnit.MILLISECONDS)
            .build()
            .newCall(request)
        val cancellationRegistration = coroutineContext.job.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true,
        ) { cause ->
            if (cause is CancellationException) call.cancel()
        }

        try {
            coroutineContext.ensureActive()
            call.execute().use { response ->
                when (response.code) {
                    416 -> {
                        val unsatisfiedTotal = response.contentRangeTotal()
                        if (unsatisfiedTotal != null && unsatisfiedTotal != artifact.sizeBytes) {
                            return DownloadAttempt.RESTART_FROM_ZERO
                        }
                        if (offset == artifact.sizeBytes && unsatisfiedTotal == artifact.sizeBytes && verify(artifact, partial) && promote(partial, target)) {
                            ArtifactTransferRecordStore.metadataFile(partial).delete()
                            logger.info("Verified artifact action=download id=${artifact.id} attempt=$attempt outcome=resumed_verified bytes=$offset")
                            return DownloadAttempt.COMPLETE
                        }
                        return DownloadAttempt.RESTART_FROM_ZERO
                    }
                    200 -> {
                        val validator = response.validator()
                        ArtifactTransferRecordStore.write(partial, artifact.transferRecord(url, validator))
                        return transferBody(
                            artifact = artifact,
                            target = target,
                            partial = partial,
                            response = response,
                            offset = 0,
                            append = false,
                            validator = validator,
                            attempt = attempt,
                            onProgress = onProgress,
                        )
                    }
                    206 -> {
                        val range = response.contentRange() ?: return DownloadAttempt.RESTART_FROM_ZERO
                        if (range.total != artifact.sizeBytes || range.start != offset || range.end < range.start) {
                            return DownloadAttempt.RESTART_FROM_ZERO
                        }
                        val expectedRangeLength = range.end - range.start + 1
                        val declaredLength = response.body.contentLength()
                        if (declaredLength >= 0 && declaredLength != expectedRangeLength) {
                            return DownloadAttempt.RESTART_FROM_ZERO
                        }
                        val previousValidator = existingRecord?.validator
                        val returnedValidator = response.validator()
                        if (previousValidator == null ||
                            (returnedValidator != null && returnedValidator != previousValidator)
                        ) {
                            return DownloadAttempt.RESTART_FROM_ZERO
                        }
                        ArtifactTransferRecordStore.write(
                            partial,
                            artifact.transferRecord(url, returnedValidator ?: previousValidator),
                        )
                        return transferBody(
                            artifact = artifact,
                            target = target,
                            partial = partial,
                            response = response,
                            offset = offset,
                            append = offset > 0,
                            validator = returnedValidator ?: previousValidator,
                            attempt = attempt,
                            onProgress = onProgress,
                        )
                    }
                    else -> {
                        logger.warn(
                            "Verified artifact action=download id=${artifact.id} attempt=$attempt " +
                                "outcome=failed httpCode=${response.code}",
                        )
                        return DownloadAttempt.FAILED
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            call.cancel()
            throw cancellation
        } catch (throwable: Throwable) {
            coroutineContext.ensureActive()
            logger.warn(
                "Verified artifact action=download id=${artifact.id} attempt=$attempt outcome=failed " +
                    "errorType=${throwable.safeLogType()}",
            )
            return DownloadAttempt.FAILED
        } finally {
            cancellationRegistration.dispose()
            if (coroutineContext.job.isCancelled) call.cancel()
        }
    }

    private suspend fun transferBody(
        artifact: VerifiedArtifact,
        target: File,
        partial: File,
        response: Response,
        offset: Long,
        append: Boolean,
        validator: ArtifactValidator?,
        attempt: Int,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): DownloadAttempt {
        val body = response.body
        val declaredLength = body.contentLength()
        val remainingExpected = artifact.sizeBytes - offset
        if (declaredLength > remainingExpected) return DownloadAttempt.RESTART_FROM_ZERO
        if (remainingExpected > 0 && declaredLength == 0L) return DownloadAttempt.FAILED
        var totalBytes = offset
        var lastReported = offset
        val digest = MessageDigest.getInstance("SHA-256")
        if (append) {
            partial.inputStream().buffered().use { existing ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    coroutineContext.ensureActive()
                    val count = existing.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
        }
        val output = try {
            (if (append) FileOutputStream(partial, true) else partial.outputStream()).buffered()
        } catch (throwable: Throwable) {
            logger.warn("Verified artifact action=download id=${artifact.id} attempt=$attempt outcome=failed errorType=${throwable.safeLogType()}")
            return DownloadAttempt.FAILED
        }

        var tooLarge = false
        var complete = false
        try {
            output.use { sink ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (totalBytes > artifact.sizeBytes - count) {
                            tooLarge = true
                            break
                        }
                        digest.update(buffer, 0, count)
                        sink.write(buffer, 0, count)
                        totalBytes += count
                        if (totalBytes - lastReported >= PROGRESS_INTERVAL_BYTES) {
                            lastReported = totalBytes
                            onProgress(totalBytes, artifact.sizeBytes)
                        }
                    }
                }
            }
            complete = totalBytes == artifact.sizeBytes
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            coroutineContext.ensureActive()
            logger.warn("Verified artifact action=download id=${artifact.id} attempt=$attempt outcome=failed errorType=${throwable.safeLogType()}")
        }
        if (tooLarge) return DownloadAttempt.RESTART_FROM_ZERO
        if (!complete) {
            return DownloadAttempt.FAILED
        }
        if (digest.digest().toHexString() != artifact.sha256) {
            logger.warn("Verified artifact action=download id=${artifact.id} attempt=$attempt outcome=rejected reason=sha256")
            ArtifactTransferRecordStore.delete(partial)
            return DownloadAttempt.FAILED
        }
        if (!promote(partial, target)) return DownloadAttempt.FAILED
        ArtifactTransferRecordStore.metadataFile(partial).delete()
        logger.info("Verified artifact action=download id=${artifact.id} attempt=$attempt outcome=succeeded bytes=$totalBytes")
        return DownloadAttempt.COMPLETE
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

    private fun promote(partial: File, target: File): Boolean = runCatching {
        try {
            java.nio.file.Files.move(
                partial.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(partial.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
        true
    }.getOrDefault(false)

    private fun VerifiedArtifact.transferRecord(url: String, validator: ArtifactValidator?) = ArtifactTransferRecord(
        artifactId = id,
        version = version,
        url = url,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        validator = validator,
    )

    private fun ArtifactTransferRecord?.isBoundTo(artifact: VerifiedArtifact, url: String): Boolean =
        this?.artifactId == artifact.id && this.version == artifact.version && this.url == url &&
            this.sizeBytes == artifact.sizeBytes && this.sha256.equals(artifact.sha256, ignoreCase = true)

    private fun Response.validator(): ArtifactValidator? {
        val etag = header("ETag")?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_VALIDATOR_CHARS && !it.startsWith("W/", ignoreCase = true) }
        if (etag != null) return ArtifactValidator(ArtifactValidatorType.ETAG, etag)
        val modified = header("Last-Modified")?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_VALIDATOR_CHARS }
        return modified?.let { ArtifactValidator(ArtifactValidatorType.LAST_MODIFIED, it) }
    }

    private fun Response.contentRangeTotal(): Long? {
        val match = UNSATISFIED_RANGE_PATTERN.matchEntire(header("Content-Range")?.trim().orEmpty()) ?: return null
        return match.groupValues[1].toLongOrNull()
    }

    private fun Response.contentRange(): ContentRange? {
        val match = CONTENT_RANGE_PATTERN.matchEntire(header("Content-Range")?.trim().orEmpty()) ?: return null
        return runCatching {
            ContentRange(match.groupValues[1].toLong(), match.groupValues[2].toLong(), match.groupValues[3].toLong())
        }.getOrNull()
    }

    private fun partialFile(target: File): File = File(target.parentFile, target.name + ".part")

    private fun callTimeoutMillis(sizeBytes: Long): Long {
        val estimatedTransferMillis = sizeBytes / MIN_EXPECTED_BYTES_PER_SECOND * MILLIS_PER_SECOND + CALL_TIMEOUT_OVERHEAD_MILLIS
        return estimatedTransferMillis.coerceIn(MIN_CALL_TIMEOUT_MILLIS, MAX_CALL_TIMEOUT_MILLIS)
    }

    private data class ContentRange(val start: Long, val end: Long, val total: Long)

    private enum class DownloadAttempt {
        COMPLETE,
        RESTART_FROM_ZERO,
        FAILED,
    }

    companion object {
        private const val PROGRESS_INTERVAL_BYTES = 256L * 1024L
        private const val MAX_VALIDATOR_CHARS = 512
        private const val DEFAULT_STORAGE_RESERVE_BYTES = 16L * 1024 * 1024
        private const val MIN_EXPECTED_BYTES_PER_SECOND = 64L * 1024L
        private const val MILLIS_PER_SECOND = 1_000L
        private const val CALL_TIMEOUT_OVERHEAD_MILLIS = 120_000L
        private const val MIN_CALL_TIMEOUT_MILLIS = 10L * 60 * 1000
        private const val MAX_CALL_TIMEOUT_MILLIS = 90L * 60 * 1000
        private val CONTENT_RANGE_PATTERN = Regex("bytes (\\d+)-(\\d+)/(\\d+)")
        private val UNSATISFIED_RANGE_PATTERN = Regex("bytes \\*/(\\d+)")
        private val SHA256_PATTERN = Regex("[0-9a-fA-F]{64}")

        fun defaultHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(MAX_CALL_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                .build()
    }
}

private fun ByteArray.toHexString(): String =
    joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
