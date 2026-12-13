package com.kenjigames.ividsmusic.data.remote

import com.kenjigames.ividsmusic.domain.port.ConnectivityMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Desktop JVM implementation of [ConnectivityMonitor] probing external TCP reachability on demand
 * without background polling loops.
 */
class JvmConnectivityMonitor : ConnectivityMonitor {
    private val _isOnline = MutableStateFlow(true)

    /** Reactive online status flag updated on startup and explicit [recheck] calls. */
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    /**
     * Probes TCP reachability to reliable public endpoints (`1.1.1.1:443` / `api.deezer.com:443`) on [Dispatchers.IO].
     */
    override suspend fun recheck(): Boolean = withContext(Dispatchers.IO) {
        val reachable = probeHost("1.1.1.1", 443) || probeHost("api.deezer.com", 443)
        _isOnline.value = reachable
        reachable
    }

    /** Attempts a bounded TCP handshake against [host] and [port]. */
    private fun probeHost(host: String, port: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 1_500)
            true
        }
    }.getOrDefault(false)
}
