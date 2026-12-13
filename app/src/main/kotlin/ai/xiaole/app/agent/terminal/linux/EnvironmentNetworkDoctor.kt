package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.terminalEnvironment
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request

internal object EnvironmentNetworkDoctor {
    private val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).followRedirects(false).build()

    suspend fun diagnose(store: EnvironmentCapabilityStore): String = withContext(Dispatchers.IO) {
        val url = "https://deb.debian.org/debian/"
        val endpoint = if (store.distribution.wireName == "debian") url else "https://dl-cdn.alpinelinux.org/alpine/"
        val app = try {
            val call = client.newCall(Request.Builder().url(endpoint).head().build())
            val cancel = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { call.cancel() }
            }
            try { call.execute().use { "HTTP ${it.code}" } } finally { cancel.cancel() }
        } catch (_: java.net.UnknownHostException) { "DNS" }
        catch (_: javax.net.ssl.SSLException) { "TLS" }
        catch (_: java.io.InterruptedIOException) { "TIMEOUT" }
        catch (_: SecurityException) { "PERMISSION" }
        catch (_: java.io.IOException) { "CONNECTION" }
        ensureActive()
        val guest = InstallerShellRunner.run("curl --max-time 9 -s -o /dev/null -I -w '%{http_code}' $endpoint", 10,
            store.distribution.terminalEnvironment, store.root.absolutePath)
        val status = when (guest.exitCode) {
            0 -> "HTTP ${guest.output.takeLast(3)}"
            6 -> "DNS"
            28, -2 -> "TIMEOUT"
            35, 60 -> "TLS"
            127 -> "CURL_MISSING"
            else -> "EXIT_${guest.exitCode}"
        }
        "${java.net.URI(endpoint).host} · Android $app · Linux curl $status"
    }
}
