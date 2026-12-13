package com.kenjigames.ividsmusic.domain.model

import com.kenjigames.ividsmusic.domain.usecase.CatalogNoiseFilter

/**
 * Immutable taste snapshot unifying persisted [InterestScore] records, local library signals
 * (liked tracks, playlists, saved albums, listening history), and optional in-session quiz answers
 * so both [com.kenjigames.ividsmusic.domain.usecase.BuildTasteQuizUseCase] and
 * [com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine] share one coherent taste view.
 */
class TasteSignalSnapshot private constructor(
    val positiveGenreScores: Map<String, Double>,
    val genreDisplayNames: Map<String, String>,
    val dislikedGenreKeys: Set<String>,
    val positiveArtistSeeds: List<ArtistSeed>,
    val dislikedArtistIds: Set<String>,
    val positiveTrackIds: Set<String>,
    val dislikedTrackIds: Set<String>,
    val libraryTracks: List<Track>,
    private val seasonalAllowed: Boolean
) {
    /** Ranked artist seed candidate combining persistent scores, library affinity, and session likes. */
    data class ArtistSeed(
        val id: String,
        val name: String,
        val weight: Double
    )

    /** Returns `true` when the listener has shown explicit or library interest in seasonal music. */
    fun allowsSeasonalContent(): Boolean = seasonalAllowed

    /** Returns `true` when [genreName] was explicitly disliked either persistently or in-session. */
    fun isDislikedGenre(genreName: String): Boolean =
        genreName.trim().lowercase() in dislikedGenreKeys

    /** Returns `true` when [genreName] already carries a positive persistent or session score. */
    fun isLikedGenre(genreName: String): Boolean =
        (positiveGenreScores[genreName.trim().lowercase()] ?: 0.0) > 0.0

    /** Returns `true` when [artistId] was explicitly disliked persistently or in-session. */
    fun isDislikedArtist(artistId: String): Boolean =
        artistId.isNotBlank() && artistId in dislikedArtistIds

    /** Returns up to [limit] preferred genre display names ordered highest-affinity first. */
    fun topPreferredGenres(limit: Int): List<String> =
        positiveGenreScores.entries
            .filter { (key, weight) -> weight > 0.0 && key !in dislikedGenreKeys }
            .sortedByDescending { it.value }
            .take(limit)
            .map { (key, _) -> genreDisplayNames[key] ?: key.replaceFirstChar { it.uppercase() } }

    /** Returns up to [limit] preferred artist seeds ordered highest-affinity first. */
    fun topPreferredArtists(limit: Int): List<ArtistSeed> =
        positiveArtistSeeds
            .filter { it.id !in dislikedArtistIds && it.weight > 0.0 }
            .take(limit)

    companion object {
        /**
         * Builds a [TasteSignalSnapshot] from stored [scores], local [libraryTracks], [savedAlbums],
         * and virtual [inSessionAnswers] weighted by [recencyWeight] relative to [nowMs].
         */
        fun from(
            scores: List<InterestScore>,
            libraryTracks: List<Track> = emptyList(),
            savedAlbums: List<Album> = emptyList(),
            inSessionAnswers: List<TasteQuizAnswer> = emptyList(),
            nowMs: Long = 0L,
            recencyWeight: (lastUpdatedMs: Long, nowMs: Long) -> Double = { _, _ -> 1.0 },
            noiseFilter: CatalogNoiseFilter = CatalogNoiseFilter()
        ): TasteSignalSnapshot {
            val genreWeights = LinkedHashMap<String, Double>()
            val genreLabels = LinkedHashMap<String, String>()
            val dislikedGenres = LinkedHashSet<String>()
            val artistWeights = LinkedHashMap<String, Double>()
            val artistNames = LinkedHashMap<String, String>()
            val dislikedArtists = LinkedHashSet<String>()
            val likedTracks = LinkedHashSet<String>()
            val dislikedTracks = LinkedHashSet<String>()

            for (entry in scores) {
                val decay = recencyWeight(entry.lastUpdatedMs, nowMs)
                when (entry.entityType) {
                    ScoreEntityType.GENRE -> {
                        val key = entry.entityId.trim().lowercase()
                        if (key.isEmpty()) continue
                        if (entry.displayName.isNotBlank()) genreLabels[key] = entry.displayName.trim()
                        if (entry.score > 0) {
                            genreWeights[key] = (genreWeights[key] ?: 0.0) + entry.score * decay
                        } else if (entry.lastUpdatedMs > 0L) {
                            dislikedGenres += key
                        }
                    }

                    ScoreEntityType.ARTIST -> {
                        val id = entry.entityId.trim()
                        if (id.isEmpty()) continue
                        if (entry.displayName.isNotBlank() && entry.displayName != id) {
                            artistNames[id] = entry.displayName
                        }
                        if (entry.score > 0) {
                            artistWeights[id] = (artistWeights[id] ?: 0.0) + entry.score * decay
                        } else if (entry.lastUpdatedMs > 0L) {
                            dislikedArtists += id
                        }
                    }

                    ScoreEntityType.TRACK -> {
                        val id = entry.entityId.trim()
                        if (id.isEmpty()) continue
                        if (entry.score > 0) {
                            likedTracks += id
                        } else if (entry.lastUpdatedMs > 0L) {
                            dislikedTracks += id
                        }
                    }
                }
            }

            for (track in libraryTracks) {
                val trackWeight = if (track.isLiked) 3.0 else 1.5
                if (track.id.isNotBlank() && track.id !in dislikedTracks) {
                    likedTracks += track.id
                }
                if (track.artistId.isNotBlank() && track.artistId !in dislikedArtists) {
                    artistWeights[track.artistId] = (artistWeights[track.artistId] ?: 0.0) + trackWeight
                    if (track.artist.isNotBlank() && track.artistId !in artistNames) {
                        artistNames[track.artistId] = track.artist
                    }
                }
                val genreBoost = if (track.isLiked) 2.0 else 0.75
                for (rawGenre in track.genres) {
                    val key = rawGenre.trim().lowercase()
                    if (key.isEmpty() || key in dislikedGenres) continue
                    if (key !in genreLabels) genreLabels[key] = rawGenre.trim()
                    genreWeights[key] = (genreWeights[key] ?: 0.0) + genreBoost
                }
            }

            for (album in savedAlbums) {
                if (album.artistId.isNotBlank() && album.artistId !in dislikedArtists) {
                    artistWeights[album.artistId] = (artistWeights[album.artistId] ?: 0.0) + 2.0
                    if (album.artist.isNotBlank() && album.artistId !in artistNames) {
                        artistNames[album.artistId] = album.artist
                    }
                }
            }

            for (answer in inSessionAnswers) {
                when (answer) {
                    is TasteQuizAnswer.GenreAnswer -> {
                        val key = answer.genreName.trim().lowercase()
                        if (key.isEmpty()) continue
                        genreLabels[key] = answer.genreName.trim()
                        when (answer.sentiment) {
                            TasteSentiment.LIKE -> {
                                dislikedGenres.remove(key)
                                genreWeights[key] = (genreWeights[key] ?: 0.0) + 5.0
                            }
                            TasteSentiment.DISLIKE -> {
                                genreWeights.remove(key)
                                dislikedGenres += key
                            }
                        }
                    }

                    is TasteQuizAnswer.ArtistAnswer -> {
                        val id = answer.artist.id.trim()
                        if (id.isEmpty()) continue
                        if (answer.artist.name.isNotBlank()) artistNames[id] = answer.artist.name
                        when (answer.sentiment) {
                            TasteSentiment.LIKE -> {
                                dislikedArtists.remove(id)
                                artistWeights[id] = (artistWeights[id] ?: 0.0) + 6.0
                            }
                            TasteSentiment.DISLIKE -> {
                                artistWeights.remove(id)
                                dislikedArtists += id
                            }
                        }
                    }

                    is TasteQuizAnswer.TrackStarAnswer -> {
                        val track = answer.track
                        if (track.id.isBlank()) continue
                        val stars = answer.clampedStars()
                        if (stars >= 4) {
                            likedTracks += track.id
                            dislikedTracks.remove(track.id)
                            if (track.artistId.isNotBlank()) {
                                dislikedArtists.remove(track.artistId)
                                artistWeights[track.artistId] = (artistWeights[track.artistId] ?: 0.0) + (stars - 2).toDouble()
                                if (track.artist.isNotBlank()) artistNames[track.artistId] = track.artist
                            }
                            for (g in track.genres) {
                                val key = g.trim().lowercase()
                                if (key.isNotEmpty() && key !in dislikedGenres) {
                                    if (key !in genreLabels) genreLabels[key] = g.trim()
                                    genreWeights[key] = (genreWeights[key] ?: 0.0) + (stars - 2).toDouble()
                                }
                            }
                        } else if (stars <= 2) {
                            dislikedTracks += track.id
                            likedTracks.remove(track.id)
                            if (stars == 1 && track.artistId.isNotBlank()) {
                                artistWeights[track.artistId] = ((artistWeights[track.artistId] ?: 0.0) - 2.0).coerceAtLeast(0.0)
                            }
                        }
                    }
                }
            }

            val orderedArtists = artistWeights.entries
                .filter { (id, weight) -> weight > 0.0 && id !in dislikedArtists }
                .sortedByDescending { it.value }
                .map { (id, weight) ->
                    ArtistSeed(id = id, name = artistNames[id] ?: id, weight = weight)
                }

            val seasonalAllowed = genreWeights.keys.any { key ->
                noiseFilter.isSeasonalText(key) || key in setOf("christmas", "holiday", "holidays", "kerst")
            } || libraryTracks.any { track ->
                track.isLiked && noiseFilter.isSeasonalText("${track.title} ${track.album}")
            }

            return TasteSignalSnapshot(
                positiveGenreScores = genreWeights,
                genreDisplayNames = genreLabels,
                dislikedGenreKeys = dislikedGenres,
                positiveArtistSeeds = orderedArtists,
                dislikedArtistIds = dislikedArtists,
                positiveTrackIds = likedTracks,
                dislikedTrackIds = dislikedTracks,
                libraryTracks = libraryTracks,
                seasonalAllowed = seasonalAllowed
            )
        }
    }
}
