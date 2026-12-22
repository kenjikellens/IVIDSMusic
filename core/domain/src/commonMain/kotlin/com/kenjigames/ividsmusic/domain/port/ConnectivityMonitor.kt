package com.kenjigames.ividsmusic.domain.port

import kotlinx.coroutines.flow.StateFlow

/**
 * Observes device network reachability without polling loops so offline-first library switching reacts promptly.
 */
interface ConnectivityMonitor {
    /** Emits `true` when internet access appears available, or `false` when offline. */
    val isOnline: StateFlow<Boolean>

    /** Actively probes connectivity and updates [isOnline], returning the current state. */
    suspend fun recheck(): Boolean
}
