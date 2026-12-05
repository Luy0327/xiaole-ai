package ai.xiaole.app.agent.rootworker

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.topjohnwu.superuser.ipc.RootService

/**
 * libsu 适配器：**唯一**允许触碰 libsu 内部/隐藏 API 的类（修正案 §0/§1 边界）。
 *
 * - 引导与 Binder 交付走 libsu `RootService` 公共 API（daemon 模式）；
 * - daemon 复用即重连通道：`RootService.bind` 会接上既有 daemon，App 重启后的重挂经由此路径；
 * - 信任链装配：签名锚按 `(uid, packageName)` 钉扎（[RootWorkerSignerAnchor]）；
 * - **WP3 证伪检查点**：任一列明的内部假设被证伪 ⇒ 停止该路径，重开设计修正案 Alternative D
 *   或钉死 libsu 版本停止升级，重新过设计评审后才继续（证据表入 `docs/XIAOLE_ARCHITECTURE.md`）。
 */
internal class RootWorkerBootstrap(
    private val context: Context,
    private val signerAnchor: RootWorkerSignerAnchor,
) {
    sealed interface ConnectionOutcome {
        data class Connected(val binder: IBinder) : ConnectionOutcome
        data class Failed(val reasonCode: String) : ConnectionOutcome
    }

    private var connection: ServiceConnection? = null

    /** 启动/复用 daemon 并取得 worker Binder（修正案 §1"升级与陈旧 daemon"）。 */
    fun startAndConnect(onOutcome: (ConnectionOutcome) -> Unit) {
        val intent = Intent().apply {
            component = ComponentName(context, RootWorkerRootService::class.java)
            addCategory(RootService.CATEGORY_DAEMON_MODE)
        }
        val serviceConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (service == null) {
                    onOutcome(ConnectionOutcome.Failed(RootWorkerReasonCodes.WORKER_UNAVAILABLE))
                    return
                }
                onOutcome(ConnectionOutcome.Connected(service))
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                // daemon 崩溃/死亡：由客户端 DeathRecipient 分类，不在此重放
            }
        }
        connection = serviceConnection
        runCatching {
            RootService.bind(intent, serviceConnection)
        }.onFailure {
            onOutcome(ConnectionOutcome.Failed(RootWorkerReasonCodes.WORKER_BOOTSTRAP_FAILED))
        }
    }

    /** 首次接触/刷新签名锚（信任链环 4）。 */
    fun pinSignerAnchor(uid: Int, packageName: String): RootWorkerIdentityResult =
        signerAnchor.refreshAnchor(uid, packageName)

    fun close() {
        connection?.let { runCatching { RootService.unbind(it) } }
        connection = null
    }
}
