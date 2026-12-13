package ai.xiaole.app.agent.terminal

import java.io.ByteArrayOutputStream

/** Hold only a possible protocol trailer. Forward long lines without waiting for a newline. */
internal class SessionStatusDecoder(
    private val marker: String,
    private val emit: (ByteArray, Int, Int) -> Unit,
) {
    private val prefix = "\n$marker:".encodeToByteArray()
    private val pending = ByteArrayOutputStream()
    var status: SessionStatusProtocol.Status? = null
        private set

    fun feed(bytes: ByteArray, count: Int) {
        var i = 0
        while (i < count && status == null) {
            if (pending.size() == 0) {
                val start = i
                while (i < count && bytes[i] != prefix[0]) i++
                if (i > start) emit(bytes, start, i - start)
                if (i == count) return
                pending.write(bytes[i++].toInt())
                continue
            }
            val size = pending.size()
            val next = bytes[i]
            if (size >= prefix.size && next == prefix[0]) {
                status = SessionStatusProtocol.parseStatusLine(pending.toString("UTF-8").drop(1), marker)
                pending.reset()
                return
            }
            if (size >= 32768 || (size < prefix.size && next != prefix[size])) {
                flush()
            } else pending.write(bytes[i++].toInt())
        }
    }

    private fun flush() {
        if (pending.size() > 0) emit(pending.toByteArray(), 0, pending.size())
        pending.reset()
    }

    fun finish(): SessionStatusProtocol.Status? {
        flush()
        return status
    }
}
