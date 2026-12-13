package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import com.kenjigames.ividsmusic.domain.model.TasteSignalSnapshot
import com.kenjigames.ividsmusic.domain.model.Track
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Pure domain vector modeler projecting tracks and listener scores into normalized sparse coordinate
 * spaces, computing exponential recency decay, cosine similarity, and hybrid candidate scores.
 */
class TasteVectorModeler {

    /**
     * Constructs a Euclidean-normalized sparse feature vector over artist, genre, release-era, and popularity axes.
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
     * non-negative weighting, explicit zero-score penalties, recency decay, library seeds, and peer weights.
     */
    fun buildUserProfileVector(
        scores: List<InterestScore>,
        nowMs: Long,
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
        applyEraAndPopularityAxes(userVector, seedTracks)
        return userVector
    }

    /**
     * Builds a negative repulsion vector from explicitly disliked (`score == 0`) artist and genre entries
     * using `artist_` / `genre_` coordinate keys aligned with [createTrackVector].
     */
    fun buildNegativeProfileVector(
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
     * Computes a hybrid relevance score combining positive cosine similarity, negative repulsion,
     * unheard liked-artist discovery bonus, popularity dampening, and recent-play novelty penalty.
     */
    fun scoreCandidate(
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
     * Computes angular cosine similarity (`-1.0..1.0`) between sparse vectors [vectorA] and [vectorB].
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
     * Computes an exponential recency multiplier in `[0.25, 1.0]` with a 21-day half-life relative to [nowMs].
     */
    fun recencyWeight(lastUpdatedMs: Long, nowMs: Long): Double {
        if (lastUpdatedMs <= 0L || nowMs <= lastUpdatedMs) return 1.0
        val ageDays = (nowMs - lastUpdatedMs).toDouble() / MS_PER_DAY
        return exp(-LN_2 * (ageDays / RECENCY_HALF_LIFE_DAYS)).coerceIn(MIN_RECENCY_WEIGHT, 1.0)
    }

    /**
     * Maps positive integer interest scores (`>= 1`) monotonically onto a non-negative logarithmic scale.
     */
    fun positiveLogWeight(score: Int): Double =
        ln(1.0 + score.toDouble()) / LOG_SCALE_DIVISOR

    /** Populates release-era distribution and mean popularity coordinates onto [userVector] from [seedTracks]. */
    private fun applyEraAndPopularityAxes(userVector: MutableMap<String, Double>, seedTracks: List<Track>) {
        if (seedTracks.isEmpty()) return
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

    /** Compresses raw provider rank values logarithmically onto `[0.0, 1.0]` to avoid chart skew. */
    private fun logPopularityWeight(rank: Int): Double =
        (ln(1.0 + rank.coerceAtLeast(0).toDouble()) / LOG_POPULARITY_DIVISOR).coerceIn(0.0, 1.0)

    /** Buckets [year] into one of four release-era feature coordinate keys. */
    private fun releaseYearToEraKey(year: Int): String = when {
        year < 1990 -> "era_classic"
        year < 2005 -> "era_90s_00s"
        year < 2018 -> "era_modern"
        else -> "era_recent"
    }

    companion object {
        const val NEGATIVE_REPULSION_WEIGHT = 0.45
        private const val LIKED_ARTIST_UNHEARD_BONUS = 0.18
        private const val LIBRARY_SEED_WEIGHT_FACTOR = 0.65
        private const val NOVELTY_PENALTY_WEIGHT = 0.22
        private const val POPULARITY_DAMPENING_WEIGHT = 0.08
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
