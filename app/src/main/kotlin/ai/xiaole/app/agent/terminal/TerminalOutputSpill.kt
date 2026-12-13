package ai.xiaole.app.agent.terminal

import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Command output that exceeds the model-visible budget is kept in a host-side cache file.
 * Linux commands read it with `environment="android"`.
 */
internal object TerminalOutputSpill {
    const val MAX_BYTES = 4 * 1024 * 1024
    private val sequence = AtomicLong()

    fun reference(journal: SessionOutputJournal): String? =
        journal.file?.takeIf { it.isFile }?.absolutePath

    fun write(dir: File?, stdout: String, stderr: String): String? {
        if (dir == null) return null
        return runCatching {
            dir.mkdirs()
            if (!dir.isDirectory) return null
            val text = if (stderr.isBlank()) stdout else "$stdout\n[stderr]\n$stderr"
            val bytes = text.toByteArray(Charsets.UTF_8)
            val file = File(dir, "exec-${System.currentTimeMillis()}-${sequence.incrementAndGet()}.log")
            if (bytes.size <= MAX_BYTES) {
                file.writeBytes(bytes)
            } else {
                var end = MAX_BYTES
                val floor = (MAX_BYTES - 4_096).coerceAtLeast(0)
                while (end > floor && bytes[end - 1] != '\n'.code.toByte()) end--
                if (end <= floor) end = MAX_BYTES
                file.writeBytes(bytes.copyOf(end))
                file.appendText("\n...[output truncated at $end bytes]\n")
            }
            file.absolutePath
        }.getOrNull()
    }
}
