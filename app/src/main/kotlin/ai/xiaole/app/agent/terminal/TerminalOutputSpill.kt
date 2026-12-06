package ai.xiaole.app.agent.terminal

import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * 命令输出超过模型可见预算时，把完整输出落到宿主缓存文件，结果里只给路径。
 *
 * 日志固定在 Android 侧，Linux 命令同样用 `environment="android"` 读取；写入失败只是少一个出口，
 * 不影响命令本身的退出码与截断标记。
 */
internal object TerminalOutputSpill {
    const val MAX_BYTES = 4 * 1024 * 1024
    private val sequence = AtomicLong()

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
