package com.kenjigames.ividsmusic.di

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.StreamPrefetcher
import com.kenjigames.ividsmusic.domain.usecase.ResolveTrackStreamUseCase
import com.kenjigames.ividsmusic.platform.AppUpdateChecker
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.player.android.AndroidAudioPrefetcher
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Android Koin UI bindings providing [PlatformBridge], [AppUpdateChecker], and stream metadata prefetching.
 */
actual fun platformUiModule(): Module = module {
    single { PlatformBridge(context = androidContext()) }
    single { AppUpdateChecker(context = androidContext(), platformBridge = get(), json = get()) }
    single<StreamPrefetcher> {
        val resolveStream = get<ResolveTrackStreamUseCase>()
        val appContext = androidContext()
        object : StreamPrefetcher {
            /** Resolves upcoming track URLs and pre-buffers up to 3 MB into Media3's SimpleCache. */
            override suspend fun prefetch(track: Track, preferredQuality: AudioQuality) {
                val res = resolveStream(track, preferredQuality)
                val source = (res as? AppResult.Success)?.data
                if (source is StreamSource.RemoteUrl) {
                    AndroidAudioPrefetcher.prefetchToSimpleCache(
                        context = appContext,
                        mediaUri = source.url,
                        headers = source.headers,
                    )
                }
            }

            /** Resolves only the remote stream URL into the 30-minute TTL cache without buffering audio bytes. */
            override suspend fun prewarmUrl(track: Track, preferredQuality: AudioQuality) {
                resolveStream(track, preferredQuality)
            }
        }
    }
}
