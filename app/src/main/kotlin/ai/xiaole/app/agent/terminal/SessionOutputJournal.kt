package ai.xiaole.app.agent.terminal

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Per-stream preview. The two streams share a command's disk quota. */
internal class SessionOutputJournal(private val dir: File?, private val budget: OutputBudget = OutputBudget()) : AutoCloseable {
    private val head = ByteArrayOutputStream()
    private var stream: OutputStream? = null
    private var file: File? = null
    var total = 0L
        private set
    var failure: String? = null
        private set

    fun append(bytes: ByteArray, offset: Int, length: Int) {
        total += length
        val preview = minOf(length, 256 * 1024 - head.size())
        head.write(bytes, offset, preview)
        if (preview == length || failure != null) return
        if (dir == null) { failure = "LOG_UNAVAILABLE"; return }
        try {
            if (stream == null) {
                dir.mkdirs()
                val temp = File.createTempFile("exec-", ".log", dir)
                file = temp
                stream = temp.outputStream().buffered()
                head.writeTo(stream)
            }
            val n = minOf(length - preview, budget.remaining)
            stream!!.write(bytes, offset + preview, n)
            budget.remaining -= n
            if (n < length - preview) failure = "LOG_LIMIT"
        } catch (_: IOException) { failure = "LOG_IO" }
    }

    fun preview() = head.toString("UTF-8")

    override fun close() {
        try { stream?.close() } catch (_: IOException) { failure = "LOG_IO" }
        stream = null
    }

    fun publish(stderr: SessionOutputJournal): String? {
        if (dir == null) return null
        var result = file
        try {
            dir.mkdirs()
            if (result == null) {
                result = File.createTempFile("exec-", ".log", dir)
                result.outputStream().use { head.writeTo(it) }
            }
            if (stderr.total > 0) result.outputStreamForAppend().use { out ->
                out.write("\n[stderr]\n".encodeToByteArray())
                stderr.file?.inputStream()?.use { it.copyTo(out) } ?: stderr.head.writeTo(out)
            }
            return result.absolutePath
        } catch (_: IOException) {
            failure = "LOG_IO"
            result?.delete()
            return null
        } finally { stderr.file?.delete() }
    }

    private fun File.outputStreamForAppend() = java.io.FileOutputStream(this, true)
}

internal class OutputBudget(var remaining: Int = 64 * 1024 * 1024 - 2 * 256 * 1024 - 10)

/** A marker on each pipe orders stderr relative to completion, even if its reader is slower. */
internal class SessionCapture(marker: String, dir: File?) {
    private val budget = OutputBudget()
    private val out = SessionOutputJournal(dir, budget)
    private val err = SessionOutputJournal(dir, budget)
    private val stdout = SessionStatusDecoder(marker, out::append)
    private val stderr = SessionStatusDecoder(marker, err::append)
    val done = java.util.concurrent.CountDownLatch(2)
    private var closed = false

    @Synchronized fun feed(error: Boolean, bytes: ByteArray, count: Int) {
        if (closed) return
        val decoder = if (error) stderr else stdout
        if (decoder.status != null) return
        decoder.feed(bytes, count)
        if (decoder.status != null) done.countDown()
    }

    data class Result(val status: SessionStatusProtocol.Status?, val stdout: String, val stderr: String,
                      val path: String?, val failure: String?, val bytes: Long)

    @Synchronized fun finish(displayLimit: Int): Result {
        closed = true
        val status = stdout.finish()
        stderr.finish()
        out.close()
        err.close()
        val text = out.preview()
        val error = err.preview()
        val spill = text.length + error.length + (if (error.isEmpty()) 0 else 10) > displayLimit
        val path = if (spill) out.publish(err) else null
        val failure = out.failure ?: err.failure ?: if (spill && path == null) "LOG_UNAVAILABLE" else null
        return Result(status, text.trimEnd(), error.trimEnd(), path, failure, out.total + err.total)
    }
}
