package io.github.luy.xiaoleai.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 应用级网络可达性来源：首页和需要网络的页面共用同一份状态。 */
internal object NetworkStatusRepository {
    private val mutableIsOnline = MutableStateFlow<Boolean?>(null)
    val isOnline: StateFlow<Boolean?> = mutableIsOnline.asStateFlow()

    private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var current: Network? = null

            override fun onAvailable(network: Network) {
                current = network
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (network == current) {
                    mutableIsOnline.value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                }
            }

            override fun onLost(network: Network) {
                if (network != current) return
                current = null
                mutableIsOnline.value = false
            }
        }
        runCatching {
            manager.registerDefaultNetworkCallback(callback)
            initialized = true
            val active = manager.activeNetwork
            val validated = if (active == null) false else manager.getNetworkCapabilities(active)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            mutableIsOnline.compareAndSet(null, validated)
        }
    }
}
