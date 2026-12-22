package com.kenjigames.ividsmusic.ui

import kotlinx.coroutines.CompletableDeferred

/** Shared one-way transition from lightweight preview to a full detail page. */
abstract class MediaDetailViewModel<S>(initialState: S, deferFullDetails: Boolean) :
    BaseViewModel<S>(initialState) {
    private val fullDetailsRequested = CompletableDeferred<Unit>()

    init {
        if (!deferFullDetails) requestFullDetails()
    }

    fun requestFullDetails() {
        fullDetailsRequested.complete(Unit)
    }

    protected suspend fun awaitFullDetails() = fullDetailsRequested.await()
}
