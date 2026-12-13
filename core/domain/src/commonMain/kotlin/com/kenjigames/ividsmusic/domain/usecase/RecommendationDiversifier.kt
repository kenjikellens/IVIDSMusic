package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.RecommendationEraFilter
import com.kenjigames.ividsmusic.domain.model.Track

/**
 * Pure domain feed diversifier enforcing Maximal Marginal Relevance (`lambda = 0.72`), per-artist
 * and per-genre caps, duplicate removal, and release-era filtering.
 */
class RecommendationDiversifier(
    private val vectorModeler: TasteVectorModeler,
    private val normalizeKey: (title: String, artist: String) -> String
) {

    /**
     * Returns `true` when [track] falls within the requested [eraFilter] release window.
     */
    fun matchesEraFilter(track: Track, eraFilter: RecommendationEraFilter): Boolean {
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
     * Re-ranks [scoredCandidates] using Maximal Marginal Relevance while enforcing per-artist and
     * per-genre diversity caps and excluding [savedTrackIds].
     */
    fun rerankWithMmr(
        scoredCandidates: List<Pair<Track, Double>>,
        savedTrackIds: Set<String>,
        limit: Int = DISCOVERY_MIX_LIMIT,
        maxPerArtist: Int = MAX_TRACKS_PER_ARTIST,
        maxPerPrimaryGenre: Int = MAX_TRACKS_PER_GENRE
    ): List<Track> {
        val eligible = scoredCandidates
            .filterNot { it.first.id in savedTrackIds }
            .distinctBy { normalizeKey(it.first.title, it.first.artist) }
        if (eligible.isEmpty() || limit <= 0) return emptyList()

        val remaining = eligible.map { (track, score) ->
            Triple(track, score, vectorModeler.createTrackVector(track))
        }.toMutableList()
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
                    else selected.maxOf { (_, selVec) -> vectorModeler.calculateCosineSimilarity(vec, selVec) }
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
     * Builds a diversified shelf from ranked [candidates], excluding [savedTrackIds] and capping
     * tracks per artist and per primary genre before filling remaining slots.
     */
    fun diversifyDiscoveryMix(
        candidates: List<Track>,
        savedTrackIds: Set<String>,
        limit: Int = DISCOVERY_MIX_LIMIT,
        maxPerArtist: Int = MAX_TRACKS_PER_ARTIST,
        maxPerPrimaryGenre: Int = MAX_TRACKS_PER_GENRE
    ): List<Track> {
        val eligible = candidates
            .filterNot { it.id in savedTrackIds }
            .distinctBy { normalizeKey(it.title, it.artist) }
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

    private companion object {
        const val DISCOVERY_MIX_LIMIT = 12
        const val MAX_TRACKS_PER_ARTIST = 2
        const val MAX_TRACKS_PER_GENRE = 4
        const val MMR_LAMBDA = 0.72
    }
}
