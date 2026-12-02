package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

@Serializable
private data class PipedSearchResponseDto(
    val items: List<PipedSearchItemDto> = emptyList()
)

@Serializable
private data class PipedSearchItemDto(
    val url: String? = null,
    val type: String? = null,
    val duration: Int = 0
)

@Serializable
private data class PipedStreamsResponseDto(
    val audioStreams: List<PipedAudioStreamDto> = emptyList()
)

@Serializable
private data class PipedAudioStreamDto(
    val url: String? = null,
    val mimeType: String? = null,
    val bitrate: Int = 0
)

/**
 * Android Tier-4b [PlatformStreamFallback] racing public Piped API mirrors in parallel when
 * both NewPipeExtractor and Invidious fail to yield a stream without requiring any CLI tools.
 */
class AndroidStreamFallback(
    private val httpClient: HttpClient,
    private val json: Json,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val instances: List<String> = DEFAULT_PIPED_INSTANCES,
    private val raceTimeoutMs: Long = RACE_TIMEOUT_MS
) : PlatformStreamFallback {

    /**
     * Searches and extracts a playable audio stream for [track] across public Piped API mirrors.
     */
    override suspend fun resolveTrack(
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val knownVideoId = track.videoId?.let(::extractYouTubeVideoId)
        if (knownVideoId != null) {
            return resolveVideoIdAcrossMirrors(knownVideoId, preferredQuality)
        }
        val query = buildYouTubeSearchQuery(track)
        if (query.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Track query cannot be blank"))
        }
        return raceMirrors { instance ->
            val videoId = searchVideoIdOnPiped(instance, query, track.durationSeconds)
                ?: return@raceMirrors AppResult.Failure(
                    DomainError.StreamNotFound("No Piped match on $instance")
                )
            fetchAudioStreamFromPiped(instance, videoId, preferredQuality)
        }
    }

    /**
     * Extracts an audio stream directly for [videoUrlOrId] across public Piped API mirrors.
     */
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
        fetchAudioStreamFromPiped(instance, videoId, preferredQuality)
    }

    private suspend fun raceMirrors(
        attempt: suspend (instance: String) -> AppResult<StreamSource.RemoteUrl>
    ): AppResult<StreamSource.RemoteUrl> {
        if (instances.isEmpty()) {
            return AppResult.Failure(DomainError.StreamNotFound("No Piped instances configured"))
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
                        AppResult.Failure(DomainError.Network(error.message ?: "Piped error on $instance"))
                    }
                    channel.trySend(result)
                }
            }

            var lastFailure: DomainError = DomainError.StreamNotFound("Piped race timed out after ${raceTimeoutMs}ms")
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

    private suspend fun searchVideoIdOnPiped(
        instance: String,
        query: String,
        expectedDurationSeconds: Int
    ): String? {
        val response = httpClient.get("$instance/search") {
            parameter("q", query)
            parameter("filter", "music_songs")
        }
        if (!response.status.isSuccess()) return null
        val payload = json.decodeFromString<PipedSearchResponseDto>(readBoundedResponseText(response))
        val ids = payload.items.mapNotNull { item ->
            val vid = extractYouTubeVideoId(item.url.orEmpty()) ?: return@mapNotNull null
            vid to item.duration
        }
        if (ids.isEmpty()) return null
        return ids.firstOrNull { (_, sec) ->
            isDurationWithinTolerance(sec, expectedDurationSeconds)
        }?.first ?: ids.first().first
    }

    private suspend fun fetchAudioStreamFromPiped(
        instance: String,
        videoId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val safeVideoId = extractYouTubeVideoId(videoId)
            ?: return AppResult.Failure(DomainError.Validation("Invalid YouTube video ID"))
        val response = httpClient.get("$instance/streams/$safeVideoId")
        if (!response.status.isSuccess()) {
            return AppResult.Failure(
                DomainError.Network("Piped HTTP ${response.status.value} from $instance", response.status.value)
            )
        }
        val details = json.decodeFromString<PipedStreamsResponseDto>(readBoundedResponseText(response))
        val valid = details.audioStreams.mapNotNull { stream ->
            val validated = NetworkSecurityGuard.validateHttpUri(stream.url.orEmpty(), allowPrivateHosts = false)
                ?.toString()
                ?: return@mapNotNull null
            stream.copy(url = validated)
        }
        if (valid.isEmpty()) {
            return AppResult.Failure(DomainError.StreamNotFound("No safe audio stream returned by Piped ($instance)"))
        }
        val m4aPool = valid.filter {
            it.mimeType?.contains("audio/mp4", ignoreCase = true) == true
        }.ifEmpty { valid }
        val chosen = m4aPool.minByOrNull { stream ->
            val kbps = normalizeBitrateKbps(stream.bitrate).takeIf { it > 0 } ?: AudioQuality.Q128.kbps
            abs(kbps - preferredQuality.kbps)
        } ?: return AppResult.Failure(DomainError.StreamNotFound("No selectable Piped audio stream"))

        val resolvedKbps = normalizeBitrateKbps(chosen.bitrate).takeIf { it > 0 } ?: preferredQuality.kbps
        val mime = chosen.mimeType?.substringBefore(';')?.trim()?.ifEmpty { "audio/mp4" } ?: "audio/mp4"
        return AppResult.Success(
            StreamSource.RemoteUrl(
                url = chosen.url.orEmpty().trim(),
                mimeType = mime,
                videoId = videoId,
                quality = AudioQuality.fromKbps(resolvedKbps),
                resolvedAtMs = clockMs()
            )
        )
    }

    companion object {
        const val RACE_TIMEOUT_MS = 4_500L
        val DEFAULT_PIPED_INSTANCES = listOf(
            "https://pipedapi.kavin.rocks",
            "https://pipedapi.tokhmi.xyz",
            "https://pipedapi.moomoo.me",
            "https://pipedapi.syncpundit.io",
            "https://api.piped.private.coffee"
        )
    }
}
