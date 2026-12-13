package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.RecommendationEraFilter
import com.kenjigames.ividsmusic.domain.model.RecommendationFeed
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import com.kenjigames.ividsmusic.domain.model.TasteQuizAnswer
import com.kenjigames.ividsmusic.domain.model.TasteSentiment
import com.kenjigames.ividsmusic.domain.model.TasteSignalSnapshot
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Pure domain engine implementing IVIDS Music's local scoring rules (`0..100` clamped), cosine-similarity
 * recommendations, 1-hop related-artist expansion with genre inheritance, seasonal noise suppression,
 * and autoplay radio ranking with zero external telemetry.
 */
class RecommendationEngine(
    private val scoreRepository: ScoreRepository,
    private val discoveryRepository: MusicDiscoveryRepository,
    private val libraryRepository: LibraryRepository? = null,
    private val noiseFilter: CatalogNoiseFilter = CatalogNoiseFilter(),
    private val clockMs: () -> Long
) {
    private val scoreMutex = Mutex()

    /**
     * Applies listen scoring for clicking a track: `+1` track, `+1` artist, and `+1` distributed across track genres.
     * Serializes mutations with [scoreMutex] and lazily enriches missing genres via [MusicDiscoveryRepository.getTrackDetails].
     */
    suspend fun recordTrackClick(track: Track) {
        if (track.id.isBlank()) return
        val genres = resolveGenresForTrack(track)
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = 1)
            if (track.artistId.isNotBlank()) {
                adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 1)
            }
            applyGenreDeltaLocked(genres, totalDelta = 1)
        }
    }

    /**
     * Awards a `+1` completion bonus to [trackId] when playback passes 90% of the track's duration.
     * Mutates the track's [InterestScore] clamped to `0..100` inside [ScoreRepository].
     */
    suspend fun recordTrackCompletion(trackId: String) {
        if (trackId.isBlank()) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, trackId, displayName = trackId, delta = 1)
        }
    }

    /**
     * Awards a `+1` completion bonus to [track] while preserving its readable title in [ScoreRepository].
     */
    suspend fun recordTrackCompletion(track: Track) {
        if (track.id.isBlank()) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, track.id, displayName = track.title.ifBlank { track.id }, delta = 1)
        }
    }

    /**
     * Records a `+1` interest increment when a user opens an artist's profile or page.
     * Mutates the artist entry inside [ScoreRepository] clamped to `0..100`.
     */
    suspend fun recordArtistClick(artistId: String, artistName: String) {
        if (artistId.isBlank()) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.ARTIST, artistId, artistName.ifBlank { artistId }, delta = 1)
        }
    }

    /**
     * Applies like scoring for [track]: `+3` to the track, `+2` to its artist, and `+2` distributed across its genres.
     * Mutates [ScoreRepository] atomically under [scoreMutex] and resolves missing genres lazily.
     */
    suspend fun recordLikeTrack(track: Track) {
        if (track.id.isBlank()) return
        val genres = resolveGenresForTrack(track)
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = 3)
            if (track.artistId.isNotBlank()) {
                adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 2)
            }
            applyGenreDeltaLocked(genres, totalDelta = 2)
        }
    }

    /**
     * Reverses a prior like boost for [track] (`-3` track, `-2` artist, `-2` genres clamped to `0..100`)
     * so repeated like/unlike toggling cannot inflate local interest scores.
     */
    suspend fun recordUnlikeTrack(track: Track) {
        if (track.id.isBlank()) return
        val genres = resolveGenresForTrack(track)
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = -3)
            if (track.artistId.isNotBlank()) {
                adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = -2)
            }
            applyGenreDeltaLocked(genres, totalDelta = -2)
        }
    }

    /**
     * Awards `+3` interest points when the user likes [artist].
     * Mutates the artist's entry in [ScoreRepository] clamped to `0..100`.
     */
    suspend fun recordLikeArtist(artist: Artist) {
        if (artist.id.isBlank()) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.ARTIST, artist.id, artist.name, delta = 3)
        }
    }

    /**
     * Applies dislike penalties for [track]: halves the track's score (`score / 2`), subtracts `2` from its artist, and subtracts `1` from genres.
     * Mutates track, artist, and genre entries inside [ScoreRepository] clamped to `0..100`.
     */
    suspend fun recordDislikeTrack(track: Track) {
        if (track.id.isBlank()) return
        val genres = resolveGenresForTrack(track)
        scoreMutex.withLock {
            halveScoreLocked(ScoreEntityType.TRACK, track.id, track.title)
            if (track.artistId.isNotBlank()) {
                adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = -2)
            }
            applyGenreDeltaLocked(genres, totalDelta = -1)
        }
    }

    /**
     * Halves [artist]'s existing local interest score (`score / 2`, or `0` when `<= 5`) when explicitly disliked.
     * Mutates the artist entry in [ScoreRepository] clamped to `0..100`.
     */
    suspend fun recordDislikeArtist(artist: Artist) {
        if (artist.id.isBlank()) return
        scoreMutex.withLock {
            dislikeEntityLocked(ScoreEntityType.ARTIST, artist.id, artist.name)
        }
    }

    /**
     * Marks [track] as permanently "Not Interested", zeroing its score, penalizing its artist/genres,
     * and recording a persistent dismissal entry so it stays hidden across restarts.
     */
    suspend fun recordNotInterested(track: Track) {
        if (track.id.isBlank()) return
        val genres = resolveGenresForTrack(track)
        scoreMutex.withLock {
            val trackKey = buildEntityKey(ScoreEntityType.TRACK, track.id)
            scoreRepository.upsertScore(
                InterestScore(
                    entityKey = trackKey,
                    entityType = ScoreEntityType.TRACK,
                    entityId = track.id,
                    displayName = track.title.ifBlank { track.id },
                    score = 0,
                    lastUpdatedMs = clockMs()
                )
            )
            scoreRepository.dismissEntity(trackKey, ScoreEntityType.TRACK, track.id, clockMs())
            if (track.artistId.isNotBlank()) {
                adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = -2)
            }
            applyGenreDeltaLocked(genres, totalDelta = -1)
        }
    }

    /**
     * Marks [artist] as permanently "Not Interested", zeroing its score and persisting a dismissal record.
     */
    suspend fun recordNotInterestedArtist(artist: Artist) {
        if (artist.id.isBlank()) return
        scoreMutex.withLock {
            val artistKey = buildEntityKey(ScoreEntityType.ARTIST, artist.id)
            scoreRepository.upsertScore(
                InterestScore(
                    entityKey = artistKey,
                    entityType = ScoreEntityType.ARTIST,
                    entityId = artist.id,
                    displayName = artist.name.ifBlank { artist.id },
                    score = 0,
                    lastUpdatedMs = clockMs()
                )
            )
            scoreRepository.dismissEntity(artistKey, ScoreEntityType.ARTIST, artist.id, clockMs())
        }
    }

    /**
     * Penalizes [trackId] by `-1` point only when skipped earlier than 20 seconds (`listenedMs in 0 until 20_000L`).
     * Leaves [ScoreRepository] untouched when listening duration meets or exceeds the 20-second threshold.
     */
    suspend fun recordEarlySkip(trackId: String, listenedMs: Long) {
        if (trackId.isBlank() || listenedMs < 0L || listenedMs >= EARLY_SKIP_THRESHOLD_MS) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, trackId, displayName = trackId, delta = -1)
        }
    }

    /**
     * Penalizes [track] by `-1` point when skipped earlier than 20 seconds while preserving its readable title.
     */
    suspend fun recordEarlySkip(track: Track, listenedMs: Long) {
        if (track.id.isBlank() || listenedMs < 0L || listenedMs >= EARLY_SKIP_THRESHOLD_MS) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, track.id, displayName = track.title.ifBlank { track.id }, delta = -1)
        }
    }

    /**
     * Applies graduated engagement scoring based on [listenedMs] and [totalDurationMs]:
     * `<20s` applies `-1` track, `30s..89s` applies `+1` track & `+1` artist, and `>=90s` or `>=75%`
     * duration applies `+2` track, `+1` artist, and `+1` distributed across genres.
     */
    suspend fun recordListenMilestone(track: Track, listenedMs: Long, totalDurationMs: Long) {
        if (track.id.isBlank() || listenedMs < 0L) return
        when {
            listenedMs < EARLY_SKIP_THRESHOLD_MS -> recordEarlySkip(track, listenedMs)
            listenedMs >= DEEP_LISTEN_MS || (totalDurationMs > 0L && listenedMs * 100L >= totalDurationMs * 75L) -> {
                val genres = resolveGenresForTrack(track)
                scoreMutex.withLock {
                    adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title.ifBlank { track.id }, delta = 2)
                    if (track.artistId.isNotBlank()) {
                        adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 1)
                    }
                    applyGenreDeltaLocked(genres, totalDelta = 1)
                }
            }
            listenedMs >= ENGAGED_LISTEN_MS -> {
                scoreMutex.withLock {
                    adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title.ifBlank { track.id }, delta = 1)
                    if (track.artistId.isNotBlank()) {
                        adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 1)
                    }
                }
            }
        }
    }

    /**
     * Awards `+2` track, `+1` artist, and `+1` distributed genre affinity when [track] is added to a playlist.
     */
    suspend fun recordPlaylistAdd(track: Track) {
        if (track.id.isBlank()) return
        val genres = resolveGenresForTrack(track)
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title.ifBlank { track.id }, delta = 2)
            if (track.artistId.isNotBlank()) {
                adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 1)
            }
            applyGenreDeltaLocked(genres, totalDelta = 1)
        }
    }

    /**
     * Applies a batch of [TasteQuizAnswer] calibration ratings atomically under [scoreMutex] to upgrade
     * local [ScoreRepository] weights for Genres, Artists, and Tracks. Returns the number of applied answers.
     */
    suspend fun applyTasteQuizAnswers(answers: List<TasteQuizAnswer>): Int {
        if (answers.isEmpty()) return 0
        val resolvedGenresByTrackId = answers
            .filterIsInstance<TasteQuizAnswer.TrackStarAnswer>()
            .associate { answer -> answer.track.id to resolveGenresForTrack(answer.track) }

        var applied = 0
        scoreMutex.withLock {
            for (answer in answers) {
                when (answer) {
                    is TasteQuizAnswer.GenreAnswer -> {
                        val name = answer.genreName.trim()
                        if (name.isEmpty()) continue
                        when (answer.sentiment) {
                            TasteSentiment.LIKE -> adjustScoreLocked(ScoreEntityType.GENRE, name.lowercase(), name, delta = 4)
                            TasteSentiment.DISLIKE -> dislikeEntityLocked(ScoreEntityType.GENRE, name.lowercase(), name)
                        }
                        applied++
                    }

                    is TasteQuizAnswer.ArtistAnswer -> {
                        val artist = answer.artist
                        if (artist.id.isBlank()) continue
                        when (answer.sentiment) {
                            TasteSentiment.LIKE -> adjustScoreLocked(ScoreEntityType.ARTIST, artist.id, artist.name, delta = 5)
                            TasteSentiment.DISLIKE -> dislikeEntityLocked(ScoreEntityType.ARTIST, artist.id, artist.name)
                        }
                        applied++
                    }

                    is TasteQuizAnswer.TrackStarAnswer -> {
                        val track = answer.track
                        if (track.id.isBlank()) continue
                        val genres = resolvedGenresByTrackId[track.id].orEmpty()
                        when (answer.clampedStars()) {
                            5 -> {
                                adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = 6)
                                if (track.artistId.isNotBlank()) {
                                    adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 3)
                                }
                                applyGenreDeltaLocked(genres, totalDelta = 3)
                            }
                            4 -> {
                                adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = 3)
                                if (track.artistId.isNotBlank()) {
                                    adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 2)
                                }
                                applyGenreDeltaLocked(genres, totalDelta = 2)
                            }
                            3 -> {
                                adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = 1)
                            }
                            2 -> {
                                adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = -2)
                                if (track.artistId.isNotBlank()) {
                                    adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = -1)
                                }
                            }
                            else -> {
                                halveScoreLocked(ScoreEntityType.TRACK, track.id, track.title)
                                if (track.artistId.isNotBlank()) {
                                    adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = -2)
                                }
                                applyGenreDeltaLocked(genres, totalDelta = -1)
                            }
                        }
                        applied++
                    }
                }
            }
        }
        return applied
    }

    /**
     * Generates personalized Discovery Mix, Genre Fusion, and Taste Match rows from local scores,
     * library signals, and remote expansions with 1-hop peer genre inheritance, deep-cut albums,
     * persistent dismissal filtering, and optional [eraFilter].
     */
    suspend fun generateRecommendations(
        savedTrackIds: Set<String> = emptySet(),
        recentPlayedTrackIds: Set<String> = emptySet(),
        seedMetadataTracks: List<Track> = emptyList(),
        eraFilter: RecommendationEraFilter = RecommendationEraFilter.ALL
    ): AppResult<RecommendationFeed> = try {
        val nowMs = clockMs()
        val allScores = scoreRepository.getAllScores()
        val dismissedKeys = scoreRepository.getDismissedKeys()
        val hydration = hydrateLibraryContext(
            recentPlayedTrackIds = recentPlayedTrackIds,
            seedMetadataTracks = seedMetadataTracks
        )
        val snapshot = TasteSignalSnapshot.from(
            scores = allScores,
            libraryTracks = hydration.seedMetadata,
            savedAlbums = hydration.savedAlbums,
            nowMs = nowMs,
            recencyWeight = ::recencyWeight,
            noiseFilter = noiseFilter
        )
        val allowSeasonal = snapshot.allowsSeasonalContent()

        val topTracks = allScores
            .filter { it.entityType == ScoreEntityType.TRACK && it.score > 0 }
            .sortedByDescending { it.score * recencyWeight(it.lastUpdatedMs, nowMs) }
            .take(MAX_SEED_ITEMS)
        val topArtists = buildEffectiveArtistSeeds(allScores, snapshot, nowMs)
        val topGenres = buildEffectiveGenreSeeds(allScores, snapshot, nowMs)

        if (topTracks.isEmpty() && topArtists.isEmpty() && topGenres.isEmpty()) {
            AppResult.Success(
                RecommendationFeed(
                    discoveryMix = emptyList(),
                    genreFusionTitle = null,
                    genreFusionTracks = emptyList(),
                    tasteMatchTitle = null,
                    tasteMatchTracks = emptyList(),
                    hasHistory = false
                )
            )
        } else {
            val effectiveRecentIds = hydration.recentIds
            val effectiveSeedMetadata = hydration.seedMetadata
            val candidateBundle = collectCandidates(
                topTracks = topTracks,
                topArtists = topArtists,
                topGenres = topGenres,
                seedMetadata = effectiveSeedMetadata,
                userAllowsSeasonal = allowSeasonal,
                dislikedGenreKeys = snapshot.dislikedGenreKeys
            )
            val candidatePool = candidateBundle.tracks
            val trackScoreMap = allScores
                .filter { it.entityType == ScoreEntityType.TRACK }
                .associate { it.entityId to it.score }
            val artistScoreMap = allScores
                .filter { it.entityType == ScoreEntityType.ARTIST }
                .associate { it.entityId to it.score }
            val likedIds = (effectiveSeedMetadata.filter { it.isLiked }.map { it.id } + snapshot.positiveTrackIds).toSet()
            val topArtistIds = topArtists.map { it.entityId }.toSet()

            val seedTracks = coalesceCandidates(effectiveSeedMetadata + candidatePool).filter { track ->
                (trackScoreMap[track.id] ?: 0) > 0 || track.artistId in topArtistIds
            }
            val userVector = buildUserProfileVector(
                scores = allScores,
                nowMs = nowMs,
                seedTracks = seedTracks,
                relatedArtistWeights = candidateBundle.relatedArtistWeights,
                librarySnapshot = snapshot
            )
            val negativeVector = buildNegativeProfileVector(allScores, nowMs = nowMs)

            val scoredEntries = candidatePool
                .filter { candidate ->
                    val recordedTrackScore = trackScoreMap[candidate.id]
                    val recordedArtistScore = artistScoreMap[candidate.artistId]
                    val notDismissed = "track:${candidate.id}" !in dismissedKeys &&
                        (candidate.artistId.isBlank() || "artist:${candidate.artistId}" !in dismissedKeys)
                    val notDislikedTrack = recordedTrackScore == null || recordedTrackScore > 0
                    val notDislikedArtist = recordedArtistScore == null || recordedArtistScore > 0
                    val notDislikedGenre = candidate.genres.isEmpty() ||
                        candidate.genres.any { it.trim().lowercase() !in snapshot.dislikedGenreKeys }
                    val matchesEra = matchesEraFilter(candidate, eraFilter)
                    notDismissed && notDislikedTrack && notDislikedArtist && notDislikedGenre && matchesEra
                }
                .map { candidate ->
                    candidate to scoreCandidate(
                        track = candidate,
                        userVector = userVector,
                        negativeVector = negativeVector,
                        recentIds = effectiveRecentIds,
                        likedIds = likedIds,
                        likedArtistIds = topArtistIds,
                        savedTrackIds = savedTrackIds
                    )
                }
                .sortedByDescending { it.second }
            val scoredPool = scoredEntries.map { it.first }

            val discoveryMix = rerankWithMmr(
                scoredCandidates = scoredEntries,
                savedTrackIds = savedTrackIds
            )

            val primaryGenres = topGenres.take(2)
            val genreFusionTitle = when {
                primaryGenres.isEmpty() -> null
                primaryGenres.size == 1 -> "${primaryGenres[0].displayName} Fusion"
                else -> "${primaryGenres[0].displayName} & ${primaryGenres[1].displayName} Fusion"
            }
            val genreFusionTracks = if (primaryGenres.isEmpty()) {
                emptyList()
            } else {
                val targets = primaryGenres.map { it.displayName.lowercase() }
                val matched = scoredPool.filter { track ->
                    track.genres.any { genre ->
                        targets.any { target -> genre.lowercase().contains(target) }
                    }
                }
                diversifyDiscoveryMix(
                    candidates = matched,
                    savedTrackIds = savedTrackIds,
                    limit = SECTION_LIMIT,
                    maxPerArtist = MAX_TRACKS_PER_ARTIST,
                    maxPerPrimaryGenre = SECTION_LIMIT
                )
            }

            val primaryArtists = topArtists.take(TASTE_MATCH_ARTIST_COUNT)
            val tasteMatchTitle = when {
                primaryArtists.isEmpty() -> null
                primaryArtists.size == 1 -> "More from ${primaryArtists[0].displayName}"
                else -> "Best of ${primaryArtists[0].displayName} & ${primaryArtists[1].displayName}"
            }
            val tasteMatchTracks = if (primaryArtists.isEmpty()) {
                emptyList()
            } else {
                val targetIds = primaryArtists.map { it.entityId }.toSet()
                val targetNames = primaryArtists.map { it.displayName.lowercase() }.toSet()
                val matched = scoredPool.filter { track ->
                    track.artistId in targetIds || track.artist.lowercase() in targetNames
                }
                diversifyDiscoveryMix(
                    candidates = matched,
                    savedTrackIds = savedTrackIds,
                    limit = SECTION_LIMIT,
                    maxPerArtist = maxOf(2, SECTION_LIMIT / maxOf(1, primaryArtists.size)),
                    maxPerPrimaryGenre = SECTION_LIMIT
                )
            }

            AppResult.Success(
                RecommendationFeed(
                    discoveryMix = discoveryMix,
                    genreFusionTitle = genreFusionTitle,
                    genreFusionTracks = genreFusionTracks,
                    tasteMatchTitle = tasteMatchTitle,
                    tasteMatchTracks = tasteMatchTracks,
                    hasHistory = true,
                    genreFusionNames = primaryGenres.map { it.displayName },
                    tasteMatchArtists = primaryArtists.map { it.displayName }
                )
            )
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        AppResult.Failure(
            DomainError.Unknown(
                message = error.message ?: "Failed to generate recommendations",
                causeName = error::class.simpleName
            )
        )
    }

    /**
     * Ranks and diversifies [rawRelated] autoplay radio candidates relative to [seedTrack] and the listener's
     * stored taste vector while excluding [excludedIds], normalized duplicate keys, seasonal noise, and dislikes.
     */
    suspend fun rankAutoplayCandidates(
        seedTrack: Track,
        rawRelated: List<Track>,
        excludedIds: Set<String>,
        excludedMatchKeys: Set<String> = emptySet(),
        limit: Int = 8
    ): List<Track> {
        if (rawRelated.isEmpty() || limit <= 0) return emptyList()
        val nowMs = clockMs()
        val allScores = scoreRepository.getAllScores()
        val dismissedKeys = scoreRepository.getDismissedKeys()
        val snapshot = TasteSignalSnapshot.from(
            scores = allScores,
            libraryTracks = listOf(seedTrack),
            nowMs = nowMs,
            recencyWeight = ::recencyWeight,
            noiseFilter = noiseFilter
        )
        val allowSeasonal = snapshot.allowsSeasonalContent()
        val trackScoreMap = allScores
            .filter { it.entityType == ScoreEntityType.TRACK }
            .associate { it.entityId to it.score }
        val artistScoreMap = allScores
            .filter { it.entityType == ScoreEntityType.ARTIST }
            .associate { it.entityId to it.score }
        val userVector = buildUserProfileVector(allScores, nowMs = nowMs, seedTracks = listOf(seedTrack))
        val negativeVector = buildNegativeProfileVector(allScores, nowMs = nowMs)
        val seedVector = createTrackVector(seedTrack)

        val coalesced = coalesceCandidates(rawRelated)
            .filter { candidate ->
                candidate.id !in excludedIds &&
                    normalizeMatchKey(candidate.title, candidate.artist) !in excludedMatchKeys &&
                    "track:${candidate.id}" !in dismissedKeys &&
                    (candidate.artistId.isBlank() || "artist:${candidate.artistId}" !in dismissedKeys) &&
                    trackScoreMap[candidate.id] != 0 &&
                    artistScoreMap[candidate.artistId] != 0 &&
                    !(candidate.genres.isNotEmpty() && candidate.genres.all { it.trim().lowercase() in snapshot.dislikedGenreKeys }) &&
                    !noiseFilter.isSeasonalNoise(candidate, allowSeasonal)
            }

        val ranked = coalesced
            .map { candidate ->
                val enriched = if (candidate.genres.isEmpty() && candidate.artistId == seedTrack.artistId && seedTrack.genres.isNotEmpty()) {
                    candidate.copy(genres = seedTrack.genres)
                } else {
                    candidate
                }
                val candVec = createTrackVector(enriched)
                val userSim = calculateCosineSimilarity(userVector, candVec)
                val seedSim = calculateCosineSimilarity(seedVector, candVec)
                val negPenalty = if (negativeVector.isEmpty()) 0.0
                else NEGATIVE_REPULSION_WEIGHT * calculateCosineSimilarity(negativeVector, candVec)
                val blended = (0.65 * userSim) + (0.35 * seedSim) - negPenalty
                enriched to blended
            }
            .sortedByDescending { it.second }
            .map { it.first }

        return diversifyDiscoveryMix(
            candidates = ranked,
            savedTrackIds = excludedIds,
            limit = limit,
            maxPerArtist = MAX_TRACKS_PER_ARTIST,
            maxPerPrimaryGenre = MAX_TRACKS_PER_GENRE
        )
    }

    /**
     * Constructs a Euclidean-normalized sparse feature vector over artist, genre, release-era, and popularity axes.
     * Uses logarithmic popularity scaling so high-rank Deezer hits do not overpower genre and artist affinity.
     */
    fun createTrackVector(track: Track): Map<String, Double> {
        val raw = LinkedHashMap<String, Double>()
        if (track.artistId.isNotBlank()) {
            raw["artist_${track.artistId}"] = 1.0
        } else if (track.artist.isNotBlank()) {
            raw["artist_${track.artist.trim().lowercase()}"] = 1.0
        }

        val cleanGenres = track.genres
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        val genrePerAxisWeight = if (cleanGenres.size > 1) 1.0 / sqrt(cleanGenres.size.toDouble()) else 1.0
        cleanGenres.forEach { genre -> raw["genre_$genre"] = genrePerAxisWeight }

        track.releaseYear?.let { year ->
            raw[releaseYearToEraKey(year)] = ERA_FEATURE_WEIGHT
        }

        if (track.rank > 0) {
            raw["popularity"] = logPopularityWeight(track.rank) * POPULARITY_FEATURE_WEIGHT
        }

        val magnitude = sqrt(raw.values.sumOf { it * it })
        if (magnitude <= 0.0) return raw
        return raw.mapValues { (_, weight) -> weight / magnitude }
    }

    /**
     * Projects stored [InterestScore] entries into a sparse user taste coordinate vector with logarithmic
     * non-negative weighting for `score > 0`, explicit zero-score penalties, recency decay, library seeds,
     * 1-hop related artist affinity, and optional [seedTracks] era/popularity signals.
     */
    fun buildUserProfileVector(
        scores: List<InterestScore>,
        nowMs: Long = clockMs(),
        seedTracks: List<Track> = emptyList(),
        relatedArtistWeights: Map<String, Double> = emptyMap(),
        librarySnapshot: TasteSignalSnapshot? = null
    ): Map<String, Double> {
        val userVector = LinkedHashMap<String, Double>()
        for (entry in scores) {
            val decay = recencyWeight(entry.lastUpdatedMs, nowMs)
            val weight = when {
                entry.score > 0 -> positiveLogWeight(entry.score) * decay
                entry.lastUpdatedMs > 0L -> -DISLIKED_PENALTY_WEIGHT * decay
                else -> 0.0
            }
            if (weight == 0.0) continue
            when (entry.entityType) {
                ScoreEntityType.GENRE -> {
                    val key = "genre_${entry.entityId.trim().lowercase()}"
                    userVector[key] = (userVector[key] ?: 0.0) + weight
                }
                ScoreEntityType.ARTIST -> {
                    val key = "artist_${entry.entityId}"
                    userVector[key] = (userVector[key] ?: 0.0) + weight
                }
                ScoreEntityType.TRACK -> Unit
            }
        }
        if (librarySnapshot != null) {
            for (seed in librarySnapshot.positiveArtistSeeds) {
                val key = "artist_${seed.id}"
                if (key !in userVector) {
                    userVector[key] = positiveLogWeight(seed.weight.toInt().coerceAtLeast(1)) * LIBRARY_SEED_WEIGHT_FACTOR
                }
            }
            for ((genreKey, genreScore) in librarySnapshot.positiveGenreScores) {
                val key = "genre_$genreKey"
                if (key !in userVector && genreKey !in librarySnapshot.dislikedGenreKeys) {
                    userVector[key] = positiveLogWeight(genreScore.toInt().coerceAtLeast(1)) * LIBRARY_SEED_WEIGHT_FACTOR
                }
            }
        }
        for ((peerId, peerWeight) in relatedArtistWeights) {
            val key = "artist_$peerId"
            if (key !in userVector && peerWeight > 0.0) {
                userVector[key] = peerWeight
            }
        }
        if (seedTracks.isNotEmpty()) {
            val eraAccumulator = LinkedHashMap<String, Double>()
            var popularitySum = 0.0
            var popularityCount = 0
            seedTracks.forEach { track ->
                track.releaseYear?.let { year ->
                    val eraKey = releaseYearToEraKey(year)
                    eraAccumulator[eraKey] = (eraAccumulator[eraKey] ?: 0.0) + 1.0
                }
                if (track.rank > 0) {
                    popularitySum += logPopularityWeight(track.rank)
                    popularityCount++
                }
            }
            val totalEras = eraAccumulator.values.sum()
            if (totalEras > 0.0) {
                eraAccumulator.forEach { (eraKey, count) ->
                    userVector[eraKey] = (count / totalEras) * ERA_FEATURE_WEIGHT
                }
            }
            if (popularityCount > 0) {
                userVector["popularity"] = (popularitySum / popularityCount) * POPULARITY_FEATURE_WEIGHT
            }
        }
        return userVector
    }

    /**
     * Computes an exponential recency multiplier in `[0.25, 1.0]` with a 21-day half-life relative to [nowMs].
     */
    internal fun recencyWeight(lastUpdatedMs: Long, nowMs: Long): Double {
        if (lastUpdatedMs <= 0L || nowMs <= lastUpdatedMs) return 1.0
        val ageDays = (nowMs - lastUpdatedMs).toDouble() / MS_PER_DAY
        return exp(-LN_2 * (ageDays / RECENCY_HALF_LIFE_DAYS)).coerceIn(MIN_RECENCY_WEIGHT, 1.0)
    }

    /**
     * Maps positive integer interest scores (`>= 1`) monotonically onto a non-negative logarithmic scale.
     */
    private fun positiveLogWeight(score: Int): Double =
        ln(1.0 + score.toDouble()) / LOG_SCALE_DIVISOR

    /**
     * Compresses raw provider rank values logarithmically onto `[0.0, 1.0]` to avoid linear popularity skew.
     */
    private fun logPopularityWeight(rank: Int): Double =
        (ln(1.0 + rank.coerceAtLeast(0).toDouble()) / LOG_POPULARITY_DIVISOR).coerceIn(0.0, 1.0)

    /**
     * Buckets [year] into one of four release-era feature coordinate keys.
     */
    private fun releaseYearToEraKey(year: Int): String = when {
        year < 1990 -> "era_classic"
        year < 2005 -> "era_90s_00s"
        year < 2018 -> "era_modern"
        else -> "era_recent"
    }

    /**
     * Builds a normalized negative repulsion vector from explicitly disliked (`score == 0`) artist and genre entries
     * using matching `artist_` / `genre_` coordinate keys.
     */
    internal fun buildNegativeProfileVector(
        allScores: List<InterestScore>,
        nowMs: Long
    ): Map<String, Double> {
        val vector = LinkedHashMap<String, Double>()
        for (entry in allScores) {
            if (entry.lastUpdatedMs <= 0L || entry.score > 0) continue
            val repulsion = 3.0 * recencyWeight(entry.lastUpdatedMs, nowMs)
            when (entry.entityType) {
                ScoreEntityType.ARTIST -> if (entry.entityId.isNotBlank()) {
                    val key = "artist_${entry.entityId}"
                    vector[key] = (vector[key] ?: 0.0) + repulsion
                }
                ScoreEntityType.GENRE -> {
                    val genreName = entry.displayName.ifBlank { entry.entityId }.trim().lowercase()
                    if (genreName.isNotEmpty()) {
                        val key = "genre_$genreName"
                        vector[key] = (vector[key] ?: 0.0) + repulsion
                    }
                }
                ScoreEntityType.TRACK -> Unit
            }
        }
        return vector
    }

    /**
     * Computes a hybrid relevance score combining positive taste cosine similarity, negative taste repulsion,
     * unheard liked-artist discovery bonus, logarithmic chart-popularity dampening, and recent-play novelty penalty.
     */
    internal fun scoreCandidate(
        track: Track,
        userVector: Map<String, Double>,
        negativeVector: Map<String, Double>,
        recentIds: Set<String>,
        likedIds: Set<String>,
        likedArtistIds: Set<String> = emptySet(),
        savedTrackIds: Set<String> = emptySet()
    ): Double {
        val trackVector = createTrackVector(track)
        val positiveSim = calculateCosineSimilarity(userVector, trackVector)
        val negativePenalty = if (negativeVector.isEmpty()) {
            0.0
        } else {
            NEGATIVE_REPULSION_WEIGHT * calculateCosineSimilarity(negativeVector, trackVector)
        }
        val likedArtistBonus = if (
            track.artistId.isNotBlank() &&
            track.artistId in likedArtistIds &&
            track.id !in recentIds &&
            track.id !in savedTrackIds
        ) {
            LIKED_ARTIST_UNHEARD_BONUS
        } else {
            0.0
        }
        val popularityDampening = POPULARITY_DAMPENING_WEIGHT *
            ln(1.0 + track.rank.coerceAtLeast(0).toDouble() / 100_000.0)
        val noveltyPenalty = if (track.id in recentIds && track.id !in likedIds) {
            NOVELTY_PENALTY_WEIGHT
        } else {
            0.0
        }
        return positiveSim + likedArtistBonus - negativePenalty - popularityDampening - noveltyPenalty
    }

    /**
     * Re-ranks [scoredCandidates] using Maximal Marginal Relevance (`lambda = 0.72`) while honoring per-artist
     * and per-genre caps to balance high relevance with catalog diversity.
     */
    internal fun rerankWithMmr(
        scoredCandidates: List<Pair<Track, Double>>,
        savedTrackIds: Set<String>,
        limit: Int = DISCOVERY_MIX_LIMIT,
        maxPerArtist: Int = MAX_TRACKS_PER_ARTIST,
        maxPerPrimaryGenre: Int = MAX_TRACKS_PER_GENRE
    ): List<Track> {
        val eligible = scoredCandidates
            .filterNot { it.first.id in savedTrackIds }
            .distinctBy { normalizeMatchKey(it.first.title, it.first.artist) }
        if (eligible.isEmpty() || limit <= 0) return emptyList()

        val remaining = eligible.map { (track, score) -> Triple(track, score, createTrackVector(track)) }.toMutableList()
        val selected = mutableListOf<Pair<Track, Map<String, Double>>>()
        val artistCounts = HashMap<String, Int>()
        val genreCounts = HashMap<String, Int>()

        while (selected.size < limit && remaining.isNotEmpty()) {
            val bestIdx = remaining.indices
                .filter { idx ->
                    val track = remaining[idx].first
                    val artistKey = track.artistId.ifBlank { track.artist.trim().lowercase() }
                    val genreKey = track.genres.firstOrNull()?.trim()?.lowercase()
                    (artistCounts[artistKey] ?: 0) < maxPerArtist &&
                        (genreKey == null || (genreCounts[genreKey] ?: 0) < maxPerPrimaryGenre)
                }
                .maxByOrNull { idx ->
                    val (_, relevance, vec) = remaining[idx]
                    val maxRedundancy = if (selected.isEmpty()) 0.0
                    else selected.maxOf { (_, selVec) -> calculateCosineSimilarity(vec, selVec) }
                    MMR_LAMBDA * relevance - (1.0 - MMR_LAMBDA) * maxRedundancy
                } ?: break

            val (chosen, _, chosenVec) = remaining.removeAt(bestIdx)
            selected += chosen to chosenVec
            val artistKey = chosen.artistId.ifBlank { chosen.artist.trim().lowercase() }
            val genreKey = chosen.genres.firstOrNull()?.trim()?.lowercase()
            artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
            if (genreKey != null) genreCounts[genreKey] = (genreCounts[genreKey] ?: 0) + 1
        }

        if (selected.size < limit && remaining.isNotEmpty()) {
            for ((track, _, vec) in remaining) {
                if (selected.size >= limit) break
                selected += track to vec
            }
        }
        return selected.map { it.first }
    }

    /**
     * Builds a diversified Discovery Mix from ranked [candidates], excluding [savedTrackIds], capping
     * tracks per artist in the primary pass, and spreading genres before filling remaining slots.
     */
    internal fun diversifyDiscoveryMix(
        candidates: List<Track>,
        savedTrackIds: Set<String>,
        limit: Int = DISCOVERY_MIX_LIMIT,
        maxPerArtist: Int = MAX_TRACKS_PER_ARTIST,
        maxPerPrimaryGenre: Int = MAX_TRACKS_PER_GENRE
    ): List<Track> {
        val eligible = candidates
            .filterNot { it.id in savedTrackIds }
            .distinctBy { normalizeMatchKey(it.title, it.artist) }
        if (eligible.isEmpty() || limit <= 0) return emptyList()

        val selected = mutableListOf<Track>()
        val selectedIds = HashSet<String>()
        val artistCounts = HashMap<String, Int>()
        val genreCounts = HashMap<String, Int>()

        for (track in eligible) {
            if (selected.size >= limit) break
            val artistKey = track.artistId.ifBlank { track.artist.trim().lowercase() }
            val genreKey = track.genres.firstOrNull()?.trim()?.lowercase()
            val underArtistCap = (artistCounts[artistKey] ?: 0) < maxPerArtist
            val underGenreCap = genreKey == null || (genreCounts[genreKey] ?: 0) < maxPerPrimaryGenre
            if (underArtistCap && underGenreCap) {
                selected += track
                selectedIds += track.id
                artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
                if (genreKey != null) genreCounts[genreKey] = (genreCounts[genreKey] ?: 0) + 1
            }
        }
        if (selected.size < limit) {
            for (track in eligible) {
                if (selected.size >= limit) break
                if (track.id in selectedIds) continue
                val artistKey = track.artistId.ifBlank { track.artist.trim().lowercase() }
                if ((artistCounts[artistKey] ?: 0) < maxPerArtist) {
                    selected += track
                    selectedIds += track.id
                    artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
                }
            }
        }
        if (selected.size < limit) {
            for (track in eligible) {
                if (selected.size >= limit) break
                if (selectedIds.add(track.id)) {
                    selected += track
                }
            }
        }
        return selected
    }

    /**
     * Computes angular cosine similarity (`-1.0..1.0`) between two sparse feature vectors [vectorA] and [vectorB].
     * Returns `0.0` when either vector has zero magnitude.
     */
    fun calculateCosineSimilarity(
        vectorA: Map<String, Double>,
        vectorB: Map<String, Double>
    ): Double {
        if (vectorA.isEmpty() || vectorB.isEmpty()) return 0.0
        var dot = 0.0
        var sumSqA = 0.0
        var sumSqB = 0.0
        for ((key, valA) in vectorA) {
            sumSqA += valA * valA
            val valB = vectorB[key] ?: 0.0
            dot += valA * valB
        }
        for (valB in vectorB.values) {
            sumSqB += valB * valB
        }
        val denom = sqrt(sumSqA) * sqrt(sumSqB)
        return if (denom <= 0.0) 0.0 else dot / denom
    }

    /**
     * Fetches candidate tracks in parallel from track radio, top artists (plus 1-hop related artists with
     * propagated genres), and top genres, falling back to charts only when the pool is sparse, then filters
     * seasonal noise and coalesces duplicates.
     */
    private suspend fun collectCandidates(
        topTracks: List<InterestScore>,
        topArtists: List<InterestScore>,
        topGenres: List<InterestScore>,
        seedMetadata: List<Track>,
        userAllowsSeasonal: Boolean,
        dislikedGenreKeys: Set<String>
    ): CandidateBundle = coroutineScope {
        val artistGenresFromSeeds = buildMap<String, List<String>> {
            seedMetadata.forEach { track ->
                if (track.artistId.isNotBlank() && track.genres.isNotEmpty()) {
                    val existing = this[track.artistId].orEmpty()
                    put(track.artistId, (existing + track.genres).distinctBy { it.lowercase() })
                }
            }
        }

        val relatedJobs = topTracks.map { seed ->
            async { discoveryRepository.getRelatedTracks(seed.entityId, limit = 10).getOrNull().orEmpty() }
        }
        val artistDetailsJobs = topArtists.map { seed ->
            async {
                seed to discoveryRepository.getArtistDetails(seed.entityId, seed.displayName).getOrNull()
            }
        }
        val genreJobs = topGenres.map { seed ->
            async {
                val tracks = discoveryRepository.getGenreTracks(seed.displayName, limit = 15)
                    .getOrNull().orEmpty()
                tracks.map { track ->
                    val hasGenre = track.genres.any { it.equals(seed.displayName, ignoreCase = true) }
                    if (hasGenre) track else track.copy(genres = (track.genres + seed.displayName).distinct())
                }
            }
        }

        val resolvedArtistPairs = artistDetailsJobs.awaitAll()
        val seededArtistIds = topArtists.map { it.entityId }.toSet()
        val nowMs = clockMs()

        val directArtistTracks = resolvedArtistPairs.flatMap { (seed, details) ->
            if (details == null) return@flatMap emptyList()
            val inferredGenres = buildList {
                if (details.artist.genre.isNotBlank()) add(details.artist.genre)
                addAll(artistGenresFromSeeds[seed.entityId].orEmpty())
            }.distinctBy { it.lowercase() }
            details.topTracks.map { track ->
                if (track.genres.isNotEmpty() || inferredGenres.isEmpty()) track
                else track.copy(genres = inferredGenres)
            }
        }

        val relatedArtistsWithParent = resolvedArtistPairs
            .flatMap { (seed, details) ->
                if (details == null) return@flatMap emptyList()
                val parentGenres = buildList {
                    if (details.artist.genre.isNotBlank()) add(details.artist.genre)
                    addAll(artistGenresFromSeeds[seed.entityId].orEmpty())
                }.distinctBy { it.lowercase() }
                val parentWeight = positiveLogWeight(seed.score.coerceAtLeast(1)) * recencyWeight(seed.lastUpdatedMs, nowMs)
                details.relatedArtists.map { peer ->
                    Triple(peer, parentGenres, parentWeight * RELATED_ARTIST_AFFINITY_RATIO)
                }
            }
            .filter { (peer, _, _) ->
                peer.id.isNotBlank() &&
                    peer.id !in seededArtistIds &&
                    !noiseFilter.isNoisyArtist(peer, userAllowsSeasonal)
            }
            .distinctBy { it.first.id }
            .take(MAX_RELATED_ARTIST_SEEDS)

        val relatedArtistWeights = relatedArtistsWithParent.associate { (peer, _, weight) -> peer.id to weight }
        val relatedArtistJobs = relatedArtistsWithParent.map { (peer, parentGenres, _) ->
            async {
                val details = discoveryRepository.getArtistDetails(peer.id, peer.name).getOrNull()
                val peerGenres = buildList {
                    if (details?.artist?.genre?.isNotBlank() == true) add(details.artist.genre)
                    if (peer.genre.isNotBlank()) add(peer.genre)
                    addAll(parentGenres)
                }.distinctBy { it.lowercase() }
                details?.topTracks.orEmpty().take(RELATED_ARTIST_TRACK_LIMIT).map { track ->
                    if (track.genres.isNotEmpty() || peerGenres.isEmpty()) track
                    else track.copy(genres = peerGenres)
                }
            }
        }

        val deepCutAlbumJobs = resolvedArtistPairs.take(2).mapNotNull { (seed, details) ->
            val album = details?.albums?.firstOrNull { it.trackCount >= 4 } ?: details?.albums?.firstOrNull()
            if (album == null || album.id.isBlank()) return@mapNotNull null
            val inferredGenres = buildList {
                if (details?.artist?.genre?.isNotBlank() == true) add(details.artist.genre)
                addAll(artistGenresFromSeeds[seed.entityId].orEmpty())
            }.distinctBy { it.lowercase() }
            async {
                discoveryRepository.getAlbumDetails(album.id).getOrNull()?.tracks.orEmpty()
                    .take(6)
                    .map { track ->
                        if (track.genres.isNotEmpty() || inferredGenres.isEmpty()) track
                        else track.copy(genres = inferredGenres)
                    }
            }
        }

        val warmCombined = buildList {
            addAll(directArtistTracks)
            deepCutAlbumJobs.awaitAll().forEach(::addAll)
            relatedArtistJobs.awaitAll().forEach(::addAll)
            relatedJobs.awaitAll().forEach(::addAll)
            genreJobs.awaitAll().forEach(::addAll)
        }
        val withFallbackCharts = if (warmCombined.size < MIN_CANDIDATE_POOL) {
            warmCombined + discoveryRepository.getChartTracks(limit = 20).getOrNull().orEmpty()
        } else {
            warmCombined
        }
        val filtered = coalesceCandidates(withFallbackCharts).filter { candidate ->
            !noiseFilter.isSeasonalNoise(candidate, userAllowsSeasonal) &&
                !(candidate.genres.isNotEmpty() && candidate.genres.all { it.trim().lowercase() in dislikedGenreKeys })
        }
        CandidateBundle(tracks = filtered, relatedArtistWeights = relatedArtistWeights)
    }

    /** Returns `true` when [track] matches the active [eraFilter] release window (or lacks a year). */
    private fun matchesEraFilter(track: Track, eraFilter: RecommendationEraFilter): Boolean {
        if (eraFilter == RecommendationEraFilter.ALL) return true
        val year = track.releaseYear ?: return false
        return when (eraFilter) {
            RecommendationEraFilter.ALL -> true
            RecommendationEraFilter.RECENT -> year >= 2020
            RecommendationEraFilter.MODERN_2010S -> year in 2005..2019
            RecommendationEraFilter.CLASSIC_PRE_2005 -> year < 2005
        }
    }

    /**
     * Merges duplicate [tracks] sharing either the same `id` or `(title, artist)` match key, uniting genre
     * tags and retaining the richest available year, rank, cover URL, and artist/album identifiers.
     */
    internal fun coalesceCandidates(tracks: List<Track>): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        val byId = LinkedHashMap<String, Track>(tracks.size)
        val matchToId = HashMap<String, String>(tracks.size)

        for (track in tracks) {
            if (track.id.isBlank()) continue
            val matchKey = normalizeMatchKey(track.title, track.artist)
            val existingId = if (byId.containsKey(track.id)) track.id else matchToId[matchKey]
            val existing = existingId?.let { byId[it] }
            if (existing == null) {
                byId[track.id] = track
                if (matchKey.isNotEmpty()) matchToId[matchKey] = track.id
            } else {
                val mergedGenres = (existing.genres + track.genres)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase() }
                byId[existing.id] = existing.copy(
                    artistId = existing.artistId.ifBlank { track.artistId },
                    album = existing.album.ifBlank { track.album },
                    albumId = existing.albumId.ifBlank { track.albumId },
                    coverUrl = existing.coverUrl.ifBlank { track.coverUrl },
                    durationSeconds = if (existing.durationSeconds > 0) existing.durationSeconds else track.durationSeconds,
                    genres = mergedGenres,
                    releaseYear = existing.releaseYear ?: track.releaseYear,
                    rank = maxOf(existing.rank, track.rank),
                    isLiked = existing.isLiked || track.isLiked
                )
            }
        }
        return byId.values.toList()
    }

    /**
     * Hydrates recent history IDs, liked/playlist seed track metadata, and saved albums from [libraryRepository].
     */
    private suspend fun hydrateLibraryContext(
        recentPlayedTrackIds: Set<String>,
        seedMetadataTracks: List<Track>
    ): LibraryHydrationResult {
        val repo = libraryRepository ?: return LibraryHydrationResult(recentPlayedTrackIds, seedMetadataTracks)
        return try {
            val historyTracks = repo.observeHistory().first().map { it.track }
            val likedTracks = repo.observeLikedTracks().first()
            val playlistTracks = repo.observePlaylists().first().flatMap { it.tracks }
            val savedAlbums = repo.observeSavedAlbums().first()
            val effectiveRecent = recentPlayedTrackIds.ifEmpty { historyTracks.map { it.id }.toSet() }
            val libraryPool = (likedTracks + playlistTracks + historyTracks).distinctBy { it.id }
            val effectiveSeeds = if (seedMetadataTracks.isNotEmpty()) {
                (seedMetadataTracks + playlistTracks).distinctBy { it.id }
            } else {
                libraryPool
            }
            LibraryHydrationResult(
                recentIds = effectiveRecent,
                seedMetadata = effectiveSeeds,
                savedAlbums = savedAlbums
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            LibraryHydrationResult(recentPlayedTrackIds, seedMetadataTracks)
        }
    }

    /**
     * Merges persisted artist [InterestScore] seeds with implicit library artist affinity up to [MAX_SEED_ITEMS].
     */
    private fun buildEffectiveArtistSeeds(
        allScores: List<InterestScore>,
        snapshot: TasteSignalSnapshot,
        nowMs: Long
    ): List<InterestScore> {
        val persisted = allScores
            .filter { it.entityType == ScoreEntityType.ARTIST && it.score > 0 }
            .sortedByDescending { it.score * recencyWeight(it.lastUpdatedMs, nowMs) }
            .take(MAX_SEED_ITEMS)
        if (persisted.size >= MAX_SEED_ITEMS) return persisted
        val existingIds = persisted.map { it.entityId }.toSet()
        val libraryFill = snapshot.positiveArtistSeeds
            .filter { it.id !in existingIds }
            .take(MAX_SEED_ITEMS - persisted.size)
            .map { seed ->
                InterestScore(
                    entityKey = "artist:${seed.id}",
                    entityType = ScoreEntityType.ARTIST,
                    entityId = seed.id,
                    displayName = seed.name,
                    score = seed.weight.toInt().coerceIn(1, MAX_SCORE),
                    lastUpdatedMs = nowMs
                )
            }
        return persisted + libraryFill
    }

    /**
     * Merges persisted genre [InterestScore] seeds with library-inferred genres up to [MAX_GENRE_SEEDS],
     * excluding always-excluded non-music categories.
     */
    private fun buildEffectiveGenreSeeds(
        allScores: List<InterestScore>,
        snapshot: TasteSignalSnapshot,
        nowMs: Long
    ): List<InterestScore> {
        val persisted = allScores
            .filter {
                it.entityType == ScoreEntityType.GENRE &&
                    it.score > 0 &&
                    !noiseFilter.isExcludedGenre(it.displayName, userAllowsGenre = true)
            }
            .sortedByDescending { it.score * recencyWeight(it.lastUpdatedMs, nowMs) }
            .take(MAX_GENRE_SEEDS)
        if (persisted.size >= MAX_GENRE_SEEDS) return persisted
        val existingKeys = persisted.map { it.entityId.trim().lowercase() }.toSet()
        val libraryFill = snapshot.topPreferredGenres(MAX_GENRE_SEEDS)
            .filter { genre ->
                val key = genre.trim().lowercase()
                key !in existingKeys &&
                    !noiseFilter.isExcludedGenre(genre, userAllowsGenre = snapshot.isLikedGenre(genre))
            }
            .take(MAX_GENRE_SEEDS - persisted.size)
            .map { genre ->
                val key = genre.trim().lowercase()
                InterestScore(
                    entityKey = "genre:$key",
                    entityType = ScoreEntityType.GENRE,
                    entityId = key,
                    displayName = genre,
                    score = (snapshot.positiveGenreScores[key]?.toInt() ?: 1).coerceIn(1, MAX_SCORE),
                    lastUpdatedMs = nowMs
                )
            }
        return persisted + libraryFill
    }

    /**
     * Produces a canonical lowercase `title|artist` deduplication key without mutating inputs.
     */
    private fun normalizeMatchKey(title: String, artist: String): String =
        "${title.trim().lowercase()}|${artist.trim().lowercase()}"

    private suspend fun resolveGenresForTrack(track: Track): List<String> {
        if (track.genres.isNotEmpty()) return track.genres
        return discoveryRepository.getTrackDetails(track.id).getOrNull()?.genres.orEmpty()
    }

    private suspend fun applyGenreDeltaLocked(genres: List<String>, totalDelta: Int) {
        val normalized = genres.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (normalized.isEmpty() || totalDelta == 0) return
        val absPerGenre = maxOf(1, abs(totalDelta) / normalized.size)
        val delta = if (totalDelta > 0) absPerGenre else -absPerGenre
        for (genre in normalized) {
            adjustScoreLocked(ScoreEntityType.GENRE, genre.lowercase(), genre, delta)
        }
    }

    private suspend fun adjustScoreLocked(
        type: ScoreEntityType,
        entityId: String,
        displayName: String,
        delta: Int
    ) {
        val key = buildEntityKey(type, entityId)
        val existing = scoreRepository.getScore(key)
        val currentScore = existing?.score ?: 0
        val nextScore = (currentScore + delta).coerceIn(MIN_SCORE, MAX_SCORE)
        val resolvedName = displayName.takeIf { it.isNotBlank() && it != entityId }
            ?: existing?.displayName
            ?: displayName
        scoreRepository.upsertScore(
            InterestScore(
                entityKey = key,
                entityType = type,
                entityId = entityId,
                displayName = resolvedName,
                score = nextScore,
                lastUpdatedMs = clockMs()
            )
        )
    }

    private suspend fun halveScoreLocked(
        type: ScoreEntityType,
        entityId: String,
        displayName: String
    ) {
        val key = buildEntityKey(type, entityId)
        val existing = scoreRepository.getScore(key)
        val currentScore = existing?.score ?: 0
        val nextScore = (currentScore / 2).coerceIn(MIN_SCORE, MAX_SCORE)
        val resolvedName = displayName.takeIf { it.isNotBlank() } ?: existing?.displayName ?: entityId
        scoreRepository.upsertScore(
            InterestScore(
                entityKey = key,
                entityType = type,
                entityId = entityId,
                displayName = resolvedName,
                score = nextScore,
                lastUpdatedMs = clockMs()
            )
        )
    }

    /**
     * Zeroes out an explicitly disliked entity when its existing score is `<= 5`, or halves higher scores.
     */
    private suspend fun dislikeEntityLocked(
        type: ScoreEntityType,
        entityId: String,
        displayName: String
    ) {
        val key = buildEntityKey(type, entityId)
        val existing = scoreRepository.getScore(key)
        val currentScore = existing?.score ?: 0
        val nextScore = if (currentScore <= DISLIKE_ZERO_THRESHOLD) 0 else (currentScore / 2).coerceIn(MIN_SCORE, MAX_SCORE)
        val resolvedName = displayName.takeIf { it.isNotBlank() } ?: existing?.displayName ?: entityId
        scoreRepository.upsertScore(
            InterestScore(
                entityKey = key,
                entityType = type,
                entityId = entityId,
                displayName = resolvedName,
                score = nextScore,
                lastUpdatedMs = clockMs()
            )
        )
    }

    private data class CandidateBundle(
        val tracks: List<Track>,
        val relatedArtistWeights: Map<String, Double>
    )

    private data class LibraryHydrationResult(
        val recentIds: Set<String>,
        val seedMetadata: List<Track>,
        val savedAlbums: List<Album> = emptyList()
    )

    private fun buildEntityKey(type: ScoreEntityType, entityId: String): String = when (type) {
        ScoreEntityType.TRACK -> "track:$entityId"
        ScoreEntityType.ARTIST -> "artist:$entityId"
        ScoreEntityType.GENRE -> "genre:${entityId.lowercase()}"
    }

    companion object {
        const val MIN_SCORE = 0
        const val MAX_SCORE = 100
        const val EARLY_SKIP_THRESHOLD_MS = 20_000L
        const val ENGAGED_LISTEN_MS = 30_000L
        const val DEEP_LISTEN_MS = 90_000L
        private const val MAX_SEED_ITEMS = 8
        private const val MAX_GENRE_SEEDS = 4
        private const val MAX_RELATED_ARTIST_SEEDS = 8
        private const val RELATED_ARTIST_TRACK_LIMIT = 6
        private const val TASTE_MATCH_ARTIST_COUNT = 4
        private const val MIN_CANDIDATE_POOL = 24
        private const val DISCOVERY_MIX_LIMIT = 12
        private const val MAX_TRACKS_PER_ARTIST = 2
        private const val MAX_TRACKS_PER_GENRE = 4
        private const val SECTION_LIMIT = 10
        private const val DISLIKE_ZERO_THRESHOLD = 5
        private const val LIKED_ARTIST_UNHEARD_BONUS = 0.18
        private const val RELATED_ARTIST_AFFINITY_RATIO = 0.45
        private const val LIBRARY_SEED_WEIGHT_FACTOR = 0.65
        private const val NOVELTY_PENALTY_WEIGHT = 0.22
        private const val NEGATIVE_REPULSION_WEIGHT = 0.45
        private const val POPULARITY_DAMPENING_WEIGHT = 0.08
        private const val MMR_LAMBDA = 0.72
        private const val DISLIKED_PENALTY_WEIGHT = 0.25
        private const val ERA_FEATURE_WEIGHT = 0.35
        private const val POPULARITY_FEATURE_WEIGHT = 0.15
        private const val RECENCY_HALF_LIFE_DAYS = 21.0
        private const val MIN_RECENCY_WEIGHT = 0.25
        private const val MS_PER_DAY = 86_400_000.0
        private val LN_2 = ln(2.0)
        private val LOG_SCALE_DIVISOR = ln(31.0)
        private val LOG_POPULARITY_DIVISOR = ln(1_000_001.0)
    }
}
