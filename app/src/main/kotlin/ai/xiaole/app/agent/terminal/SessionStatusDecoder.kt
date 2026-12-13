package ai.xiaole.app.agent.terminal

import java.io.ByteArrayOutputStream

internal class SessionStatusDecoder(
    private val marker: String,
    private val onOutput: (ByteArray) -> Unit,
) {
    private val markerPrefix = "\n$marker:".encodeToByteArray()
    private val prefixBuffer = ByteArray(markerPrefix.size)
    private var prefixSize = 0
    private val statusSuffix = ByteArrayOutputStream()
    private var readingStatus = false
    private var finished = false
    private var parsedStatus: SessionStatusProtocol.Status? = null

    @Synchronized
    fun feed(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): SessionStatusProtocol.Status? {
        require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
        check(!finished)
        val output = ByteArrayOutputStream()
        val end = offset + length
        var index = offset
        while (index < end) {
            val value = bytes[index].toInt() and 0xff
            if (parsedStatus != null) {
                output.write(value)
                index++
                continue
            }
            if (readingStatus) {
                if (value == '\n'.code) {
                    val candidate = "$marker:${statusSuffix.toByteArray().decodeToString()}"
                    val parsed = SessionStatusProtocol.parseStatusLine(candidate, marker)
                    if (parsed != null) {
                        parsedStatus = parsed
                        readingStatus = false
                        statusSuffix.reset()
                    } else {
                        output.write(markerPrefix)
                        output.write(statusSuffix.toByteArray())
                        output.write(value)
                        resetCandidate()
                    }
                } else {
                    statusSuffix.write(value)
                    if (statusSuffix.size() > MAX_STATUS_SUFFIX_BYTES) {
                        output.write(markerPrefix)
                        output.write(statusSuffix.toByteArray())
                        resetCandidate()
                    }
                }
                index++
                continue
            }
            prefixBuffer[prefixSize++] = value.toByte()
            while (!matchesPrefix()) {
                output.write(prefixBuffer[0].toInt() and 0xff)
                shiftPrefix()
            }
            if (prefixSize == markerPrefix.size) {
                prefixSize = 0
                readingStatus = true
                statusSuffix.reset()
            }
            index++
        }
        if (output.size() > 0) onOutput(output.toByteArray())
        return parsedStatus
    }

    @Synchronized
    fun finish(): SessionStatusProtocol.Status? {
        if (finished) return parsedStatus
        finished = true
        if (parsedStatus == null) {
            val pending = ByteArrayOutputStream()
            if (readingStatus) {
                pending.write(markerPrefix)
                pending.write(statusSuffix.toByteArray())
            } else if (prefixSize > 0) {
                pending.write(prefixBuffer, 0, prefixSize)
            }
            if (pending.size() > 0) onOutput(pending.toByteArray())
        }
        return parsedStatus
    }

    private fun matchesPrefix(): Boolean {
        if (prefixSize > markerPrefix.size) return false
        for (index in 0 until prefixSize) {
            if (prefixBuffer[index] != markerPrefix[index]) return false
        }
        return true
    }

    private fun shiftPrefix() {
        System.arraycopy(prefixBuffer, 1, prefixBuffer, 0, prefixSize - 1)
        prefixSize--
    }

    private fun resetCandidate() {
        prefixSize = 0
        readingStatus = false
        statusSuffix.reset()
    }

    companion object {
        private const val MAX_STATUS_SUFFIX_BYTES = 16 * 1024
    }
}
