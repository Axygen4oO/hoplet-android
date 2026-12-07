package com.wdtt.client

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TunnelNetworkMonitor(
    context: Context,
    private val updateNotification: (String) -> Unit,
    private val pauseTunnel: () -> Unit,
    private val resumeTunnel: (String, String?, Long) -> Unit,
    private val restartTransport: (String, String?, Long) -> Unit,
    private val stopTunnel: () -> Unit,
) {
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
    private val settings = SettingsStore(context.applicationContext)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val networks = mutableMapOf<Network, ObservedNetwork>()
    private val state = UnderlyingNetworkState()
    private var defaultNetwork: Network? = null
    private var pendingPath: UnderlyingPath? = null
    private var evaluation: Job? = null
    private var started = false

    val isTunnelPaused: Boolean get() = state.paused

    private val underlyingCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (started) networks.putIfAbsent(network, ObservedNetwork())
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            networks[network]?.capabilities = capabilities
            scheduleEvaluation()
        }

        override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
            networks[network]?.properties = properties
            scheduleEvaluation()
        }

        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            networks[network]?.blocked = blocked
            scheduleEvaluation()
        }

        override fun onLost(network: Network) {
            networks.remove(network)
            scheduleEvaluation()
        }
    }

    private val defaultCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            defaultNetwork = network
            scheduleEvaluation()
        }

        override fun onLost(network: Network) {
            if (defaultNetwork == network) defaultNetwork = null
            scheduleEvaluation()
        }
    }

    fun start() {
        if (started) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        connectivityManager.registerNetworkCallback(request, underlyingCallback, handler)
        started = true
        runCatching { connectivityManager.registerDefaultNetworkCallback(defaultCallback, handler) }
            .onFailure { Log.w(TAG, "Не удалось отследить сеть по умолчанию", it) }
    }

    fun onTunnelStarted() {
        handler.post { scheduleEvaluation(force = true) }
    }

    fun stop() {
        if (!started) return
        started = false
        scope.cancel()
        networks.clear()
        connectivityManager.unregisterNetworkCallback(underlyingCallback)
        runCatching { connectivityManager.unregisterNetworkCallback(defaultCallback) }
    }

    private fun scheduleEvaluation(force: Boolean = false) {
        if (!started) return
        val next = selectUnderlyingPath(
            networks.mapNotNull { (network, observed) -> observed.candidate(network.networkHandle) },
            defaultNetwork?.networkHandle,
            state.current,
        )
        if (!force && evaluation?.isActive == true && pendingPath == next) return

        evaluation?.cancel()
        pendingPath = next
        if (!force && state.current == next) return
        evaluation = scope.launch {
            if (TunnelManager.enabled.value) delay(NETWORK_SETTLE_MS)
            applyNetwork(next)
        }
    }

    private suspend fun applyNetwork(next: UnderlyingPath?) {
        val previousLabel = state.current?.transport?.label
        val nextLabel = next?.transport?.label
        val details = if (previousLabel != null && previousLabel != nextLabel) {
            "$previousLabel → $nextLabel"
        } else {
            nextLabel
        }
        val stopOnWifi = next?.transport == UnderlyingTransport.WIFI && settings.stopOnWifi.first()
        when (state.apply(next, TunnelManager.enabled.value, stopOnWifi)) {
            UnderlyingNetworkState.Action.NONE -> Unit
            UnderlyingNetworkState.Action.PAUSE -> {
                Log.i(TAG, "Сеть потеряна, приостанавливаем туннель")
                pauseTunnel()
                updateNotification("Ожидание сети для TUN...")
            }
            UnderlyingNetworkState.Action.RESUME -> {
                Log.i(TAG, "Сеть вернулась, возобновляем туннель ($details)")
                updateNotification("Автовосстановление TUN...")
                resumeTunnel("сеть вернулась после обрыва", details, 0L)
            }
            UnderlyingNetworkState.Action.RESTART -> {
                Log.i(TAG, "Изменилась сеть туннеля ($details)")
                updateNotification("Автовосстановление TUN...")
                restartTransport("изменилась активная сеть", details, 0L)
            }
            UnderlyingNetworkState.Action.STOP_ON_WIFI -> {
                Log.i(TAG, "Подключились к Wi-Fi, отключаем туннель по настройке")
                stopTunnel()
            }
        }
    }

    private class ObservedNetwork {
        var capabilities: NetworkCapabilities? = null
        var properties: LinkProperties? = null
        var blocked: Boolean = false

        fun candidate(networkId: Long): UnderlyingCandidate? {
            val caps = capabilities ?: return null
            val link = properties ?: return null
            if (blocked || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
            ) return null
            val routes = link.routes.filter { it.isDefaultRoute }
            if (routes.isEmpty() || link.linkAddresses.isEmpty()) return null
            val transport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> UnderlyingTransport.ETHERNET
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> UnderlyingTransport.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> UnderlyingTransport.CELLULAR
                else -> UnderlyingTransport.OTHER
            }
            val fingerprint = listOf(link.interfaceName.orEmpty()) +
                link.linkAddresses.map { it.toString() }.sorted() +
                routes.map { it.toString() }.sorted() +
                link.dnsServers.mapNotNull { it.hostAddress }
            return UnderlyingCandidate(
                UnderlyingPath(networkId, transport, fingerprint),
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            )
        }
    }

    private companion object {
        const val TAG = "TunnelNetworkMonitor"
        const val NETWORK_SETTLE_MS = 1_500L
    }
}
