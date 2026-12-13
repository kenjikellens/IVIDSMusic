package com.kenjigames.ividsmusic.domain.usecase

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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/**
 * Pure domain recommendation facade coordinating local interest scoring (`0..100` clamped),
 * [TasteVectorModeler], [CandidateDiscoveryCollector], and [RecommendationDiversifier] with zero telemetry.
 */
class RecommendationEngine(
    private val scoreRepository: ScoreRepository,
    private val discoveryRepository: MusicDiscoveryRepository,
    private val libraryRepository: LibraryRepository? = null,
    private val noiseFilter: CatalogNoiseFilter = CatalogNoiseFilter(),
    private val clockMs: () -> Long
) {
    private val scoreMutex = Mutex()
    private val vectorModeler = TasteVectorModeler()
    private val candidateCollector = CandidateDiscoveryCollector(
        discoveryRepository = discoveryRepository,
        libraryRepository = libraryRepository,
        noiseFilter = noiseFilter,
        vectorModeler = vectorModeler,
        clockMs = clockMs
    )
    private val diversifier = RecommendationDiversifier(
        vectorModeler = vectorModeler,
        normalizeKey = candidateCollector::normalizeMatchKey
    )

    /**
     * Applies listen scoring for clicking a track: `+1` track, `+1` artist, and `+1` distributed across track genres.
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
     */
    suspend fun recordArtistClick(artistId: String, artistName: String) {
        if (artistId.isBlank()) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.ARTIST, artistId, artistName.ifBlank { artistId }, delta = 1)
        }
    }

    /**
     * Applies like scoring for [track]: `+3` to the track, `+2` to its artist, and `+2` distributed across its genres.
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
     * Reverses a prior like boost for [track] (`-3` track, `-2` artist, `-2` genres clamped to `0..100`).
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
     */
    suspend fun recordLikeArtist(artist: Artist) {
        if (artist.id.isBlank()) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.ARTIST, artist.id, artist.name, delta = 3)
        }
    }

    /**
     * Applies dislike penalties for [track]: halves the track's score, subtracts `2` from its artist, and subtracts `1` from genres.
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
     */
    suspend fun recordDislikeArtist(artist: Artist) {
        if (artist.id.isBlank()) return
        scoreMutex.withLock {
            dislikeEntityLocked(ScoreEntityType.ARTIST, artist.id, artist.name)
        }
    }

    /**
     * Marks [track] as permanently "Not Interested", zeroing its track score and persisting a dismissal
     * record without blocking the track's genres for other artists.
     */
    suspend fun recordNotInterested(track: Track) {
        if (track.id.isBlank()) return
        scoreMutex.withLock {
            val now = clockMs()
            val trackKey = buildEntityKey(ScoreEntityType.TRACK, track.id)
            scoreRepository.upsertScore(
                InterestScore(
                    entityKey = trackKey,
                    entityType = ScoreEntityType.TRACK,
                    entityId = track.id,
                    displayName = track.title.ifBlank { track.id },
                    score = 0,
                    lastUpdatedMs = now
                )
            )
            scoreRepository.dismissEntity(trackKey, ScoreEntityType.TRACK, track.id, now)
        }
    }

    /**
     * Marks [artist] as permanently "Not Interested", zeroing its score and persisting a dismissal record.
     */
    suspend fun recordNotInterestedArtist(artist: Artist) {
        if (artist.id.isBlank()) return
        scoreMutex.withLock {
            val now = clockMs()
            val artistKey = buildEntityKey(ScoreEntityType.ARTIST, artist.id)
            scoreRepository.upsertScore(
                InterestScore(
                    entityKey = artistKey,
                    entityType = ScoreEntityType.ARTIST,
                    entityId = artist.id,
                    displayName = artist.name.ifBlank { artist.id },
                    score = 0,
                    lastUpdatedMs = now
                )
            )
            scoreRepository.dismissEntity(artistKey, ScoreEntityType.ARTIST, artist.id, now)
        }
    }

    /**
     * Penalizes [trackId] by `-1` point when skipped earlier than 20 seconds (`listenedMs in 0 until 20_000L`).
     */
    suspend fun recordEarlySkip(trackId: String, listenedMs: Long) {
        if (trackId.isBlank() || listenedMs < 0L || listenedMs >= EARLY_SKIP_THRESHOLD_MS) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, trackId, displayName = trackId, delta = -1)
        }
    }

    /**
     * Penalizes [track] by `-1` point when skipped earlier than 20 seconds while preserving its title.
     */
    suspend fun recordEarlySkip(track: Track, listenedMs: Long) {
        if (track.id.isBlank() || listenedMs < 0L || listenedMs >= EARLY_SKIP_THRESHOLD_MS) return
        scoreMutex.withLock {
            adjustScoreLocked(ScoreEntityType.TRACK, track.id, displayName = track.title.ifBlank { track.id }, delta = -1)
        }
    }

    /**
     * Applies graduated engagement scoring based on [listenedMs] and [totalDurationMs].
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
     * Applies a batch of [TasteQuizAnswer] calibration ratings atomically under [scoreMutex] to update
     * local [ScoreRepository] weights for Genres, Artists, and Tracks.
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
                        applyTrackStarLocked(track, genres, answer.clampedStars())
                        applied++
                    }
                }
            }
        }
        return applied
    }

    /**
     * Generates personalized Discovery Mix, Genre Fusion, and Taste Match rows from local scores,
     * library signals, and remote expansions filtered by [eraFilter].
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
        val hydration = candidateCollector.hydrateLibraryContext(
            recentPlayedTrackIds = recentPlayedTrackIds,
            seedMetadataTracks = seedMetadataTracks
        )
        val snapshot = TasteSignalSnapshot.from(
            scores = allScores,
            libraryTracks = hydration.seedMetadata,
            savedAlbums = hydration.savedAlbums,
            nowMs = nowMs,
            recencyWeight = vectorModeler::recencyWeight,
            noiseFilter = noiseFilter
        )
        val topTracks = allScores
            .filter { it.entityType == ScoreEntityType.TRACK && it.score > 0 }
            .sortedByDescending { it.score * vectorModeler.recencyWeight(it.lastUpdatedMs, nowMs) }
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
            val candidateBundle = candidateCollector.collectCandidates(
                topTracks = topTracks,
                topArtists = topArtists,
                topGenres = topGenres,
                seedMetadata = hydration.seedMetadata,
                userAllowsSeasonal = snapshot.allowsSeasonalContent(),
                dislikedGenreKeys = snapshot.dislikedGenreKeys
            )
            val candidatePool = candidateBundle.tracks
            val trackScoreMap = allScores.filter { it.entityType == ScoreEntityType.TRACK }.associate { it.entityId to it.score }
            val artistScoreMap = allScores.filter { it.entityType == ScoreEntityType.ARTIST }.associate { it.entityId to it.score }
            val likedIds = (hydration.seedMetadata.filter { it.isLiked }.map { it.id } + snapshot.positiveTrackIds).toSet()
            val topArtistIds = topArtists.map { it.entityId }.toSet()

            val seedTracks = candidateCollector.coalesceCandidates(hydration.seedMetadata + candidatePool).filter { track ->
                (trackScoreMap[track.id] ?: 0) > 0 || track.artistId in topArtistIds
            }
            val userVector = vectorModeler.buildUserProfileVector(
                scores = allScores,
                nowMs = nowMs,
                seedTracks = seedTracks,
                relatedArtistWeights = candidateBundle.relatedArtistWeights,
                librarySnapshot = snapshot
            )
            val negativeVector = vectorModeler.buildNegativeProfileVector(allScores, nowMs = nowMs)

            val nonDismissedCandidates = candidatePool.filter { candidate ->
                val recordedTrackScore = trackScoreMap[candidate.id]
                val recordedArtistScore = artistScoreMap[candidate.artistId]
                val notDismissed = "track:${candidate.id}" !in dismissedKeys &&
                    (candidate.artistId.isBlank() || "artist:${candidate.artistId}" !in dismissedKeys)
                val notDislikedTrack = recordedTrackScore == null || recordedTrackScore > 0
                val notDislikedArtist = recordedArtistScore == null || recordedArtistScore > 0
                val notDislikedGenre = candidate.genres.isEmpty() ||
                    candidate.genres.any { it.trim().lowercase() !in snapshot.dislikedGenreKeys }
                notDismissed && notDislikedTrack && notDislikedArtist && notDislikedGenre
            }

            val eraCandidates = nonDismissedCandidates.filter { diversifier.matchesEraFilter(it, eraFilter) }
            val effectivePool = if (eraFilter != RecommendationEraFilter.ALL && eraCandidates.isEmpty()) {
                nonDismissedCandidates.filter { it.releaseYear == null }
            } else {
                eraCandidates
            }

            val scoredEntries = effectivePool
                .map { candidate ->
                    candidate to vectorModeler.scoreCandidate(
                        track = candidate,
                        userVector = userVector,
                        negativeVector = negativeVector,
                        recentIds = hydration.recentIds,
                        likedIds = likedIds,
                        likedArtistIds = topArtistIds,
                        savedTrackIds = savedTrackIds
                    )
                }
                .sortedByDescending { it.second }
            val scoredPool = scoredEntries.map { it.first }

            val discoveryMix = diversifier.rerankWithMmr(scoredEntries, savedTrackIds)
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
                    track.genres.any { genre -> targets.any { target -> genre.lowercase().contains(target) } }
                }
                diversifier.diversifyDiscoveryMix(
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
                diversifier.diversifyDiscoveryMix(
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
     * stored taste vector while excluding [excludedIds], duplicate keys, seasonal noise, and dislikes.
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
            recencyWeight = vectorModeler::recencyWeight,
            noiseFilter = noiseFilter
        )
        val allowSeasonal = snapshot.allowsSeasonalContent()
        val trackScoreMap = allScores.filter { it.entityType == ScoreEntityType.TRACK }.associate { it.entityId to it.score }
        val artistScoreMap = allScores.filter { it.entityType == ScoreEntityType.ARTIST }.associate { it.entityId to it.score }
        val userVector = vectorModeler.buildUserProfileVector(allScores, nowMs = nowMs, seedTracks = listOf(seedTrack))
        val negativeVector = vectorModeler.buildNegativeProfileVector(allScores, nowMs = nowMs)
        val seedVector = vectorModeler.createTrackVector(seedTrack)

        val coalesced = candidateCollector.coalesceCandidates(rawRelated).filter { candidate ->
            candidate.id !in excludedIds &&
                candidateCollector.normalizeMatchKey(candidate.title, candidate.artist) !in excludedMatchKeys &&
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
                val candVec = vectorModeler.createTrackVector(enriched)
                val userSim = vectorModeler.calculateCosineSimilarity(userVector, candVec)
                val seedSim = vectorModeler.calculateCosineSimilarity(seedVector, candVec)
                val negPenalty = if (negativeVector.isEmpty()) 0.0
                else TasteVectorModeler.NEGATIVE_REPULSION_WEIGHT * vectorModeler.calculateCosineSimilarity(negativeVector, candVec)
                enriched to ((0.65 * userSim) + (0.35 * seedSim) - negPenalty)
            }
            .sortedByDescending { it.second }
            .map { it.first }

        return diversifier.diversifyDiscoveryMix(
            candidates = ranked,
            savedTrackIds = excludedIds,
            limit = limit,
            maxPerArtist = MAX_TRACKS_PER_ARTIST,
            maxPerPrimaryGenre = MAX_TRACKS_PER_GENRE
        )
    }

    /** Delegates sparse track vector projection to [TasteVectorModeler]. */
    fun createTrackVector(track: Track): Map<String, Double> = vectorModeler.createTrackVector(track)

    /** Delegates user taste vector projection to [TasteVectorModeler]. */
    fun buildUserProfileVector(
        scores: List<InterestScore>,
        nowMs: Long = clockMs(),
        seedTracks: List<Track> = emptyList(),
        relatedArtistWeights: Map<String, Double> = emptyMap(),
        librarySnapshot: TasteSignalSnapshot? = null
    ): Map<String, Double> = vectorModeler.buildUserProfileVector(
        scores = scores,
        nowMs = nowMs,
        seedTracks = seedTracks,
        relatedArtistWeights = relatedArtistWeights,
        librarySnapshot = librarySnapshot
    )

    /** Delegates exponential recency decay calculation to [TasteVectorModeler]. */
    internal fun recencyWeight(lastUpdatedMs: Long, nowMs: Long): Double =
        vectorModeler.recencyWeight(lastUpdatedMs, nowMs)

    /** Delegates negative repulsion vector construction to [TasteVectorModeler]. */
    internal fun buildNegativeProfileVector(allScores: List<InterestScore>, nowMs: Long): Map<String, Double> =
        vectorModeler.buildNegativeProfileVector(allScores, nowMs)

    /** Delegates hybrid candidate scoring to [TasteVectorModeler]. */
    internal fun scoreCandidate(
        track: Track,
        userVector: Map<String, Double>,
        negativeVector: Map<String, Double>,
        recentIds: Set<String>,
        likedIds: Set<String>,
        likedArtistIds: Set<String> = emptySet(),
        savedTrackIds: Set<String> = emptySet()
    ): Double = vectorModeler.scoreCandidate(
        track = track,
        userVector = userVector,
        negativeVector = negativeVector,
        recentIds = recentIds,
        likedIds = likedIds,
        likedArtistIds = likedArtistIds,
        savedTrackIds = savedTrackIds
    )

    /** Delegates MMR diversification to [RecommendationDiversifier]. */
    internal fun rerankWithMmr(
        scoredCandidates: List<Pair<Track, Double>>,
        savedTrackIds: Set<String>,
        limit: Int = DISCOVERY_MIX_LIMIT,
        maxPerArtist: Int = MAX_TRACKS_PER_ARTIST,
        maxPerPrimaryGenre: Int = MAX_TRACKS_PER_GENRE
    ): List<Track> = diversifier.rerankWithMmr(scoredCandidates, savedTrackIds, limit, maxPerArtist, maxPerPrimaryGenre)

    /** Delegates artist/genre capped diversification to [RecommendationDiversifier]. */
    internal fun diversifyDiscoveryMix(
        candidates: List<Track>,
        savedTrackIds: Set<String>,
        limit: Int = DISCOVERY_MIX_LIMIT,
        maxPerArtist: Int = MAX_TRACKS_PER_ARTIST,
        maxPerPrimaryGenre: Int = MAX_TRACKS_PER_GENRE
    ): List<Track> = diversifier.diversifyDiscoveryMix(candidates, savedTrackIds, limit, maxPerArtist, maxPerPrimaryGenre)

    /** Delegates cosine similarity calculation to [TasteVectorModeler]. */
    fun calculateCosineSimilarity(vectorA: Map<String, Double>, vectorB: Map<String, Double>): Double =
        vectorModeler.calculateCosineSimilarity(vectorA, vectorB)

    /** Delegates candidate coalescing to [CandidateDiscoveryCollector]. */
    internal fun coalesceCandidates(tracks: List<Track>): List<Track> =
        candidateCollector.coalesceCandidates(tracks)

    /** Merges persisted artist [InterestScore] seeds with implicit library artist affinity up to [MAX_SEED_ITEMS]. */
    private fun buildEffectiveArtistSeeds(
        allScores: List<InterestScore>,
        snapshot: TasteSignalSnapshot,
        nowMs: Long
    ): List<InterestScore> {
        val persisted = allScores
            .filter { it.entityType == ScoreEntityType.ARTIST && it.score > 0 }
            .sortedByDescending { it.score * vectorModeler.recencyWeight(it.lastUpdatedMs, nowMs) }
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

    /** Merges persisted genre [InterestScore] seeds with library-inferred genres up to [MAX_GENRE_SEEDS]. */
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
            .sortedByDescending { it.score * vectorModeler.recencyWeight(it.lastUpdatedMs, nowMs) }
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

    /** Applies 1..5 star quiz ratings across track, artist, and genre entries while holding [scoreMutex]. */
    private suspend fun applyTrackStarLocked(track: Track, genres: List<String>, stars: Int) {
        when (stars) {
            5 -> {
                adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = 6)
                if (track.artistId.isNotBlank()) adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 3)
                applyGenreDeltaLocked(genres, totalDelta = 3)
            }
            4 -> {
                adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = 3)
                if (track.artistId.isNotBlank()) adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = 2)
                applyGenreDeltaLocked(genres, totalDelta = 2)
            }
            3 -> adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = 1)
            2 -> {
                adjustScoreLocked(ScoreEntityType.TRACK, track.id, track.title, delta = -2)
                if (track.artistId.isNotBlank()) adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = -1)
            }
            else -> {
                halveScoreLocked(ScoreEntityType.TRACK, track.id, track.title)
                if (track.artistId.isNotBlank()) adjustScoreLocked(ScoreEntityType.ARTIST, track.artistId, track.artist, delta = -2)
                applyGenreDeltaLocked(genres, totalDelta = -1)
            }
        }
    }

    /** Lazily enriches track genre metadata when missing via [MusicDiscoveryRepository.getTrackDetails]. */
    private suspend fun resolveGenresForTrack(track: Track): List<String> {
        if (track.genres.isNotEmpty()) return track.genres
        return discoveryRepository.getTrackDetails(track.id).getOrNull()?.genres.orEmpty()
    }

    /** Distributes [totalDelta] evenly across normalized [genres] while holding [scoreMutex]. */
    private suspend fun applyGenreDeltaLocked(genres: List<String>, totalDelta: Int) {
        val normalized = genres.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (normalized.isEmpty() || totalDelta == 0) return
        val absPerGenre = maxOf(1, abs(totalDelta) / normalized.size)
        val delta = if (totalDelta > 0) absPerGenre else -absPerGenre
        for (genre in normalized) {
            adjustScoreLocked(ScoreEntityType.GENRE, genre.lowercase(), genre, delta)
        }
    }

    /** Mutates a score safely under [scoreMutex]; negative deltas never fabricate a brand-new `0` row for unrated entities. */
    private suspend fun adjustScoreLocked(
        type: ScoreEntityType,
        entityId: String,
        displayName: String,
        delta: Int
    ) {
        val key = buildEntityKey(type, entityId)
        val existing = scoreRepository.getScore(key)
        if (delta < 0 && (existing == null || existing.score <= 0)) return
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

    /** Halves an entity's stored score under [scoreMutex] (`score / 2` clamped to `0..100`). */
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

    /** Zeroes out an explicitly disliked entity when its existing score is `<= 5`, or halves higher scores. */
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

    /** Builds canonical [ScoreRepository] storage keys by [type]. */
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
        private const val TASTE_MATCH_ARTIST_COUNT = 4
        private const val DISCOVERY_MIX_LIMIT = 12
        private const val MAX_TRACKS_PER_ARTIST = 2
        private const val MAX_TRACKS_PER_GENRE = 4
        private const val SECTION_LIMIT = 10
        private const val DISLIKE_ZERO_THRESHOLD = 5
    }
}
