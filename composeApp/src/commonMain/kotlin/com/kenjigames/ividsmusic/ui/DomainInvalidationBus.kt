package com.kenjigames.ividsmusic.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

enum class DomainInvalidation { DISCOVERY, SCORES }

/** New screens read fresh data on startup, so only active subscribers need these events. */
class DomainInvalidationBus {
    private val events = MutableSharedFlow<DomainInvalidation>()

    suspend fun publish(event: DomainInvalidation) = events.emit(event)

    fun observe(scope: CoroutineScope, handle: (DomainInvalidation) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { events.collect { handle(it) } }
    }
}
