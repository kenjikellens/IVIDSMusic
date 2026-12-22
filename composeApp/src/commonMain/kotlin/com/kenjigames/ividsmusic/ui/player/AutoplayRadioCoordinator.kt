package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.RepeatMode
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal class AutoplayRadioCoordinator(
    private val scope: CoroutineScope,
    private val playerState: PlayerStateEditor,
    private val queueController: PlaybackQueueController,
    private val recommendationEngine: RecommendationEngine,
    private val discoveryRepository: MusicDiscoveryRepository?,
    private val preferencesRepository: PreferencesRepository,
    private val stabilityDelayMs: Long,
    private val refreshPrefetchWindow: (Boolean) -> Unit
) {
    private var generation = 0L
    private var autoplaySeedJob: Job? = null
    private var lastAutoplaySeededTrackId: String? = null

    fun cancel() {
        generation++
        autoplaySeedJob?.cancel()
        lastAutoplaySeededTrackId = null
    }

    /**
     * Toggles infinite recommendation radio autoplay when the active queue reaches its end.
     */
    fun toggleAutoplay() {
        val nextEnabled = !playerState.value.autoplayEnabled
        playerState.update { it.copy(autoplayEnabled = nextEnabled) }
        if (!nextEnabled) {
            cancel()
        } else {
            playerState.value.currentTrack?.let { maybeSeedAutoplayProactively(it) }
        }
        scope.launch {
            preferencesRepository.setAutoplayEnabled(nextEnabled)
        }
    }

    /**
     * Proactively seeds radio tracks into the queue while playback is running whenever `<= 1` track remains
     * with autoplay enabled and repeat off, then triggers immediate prefetching of the next radio track.
     */
    fun maybeSeedAutoplayProactively(activeTrack: Track) {
        if (!playerState.value.autoplayEnabled) return
        if (queueController.state.value.repeatMode != RepeatMode.OFF) return
        if (queueController.remainingCountAfterCurrent() > 1) return
        if (lastAutoplaySeededTrackId == activeTrack.id && autoplaySeedJob?.isActive == true) return

        lastAutoplaySeededTrackId = activeTrack.id
        autoplaySeedJob?.cancel()
        autoplaySeedJob = scope.launch {
            delay(stabilityDelayMs)
            if (!playerState.value.autoplayEnabled) return@launch
            if (queueController.state.value.repeatMode != RepeatMode.OFF) return@launch
            if (queueController.remainingCountAfterCurrent() > 1) return@launch

            val candidates = seedAutoplayTracks(seedTrack = activeTrack, maxCount = 6)
            if (candidates.isNotEmpty()) {
                candidates.forEach { queueController.addToQueue(it) }
                refreshPrefetchWindow(true)
            }
        }
    }

    /**
     * Collects related tracks and taste-profile fallback candidates, ranking and diversifying them via
     * [RecommendationEngine.rankAutoplayCandidates] while excluding active queue items and disliked tracks.
     */
    suspend fun seedAutoplayTracks(seedTrack: Track, maxCount: Int): List<Track> {
        val ticket = generation
        val initial = queueController.state.value
        if (initial.currentTrack?.id != seedTrack.id || !playerState.value.autoplayEnabled ||
            initial.repeatMode != RepeatMode.OFF
        ) return emptyList()
        val currentQueue = initial.queue
        val existingIds = currentQueue.map { it.id }.toSet()
        val existingMatchKeys = currentQueue.map {
            "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}"
        }.toSet()
        val related = (discoveryRepository?.getRelatedTracks(seedTrack.id, limit = 12) as? AppResult.Success)
            ?.data
            .orEmpty()
        currentCoroutineContext().ensureActive()
        val fallbackMix = if (related.size < maxCount) {
            (recommendationEngine.generateRecommendations(savedTrackIds = existingIds) as? AppResult.Success)
                ?.data
                ?.discoveryMix
                .orEmpty()
        } else {
            emptyList()
        }
        val ranked = recommendationEngine.rankAutoplayCandidates(
            seedTrack = seedTrack,
            rawRelated = related + fallbackMix,
            excludedIds = existingIds,
            excludedMatchKeys = existingMatchKeys,
            limit = maxCount
        )
        currentCoroutineContext().ensureActive()
        if (generation != ticket || !playerState.value.autoplayEnabled ||
            queueController.state.value != initial
        ) return emptyList()
        return ranked
    }
}
