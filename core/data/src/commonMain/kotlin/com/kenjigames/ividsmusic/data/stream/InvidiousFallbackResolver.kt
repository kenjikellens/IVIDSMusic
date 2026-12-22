package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.data.remote.dto.InvidiousAdaptiveFormatDto
import com.kenjigames.ividsmusic.data.remote.dto.InvidiousSearchVideoDto
import com.kenjigames.ividsmusic.data.remote.dto.InvidiousVideoDetailsDto
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.isSuccess
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

/**
 * Tier-4a [StreamTierResolver] racing public Invidious instances in parallel with a 3.5-second timeout.
 * Validates video IDs and outbound stream URLs against SSRF and enforces bounded JSON reads.
 */
class InvidiousFallbackResolver(
    private val httpClient: HttpClient,
    private val json: Json,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val instances: List<String> = DEFAULT_INSTANCES,
    private val raceTimeoutMs: Long = RACE_TIMEOUT_MS
) : StreamTierResolver {

    /** Searches and extracts an audio stream for [track] by racing configured Invidious instances in parallel. */
    override suspend fun resolveTrack(
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val knownVideoId = sanitizeSafeVideoId(track.videoId)
        if (knownVideoId != null) {
            return resolveVideoIdAcrossMirrors(knownVideoId, preferredQuality)
        }
        val searchQuery = buildYouTubeSearchQuery(track)
        if (searchQuery.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Track query cannot be blank"))
        }
        return raceMirrors { instance ->
            val videoId = searchVideoIdOnMirror(instance, searchQuery, track.durationSeconds)
                ?.let(::sanitizeSafeVideoId)
                ?: return@raceMirrors AppResult.Failure(
                    DomainError.StreamNotFound("No Invidious video match within tolerance on $instance")
                )
            fetchAudioStreamFromMirror(instance, videoId, preferredQuality)
        }
    }

    /** Extracts a playable stream directly for a YouTube URL or 11-character video ID across Invidious mirrors. */
    override suspend fun resolveDirectUrl(
        videoUrlOrId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val videoId = extractYouTubeVideoId(videoUrlOrId)
            ?: return AppResult.Failure(DomainError.Validation("Invalid YouTube video URL or ID: $videoUrlOrId"))
        return resolveVideoIdAcrossMirrors(videoId, preferredQuality)
    }

    private suspend fun resolveVideoIdAcrossMirrors(
        videoId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> = raceMirrors { instance ->
        fetchAudioStreamFromMirror(instance, videoId, preferredQuality)
    }

    private suspend fun raceMirrors(
        attempt: suspend (instance: String) -> AppResult<StreamSource.RemoteUrl>
    ): AppResult<StreamSource.RemoteUrl> {
        if (instances.isEmpty()) {
            return AppResult.Failure(DomainError.StreamNotFound("No Invidious instances configured"))
        }
        return coroutineScope {
            val channel = Channel<AppResult<StreamSource.RemoteUrl>>(capacity = instances.size)
            val jobs = instances.map { instance ->
                launch {
                    val result = try {
                        attempt(instance.trimEnd('/'))
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        AppResult.Failure(DomainError.Network(error.message ?: "Invidious error on $instance"))
                    }
                    channel.trySend(result)
                }
            }

            var lastFailure: DomainError = DomainError.StreamNotFound("Invidious race timed out after ${raceTimeoutMs}ms")
            val winner = withTimeoutOrNull(raceTimeoutMs) {
                repeat(instances.size) {
                    val outcome = channel.receive()
                    if (outcome is AppResult.Success) {
                        return@withTimeoutOrNull outcome
                    }
                    if (outcome is AppResult.Failure) {
                        lastFailure = outcome.error
                    }
                }
                null
            }

            jobs.forEach { it.cancel() }
            channel.close()
            winner ?: AppResult.Failure(lastFailure)
        }
    }

    private suspend fun searchVideoIdOnMirror(
        instance: String,
        query: String,
        expectedDurationSeconds: Int
    ): String? {
        val response = httpClient.get("$instance/api/v1/search") {
            parameter("q", query)
            parameter("type", "video")
        }
        if (!response.status.isSuccess()) return null
        val items = json.decodeFromString<List<InvidiousSearchVideoDto>>(readBoundedResponseText(response))
        val validCandidates = items.filter { sanitizeSafeVideoId(it.videoId) != null && it.lengthSeconds > 0 }
        if (validCandidates.isEmpty()) return items.firstOrNull { sanitizeSafeVideoId(it.videoId) != null }?.videoId

        return validCandidates.firstOrNull {
            isDurationWithinTolerance(it.lengthSeconds, expectedDurationSeconds)
        }?.videoId ?: validCandidates.firstOrNull()?.videoId
    }

    private suspend fun fetchAudioStreamFromMirror(
        instance: String,
        videoId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val safeVideoId = sanitizeSafeVideoId(videoId)
            ?: return AppResult.Failure(DomainError.Validation("Invalid YouTube video ID"))
        val response = httpClient.get("$instance/api/v1/videos/$safeVideoId")
        if (!response.status.isSuccess()) {
            return AppResult.Failure(
                DomainError.Network("Invidious HTTP ${response.status.value} from $instance", response.status.value)
            )
        }
        val details = json.decodeFromString<InvidiousVideoDetailsDto>(readBoundedResponseText(response))
        val selected = selectBestAdaptiveFormat(details.adaptiveFormats, preferredQuality)
            ?: return AppResult.Failure(DomainError.StreamNotFound("No audio stream in Invidious response on $instance"))

        val streamUrl = validateExternalStreamUrl(selected.url.orEmpty())
            ?: return AppResult.Failure(DomainError.StreamNotFound("Blocked unsafe stream URL from Invidious on $instance"))

        val parsedKbps = parseInvidiousBitrateKbps(selected.bitrate) ?: preferredQuality.kbps
        val mime = selected.type?.substringBefore(';')?.trim()?.ifEmpty { "audio/mp4" } ?: "audio/mp4"
        return AppResult.Success(
            StreamSource.RemoteUrl(
                url = streamUrl,
                mimeType = mime,
                videoId = safeVideoId,
                quality = AudioQuality.fromKbps(parsedKbps),
                resolvedAtMs = clockMs()
            )
        )
    }

    private fun selectBestAdaptiveFormat(
        formats: List<InvidiousAdaptiveFormatDto>,
        preferredQuality: AudioQuality
    ): InvidiousAdaptiveFormatDto? {
        val audioOnly = formats.filter { fmt ->
            !fmt.url.isNullOrBlank() && (fmt.type?.contains("audio/", ignoreCase = true) == true)
        }
        if (audioOnly.isEmpty()) return null

        val m4aPool = audioOnly.filter { fmt ->
            fmt.type?.contains("audio/mp4", ignoreCase = true) == true ||
                fmt.container.equals("m4a", ignoreCase = true)
        }
        val pool = m4aPool.ifEmpty { audioOnly }
        return pool.minByOrNull { fmt ->
            val kbps = parseInvidiousBitrateKbps(fmt.bitrate) ?: AudioQuality.Q128.kbps
            abs(kbps - preferredQuality.kbps)
        }
    }

    private fun parseInvidiousBitrateKbps(rawBitrate: String?): Int? {
        val numeric = rawBitrate?.toIntOrNull() ?: return null
        return if (numeric > 1_000) numeric / 1_000 else numeric
    }

    companion object {
        const val RACE_TIMEOUT_MS = 3_500L
        val DEFAULT_INSTANCES = listOf(
            "https://invidious.flokinet.to",
            "https://iv.melmac.space",
            "https://invidious.drgns.space",
            "https://invidious.perennialte.chs.org",
            "https://yt.artemislena.eu"
        )
    }
}
