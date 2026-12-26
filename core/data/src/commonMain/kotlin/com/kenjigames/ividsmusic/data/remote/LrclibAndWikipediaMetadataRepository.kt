package com.kenjigames.ividsmusic.data.remote

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.LyricLine
import com.kenjigames.ividsmusic.domain.model.MetadataEntityType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.TrackLyrics
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.data.stream.readBoundedResponseText
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

@Serializable
private data class LrclibEntryDto(
    val id: Long = 0L,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

@Serializable
private data class WikipediaSummaryDto(
    val type: String? = null,
    val title: String? = null,
    val description: String? = null,
    val extract: String? = null
)

/**
 * Fetches song lyrics from LRCLIB (`lrclib.net`) and verified editorial summaries from Wikipedia REST API
 * with zero API keys and a 30-minute bounded LRU in-memory cache.
 */
class LrclibAndWikipediaMetadataRepository(
    private val httpClient: HttpClient,
    private val json: Json,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val cacheTtlMs: Long = DEFAULT_TTL_MS
) : RichMetadataRepository {

    private val cacheMutex = Mutex()
    private val lyricsCache = object : LinkedHashMap<String, CachedValue<TrackLyrics?>>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedValue<TrackLyrics?>>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val descriptionCache = object : LinkedHashMap<String, CachedValue<String?>>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedValue<String?>>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    /**
     * Retrieves plain and time-synced lyrics for [track] via LRCLIB with 30-minute caching and 4.5s timeout.
     */
    override suspend fun getLyrics(track: Track): AppResult<TrackLyrics?> {
        val cleanTitle = cleanTrackTitle(track.title)
        val cleanArtist = track.artist.trim()
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) {
            return AppResult.Success(null)
        }
        val key = "${cleanArtist.lowercase()}|${cleanTitle.lowercase()}|${track.durationSeconds}"
        getCachedValue(lyricsCache, key)?.let { return AppResult.Success(it.value) }

        return try {
            val fetched = withContext(Dispatchers.Default) {
                withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
                    fetchLyricsFromLrclib(
                        title = cleanTitle,
                        artist = cleanArtist,
                        album = track.album.trim(),
                        durationSeconds = track.durationSeconds
                    )
                }
            }
            putCachedValue(lyricsCache, key, fetched)
            AppResult.Success(fetched)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            AppResult.Failure(DomainError.Network(error.message ?: "Failed to load lyrics"))
        }
    }

    /**
     * Retrieves a verified music-domain summary from Wikipedia for [title] in [languageCode] (falling back to English).
     */
    override suspend fun getDescription(
        title: String,
        artistHint: String,
        entityType: MetadataEntityType,
        languageCode: String
    ): AppResult<String?> {
        val cleanTitle = cleanTrackTitle(title)
        if (cleanTitle.isBlank()) return AppResult.Success(null)
        val cleanLang = languageCode.trim().lowercase()
            .takeIf { WIKIPEDIA_LANG_REGEX.matches(it) } ?: "en"
        val key = "${entityType.name}|$cleanLang|${cleanTitle.lowercase()}|${artistHint.trim().lowercase()}"
        getCachedValue(descriptionCache, key)?.let { return AppResult.Success(it.value) }

        return try {
            val fetched = withContext(Dispatchers.Default) {
                withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
                    fetchWikipediaSummary(
                        title = cleanTitle,
                        artistHint = artistHint.trim(),
                        entityType = entityType,
                        languageCode = cleanLang
                    )
                }
            }
            putCachedValue(descriptionCache, key, fetched)
            AppResult.Success(fetched)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            AppResult.Success(null)
        }
    }

    /**
     * Queries LRCLIB's exact `/api/get` endpoint first and falls back to `/api/search` when unmatched.
     */
    private suspend fun fetchLyricsFromLrclib(
        title: String,
        artist: String,
        album: String,
        durationSeconds: Int
    ): TrackLyrics? {
        val directResp = runCatching {
            httpClient.get("https://lrclib.net/api/get") {
                parameter("track_name", title)
                parameter("artist_name", artist)
                if (album.isNotBlank()) parameter("album_name", album)
                if (durationSeconds > 0) parameter("duration", durationSeconds)
            }
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()

        if (directResp != null && directResp.status.isSuccess()) {
            val dto = runCatching { json.decodeFromString<LrclibEntryDto>(readBoundedResponseText(directResp)) }
                .onFailure { if (it is CancellationException) throw it }.getOrNull()
            mapLyricsDto(dto)?.let { return it }
        }

        val searchResp = httpClient.get("https://lrclib.net/api/search") {
            parameter("track_name", title)
            parameter("artist_name", artist)
        }
        check(searchResp.status.isSuccess()) { "LRCLIB search returned HTTP ${searchResp.status.value}" }
        val list = json.decodeFromString<List<LrclibEntryDto>>(readBoundedResponseText(searchResp))
        val best = if (durationSeconds > 0) {
            list.minByOrNull { candidate ->
                val candSec = candidate.duration?.toInt() ?: durationSeconds
                abs(candSec - durationSeconds)
            }
        } else {
            list.firstOrNull()
        }
        return mapLyricsDto(best)
    }

    /**
     * Maps an [LrclibEntryDto] into a [TrackLyrics] domain model, parsing any synced LRC timestamps.
     */
    private fun mapLyricsDto(dto: LrclibEntryDto?): TrackLyrics? {
        if (dto == null) return null
        if (dto.instrumental) {
            return TrackLyrics(plainText = "", syncedLines = emptyList(), isInstrumental = true)
        }
        val syncedRaw = dto.syncedLyrics?.trim().orEmpty()
        val synced = if (syncedRaw.isNotEmpty()) parseLrcLines(syncedRaw) else emptyList()
        val plain = dto.plainLyrics?.trim().orEmpty().ifBlank {
            synced.joinToString("\n") { it.text }
        }
        if (plain.isBlank() && synced.isEmpty()) return null
        return TrackLyrics(plainText = plain, syncedLines = synced, isInstrumental = false)
    }

    /**
     * Attempts candidate Wikipedia summary lookups in the user's language and falls back to English.
     */
    private suspend fun fetchWikipediaSummary(
        title: String,
        artistHint: String,
        entityType: MetadataEntityType,
        languageCode: String
    ): String? {
        val languages = if (languageCode == "en") listOf("en") else listOf(languageCode, "en")
        val candidates = buildWikipediaCandidates(title, artistHint, entityType)
        for (lang in languages) {
            for (candidate in candidates) {
                val summary = queryWikipediaPage(lang, candidate) ?: continue
                if (summary.type.equals("disambiguation", ignoreCase = true)) continue
                val extract = summary.extract?.trim().orEmpty()
                if (extract.length < 40) continue
                val combinedContext = "${summary.description.orEmpty()} $extract".lowercase()
                if (isMusicRelevant(combinedContext, entityType)) {
                    return trimToConciseSummary(extract)
                }
            }
        }
        return null
    }

    /**
     * Executes a single Wikipedia REST v1 summary GET request for [pageTitle] on `[lang].wikipedia.org`.
     */
    private suspend fun queryWikipediaPage(lang: String, pageTitle: String): WikipediaSummaryDto? {
        val safeLang = lang.trim().lowercase().takeIf { WIKIPEDIA_LANG_REGEX.matches(it) } ?: return null
        val encoded = pageTitle.replace(' ', '_').encodeURLPathPart()
        val response = runCatching {
            httpClient.get("https://$safeLang.wikipedia.org/api/rest_v1/page/summary/$encoded")
        }.getOrNull() ?: return null
        if (!response.status.isSuccess()) return null
        return runCatching { json.decodeFromString<WikipediaSummaryDto>(readBoundedResponseText(response)) }.getOrNull()
    }

    /**
     * Generates disambiguated Wikipedia page title candidates ordered from most specific to general.
     */
    private fun buildWikipediaCandidates(
        title: String,
        artistHint: String,
        entityType: MetadataEntityType
    ): List<String> = when (entityType) {
        MetadataEntityType.ARTIST -> listOf(title, "$title (musician)", "$title (singer)", "$title (band)")
        MetadataEntityType.ALBUM -> buildList {
            if (artistHint.isNotBlank()) add("$title ($artistHint album)")
            add("$title (album)")
            add(title)
        }
        MetadataEntityType.SONG -> buildList {
            if (artistHint.isNotBlank()) add("$title ($artistHint song)")
            add("$title (song)")
            add(title)
        }
    }

    /**
     * Verifies that a Wikipedia summary text belongs to music rather than an unrelated homonym.
     */
    private fun isMusicRelevant(lowerText: String, entityType: MetadataEntityType): Boolean {
        val commonKeywords = listOf(
            "music", "album", "song", "single", "singer", "musician", "band", "rapper", "songwriter",
            "producer", "dj", "record", "discography", "track", "ep", "muziek", "zanger", "zangeres",
            "artiest", "nummer", "lied", "musik", "sänger", "chanson", "chanteur", "musique",
            "canción", "cantante", "música", "canzone", "cantante"
        )
        val hasCommon = commonKeywords.any { lowerText.contains(it) }
        if (!hasCommon) return false
        return when (entityType) {
            MetadataEntityType.ALBUM -> lowerText.contains("album") || lowerText.contains("ep") || lowerText.contains("mixtape")
            MetadataEntityType.SONG -> lowerText.contains("song") || lowerText.contains("single") || lowerText.contains("nummer") || lowerText.contains("lied")
            MetadataEntityType.ARTIST -> true
        }
    }

    /**
     * Trims long Wikipedia extracts to at most 3 sentences or 420 characters for compact side-card display.
     */
    private fun trimToConciseSummary(extract: String): String {
        val normalized = extract.replace(WHITESPACE_REGEX, " ").trim()
        if (normalized.length <= 420) return normalized
        val sentenceCut = normalized.indexOf(". ", startIndex = 180)
        if (sentenceCut in 180..420) {
            return normalized.substring(0, sentenceCut + 1)
        }
        return normalized.take(417).trimEnd() + "..."
    }

    /**
     * Strips parenthetical feat./remaster suffixes from track or album names to improve metadata hit rates.
     */
    private fun cleanTrackTitle(raw: String): String {
        return raw.replace(FEATURE_SUFFIX_REGEX, "").trim().ifBlank { raw.trim() }
    }

    private suspend fun <T> getCachedValue(
        map: LinkedHashMap<String, CachedValue<T>>,
        key: String
    ): CachedValue<T>? {
        val now = clockMs()
        return cacheMutex.withLock {
            val entry = map[key] ?: return@withLock null
            if (now - entry.cachedAtMs >= cacheTtlMs) {
                map.remove(key)
                null
            } else {
                entry
            }
        }
    }

    private suspend fun <T> putCachedValue(
        map: LinkedHashMap<String, CachedValue<T>>,
        key: String,
        value: T
    ) {
        val now = clockMs()
        cacheMutex.withLock {
            map[key] = CachedValue(value = value, cachedAtMs = now)
        }
    }

    private data class CachedValue<T>(
        val value: T,
        val cachedAtMs: Long
    )

    companion object {
        private const val DEFAULT_TTL_MS = 30 * 60 * 1000L
        private const val REQUEST_TIMEOUT_MS = 4_500L
        private const val MAX_CACHE_ENTRIES = 150
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val WIKIPEDIA_LANG_REGEX = Regex("^[a-z]{2,3}(?:-[a-z0-9]{2,4})?$")
        private val FEATURE_SUFFIX_REGEX = Regex("\\s*[\\[(](?:feat\\.|ft\\.|remaster|radio edit|live)[^\\])]*[\\])]", RegexOption.IGNORE_CASE)
        private val LRC_LINE_REGEX = Regex("^\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?](.*)$")

        /**
         * Parses synced LRC text (`[mm:ss.xx] lyric`) into time-sorted [LyricLine] items.
         */
        fun parseLrcLines(raw: String): List<LyricLine> {
            return raw.lineSequence()
                .mapNotNull { line ->
                    val match = LRC_LINE_REGEX.matchEntire(line.trim()) ?: return@mapNotNull null
                    val minutes = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                    val seconds = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                    val fracRaw = match.groupValues[3]
                    val millis = when (fracRaw.length) {
                        0 -> 0L
                        1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                        else -> fracRaw.take(3).toLongOrNull() ?: 0L
                    }
                    val text = match.groupValues[4].trim()
                    if (text.isEmpty()) return@mapNotNull null
                    LyricLine(
                        timeMs = (minutes * 60_000L) + (seconds * 1_000L) + millis,
                        text = text
                    )
                }
                .sortedBy { it.timeMs }
                .toList()
        }
    }
}
