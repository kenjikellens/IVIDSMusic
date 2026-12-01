package com.kenjigames.ividsmusic.di

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.StreamPrefetcher
import com.kenjigames.ividsmusic.domain.usecase.ResolveTrackStreamUseCase
import com.kenjigames.ividsmusic.platform.AppUpdateChecker
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.player.desktop.DesktopAudioPrefetcher
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Windows Desktop Koin UI bindings providing Swing directory selection, update checks, and MP3 next-track prefetching.
 */
actual fun platformUiModule(): Module = module {
    single { PlatformBridge() }
    single { AppUpdateChecker(platformBridge = get(), json = get()) }
    single<StreamPrefetcher> {
        val resolveStream = get<ResolveTrackStreamUseCase>()
        object : StreamPrefetcher {
            /** Resolves upcoming track URLs and warms the local JavaFX `.mp3` transcode cache when not already on disk. */
            override suspend fun prefetch(track: Track, preferredQuality: AudioQuality) {
                val res = resolveStream(track, preferredQuality)
                val source = (res as? AppResult.Success)?.data
                if (source is StreamSource.RemoteUrl) {
                    val hint = source.videoId?.takeIf { it.isNotBlank() }
                        ?: track.videoId?.takeIf { it.isNotBlank() }
                        ?: track.id
                    if (!DesktopAudioPrefetcher.isCachedOnDisk(source.url, hint)) {
                        DesktopAudioPrefetcher.prefetchToMp3Cache(source.url, source.headers, hint)
                    }
                }
            }

            /** Resolves only the remote stream URL into the 30-minute TTL cache without transcoding audio. */
            override suspend fun prewarmUrl(track: Track, preferredQuality: AudioQuality) {
                resolveStream(track, preferredQuality)
            }
        }
    }
}
