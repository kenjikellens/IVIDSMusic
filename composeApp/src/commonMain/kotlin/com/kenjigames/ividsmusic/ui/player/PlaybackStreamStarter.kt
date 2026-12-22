package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.usecase.ResolveTrackStreamUseCase
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Resolves outside the engine lock so an obsolete network call cannot block a newer selection. */
internal class PlaybackStreamStarter(
    private val audioEngine: AudioEngine,
    private val resolveStream: ResolveTrackStreamUseCase
) {
    private val engineCommands = Mutex()

    suspend fun stop() = engineCommands.withLock {
        audioEngine.stop()
    }

    suspend fun start(track: Track, quality: AudioQuality): AppResult<Unit> {
        val source = resolveStream(track, quality)
        currentCoroutineContext().ensureActive()
        val first = when (source) {
            is AppResult.Failure -> return source
            is AppResult.Success -> play(source.data, track)
        }
        if (first is AppResult.Success) return first
        resolveStream.invalidate(track.id)
        val retry = resolveStream(track, quality)
        currentCoroutineContext().ensureActive()
        return if (retry is AppResult.Success) play(retry.data, track) else first
    }

    private suspend fun play(source: StreamSource, track: Track): AppResult<Unit> =
        engineCommands.withLock {
            currentCoroutineContext().ensureActive()
            audioEngine.play(source, track).also { currentCoroutineContext().ensureActive() }
        }
}
