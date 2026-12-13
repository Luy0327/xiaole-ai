package ai.xiaole.app.agent.terminal

import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.io.OutputStream
import java.util.UUID
import kotlin.math.min

internal data class OutputCursor(val generation: String, val offsetBytes: Long)

internal data class SessionOutputPage(
    val bytes: ByteArray,
    val next: OutputCursor,
    val lostBefore: Boolean,
    val processExited: Boolean,
)

internal class OutputWriteBudget(private val maxBytes: Long) {
    private var reservedBytes = 0L

    @Synchronized
    fun reserve(requestedBytes: Long): Long {
        val allowed = requestedBytes.coerceAtMost((maxBytes - reservedBytes).coerceAtLeast(0L))
        reservedBytes += allowed
        return allowed
    }
}

internal class SessionOutputJournal(
    outputDirectory: File? = null,
    private val previewLimitBytes: Int = DEFAULT_PREVIEW_LIMIT_BYTES,
    private val maxLogBytes: Long = DEFAULT_MAX_LOG_BYTES,
    private val sharedBudget: OutputWriteBudget? = null,
    private val openOutput: ((File) -> OutputStream)? = null,
) : Closeable {
    private val lock = Any()
    private val generation = UUID.randomUUID().toString()
    private val preview = ByteArray(previewLimitBytes)
    private var previewSize = 0
    private var totalBytes = 0L
    private var writtenBytes = 0L
    private var failureReason: String? = null
    private var closed = false
    private var output: OutputStream? = null
    val file: File?

    val totalBytesRead: Long
        get() = synchronized(lock) { totalBytes }

    val loggedBytes: Long
        get() = synchronized(lock) { writtenBytes }

    val retainedMemoryBytes: Int
        get() = synchronized(lock) { previewSize }

    val outputComplete: Boolean
        get() = synchronized(lock) { failureReason == null }

    val reasonCode: String?
        get() = synchronized(lock) { failureReason }

    init {
        require(previewLimitBytes >= 0)
        require(maxLogBytes >= 0)
        file = if (outputDirectory == null) {
            null
        } else {
            runCatching {
                if (!outputDirectory.exists() && !outputDirectory.mkdirs()) {
                    throw IOException("journal directory unavailable")
                }
                if (!outputDirectory.isDirectory) throw IOException("journal path is not a directory")
                File.createTempFile("session-output-", ".log", outputDirectory).also { created ->
                    output = openOutput?.invoke(created) ?: FileOutputStream(created)
                }
            }.onFailure {
                failureReason = "JOURNAL_OPEN_FAILED"
            }.getOrNull()
        }
    }

    fun append(bytes: ByteArray) = append(bytes, 0, bytes.size)

    fun append(bytes: ByteArray, offset: Int, length: Int) {
        require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
        if (length == 0) return
        synchronized(lock) {
            if (closed) {
                failureReason = failureReason ?: "JOURNAL_CLOSED"
                totalBytes += length
                return
            }
            totalBytes += length.toLong()
            val previewBytes = min(length, previewLimitBytes - previewSize)
            if (previewBytes > 0) {
                bytes.copyInto(preview, previewSize, offset, offset + previewBytes)
                previewSize += previewBytes
            }
            val writer = output
            if (writer == null) {
                if (totalBytes > previewSize && failureReason == null) {
                    failureReason = if (file == null) "OUTPUT_STORAGE_UNAVAILABLE" else "JOURNAL_WRITE_FAILED"
                }
                return
            }
            val remaining = (maxLogBytes - writtenBytes).coerceAtLeast(0)
            val requestedWriteBytes = min(length.toLong(), remaining)
            val writeBytes = (sharedBudget?.reserve(requestedWriteBytes) ?: requestedWriteBytes).toInt()
            try {
                if (writeBytes > 0) {
                    writer.write(bytes, offset, writeBytes)
                    writtenBytes += writeBytes
                }
                if (writeBytes < length) failureReason = failureReason ?: "OUTPUT_LIMIT"
            } catch (_: IOException) {
                failureReason = failureReason ?: "JOURNAL_WRITE_FAILED"
                runCatching { writer.close() }
                output = null
            }
        }
    }

    fun cursor(): OutputCursor = synchronized(lock) { OutputCursor(generation, totalBytes) }

    fun cursorAt(offsetBytes: Long): OutputCursor = OutputCursor(generation, offsetBytes)

    fun read(cursor: OutputCursor, maxBytes: Int, processExited: Boolean = false): SessionOutputPage {
        require(maxBytes > 0)
        synchronized(lock) {
            output?.let { runCatching { it.flush() } }
            val generationMatches = cursor.generation == generation
            val requestedOffset = if (generationMatches) cursor.offsetBytes else 0L
            val offset = requestedOffset.coerceAtLeast(0L)
            val lostBefore = !generationMatches || requestedOffset < 0 || offset > totalBytes
            val data = when {
                file != null && offset < writtenBytes -> readFileRange(file, offset, min(maxBytes.toLong(), writtenBytes - offset).toInt())
                offset < previewSize -> preview.copyOfRange(offset.toInt(), min(previewSize, offset.toInt() + maxBytes))
                else -> ByteArray(0)
            }
            val unavailableBefore = offset < totalBytes && data.isEmpty()
            val nextOffset = when {
                unavailableBefore -> totalBytes
                else -> offset + data.size
            }
            return SessionOutputPage(
                bytes = data,
                next = OutputCursor(generation, nextOffset),
                lostBefore = lostBefore || unavailableBefore,
                processExited = processExited,
            )
        }
    }

    fun previewBytes(): ByteArray = synchronized(lock) { preview.copyOf(previewSize) }

    fun text(): String = previewBytes().decodeToString()

    fun discardFile(): Boolean {
        close()
        return file?.let { runCatching { it.delete() }.getOrDefault(false) } ?: true
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { output?.flush() }
            runCatching { output?.close() }
            output = null
        }
    }

    private fun readFileRange(file: File, offset: Long, maxBytes: Int): ByteArray =
        runCatching {
            RandomAccessFile(file, "r").use { reader ->
                reader.seek(offset)
                ByteArray(min(maxBytes.toLong(), (reader.length() - offset).coerceAtLeast(0)).toInt()).also(reader::readFully)
            }
        }.getOrDefault(ByteArray(0))

    companion object {
        const val DEFAULT_PREVIEW_LIMIT_BYTES = 256 * 1024
        const val DEFAULT_MAX_LOG_BYTES = 64L * 1024 * 1024
    }
}

