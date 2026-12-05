package ai.xiaole.app.agent.rootworker

import java.io.InputStream
import java.io.OutputStream

/**
 * `java.lang.Process` 形状的 worker 会话包装（终端迁移的类型适配层）：
 * 既有调用方持有 `Process` 并使用 `outputStream`/`inputStream`/`waitFor`/`destroyForcibly`，
 * 本类把它们一一对接 [RootWorkerSessionHandle]（worker 侧会话通道），调用方零改动。
 */
internal class RootWorkerSessionProcess(
    private val handle: RootWorkerSessionHandle,
) : Process() {

    override fun getOutputStream(): OutputStream = handle.outputStream

    override fun getInputStream(): InputStream = handle.inputStream

    override fun getErrorStream(): InputStream = InputStream.nullInputStream()

    override fun waitFor(): Int = handle.waitFor(Long.MAX_VALUE) ?: -1

    override fun waitFor(timeout: Long, unit: java.util.concurrent.TimeUnit): Boolean {
        val exit = handle.waitFor(unit.toMillis(timeout))
        return exit != null
    }

    override fun exitValue(): Int = handle.exitCode() ?: throw IllegalThreadStateException("not exited")

    override fun destroy() {
        handle.close()
    }

    override fun destroyForcibly(): Process {
        handle.close()
        return this
    }

    override fun isAlive(): Boolean = handle.exitCode() == null

    override fun pid(): Long = handle.pid()
}
