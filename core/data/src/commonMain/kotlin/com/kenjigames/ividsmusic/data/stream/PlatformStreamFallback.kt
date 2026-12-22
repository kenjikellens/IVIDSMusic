package com.kenjigames.ividsmusic.data.stream

import io.ktor.client.request.get

/**
 * Platform-specific final fallback resolver used after NewPipe and Invidious fail (desktop `yt-dlp.exe`, Android Piped).
 */
interface PlatformStreamFallback : StreamTierResolver