internal class SessionOutputCapture(
    marker: String,
    outputDirectory: File?,
    previewLimitBytes: Int = SessionOutputJournal.DEFAULT_PREVIEW_LIMIT_BYTES,
    maxLogBytes: Long = SessionOutputJournal.DEFAULT_MAX_LOG_BYTES,
) : Closeable {
    private val budget = OutputWriteBudget(maxLogBytes)
    val stdout = SessionOutputJournal(outputDirectory, previewLimitBytes, maxLogBytes, budget)
    val stderr = SessionOutputJournal(outputDirectory, previewLimitBytes, maxLogBytes, budget)
    private val statusDecoder = SessionStatusDecoder(marker, stdout::append)
    @Volatile
    var status: SessionStatusProtocol.Status? = null
        private set

    fun appendStdout(bytes: ByteArray, offset: Int, length: Int) {
        val decoded = statusDecoder.feed(bytes, offset, length)
        if (decoded != null) status = decoded
    }

    fun appendStderr(bytes: ByteArray, offset: Int, length: Int) {
        if (status == null) stderr.append(bytes, offset, length)
    }

    fun finish(): SessionStatusProtocol.Status? {
        status = status ?: statusDecoder.finish()
        return status
    }

    override fun close() {
        stdout.close()
        stderr.close()
    }
}
