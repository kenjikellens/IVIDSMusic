# IVIDS Music Recommendation Algorithm

`RecommendationEngine` (`core/domain/src/commonMain/kotlin/com/kenjigames/ividsmusic/domain/usecase/RecommendationEngine.kt`) computes personalized recommendations and autoplay radio queues strictly on-device with zero external telemetry.

## Local Scoring Rules

Scores are persisted in SQLDelight's `discovery_scores` table (`SqlScoreRepository`), serialized via an internal `Mutex` (`scoreMutex`) to prevent lost concurrent updates, and clamped strictly to `[0, 100]`:

| User Action | Method | Score Delta | Target Type |
|---|---|---|---|
| **Track Click** | `recordTrackClick` | `+1` | Track, Artist & Genres |
| **Track Completion (>90%)** | `recordTrackCompletion` | `+1` bonus | Track |
| **Artist Click** | `recordArtistClick` | `+1` | Artist |
| **Like Track** | `recordLikeTrack` | `+3` track, `+2` artist, `+maxOf(1, 2 / genres.size)` per genre | Track, Artist & Genres |
| **Unlike Track** | `recordUnlikeTrack` | `-3` track, `-2` artist, `-maxOf(1, 2 / genres.size)` per genre | Track, Artist & Genres |
| **Like Artist** | `recordLikeArtist` | `+3` | Artist |
| **Dislike Track** | `recordDislikeTrack` | `score / 2` track, `-2` artist, `-1` genres | Track, Artist, Genres |
| **Dislike Artist** | `recordDislikeArtist` | `score / 2` | Artist |
| **Early Skip (<20s)** | `recordEarlySkip` | `-1` (only after playback starts; skips errored streams) | Track |

## Feed & Autoplay Radio Generation

1. **Top Interests & Library Seed Hydration**: Selects the user's top-scoring tracks (`3-5`), artists (`3-5`), and top `3` genres weighted by a 21-day half-life recency decay (`recencyWeight`), hydrated with recent history and liked track metadata.
2. **Parallel Expansion & 1-Hop Related Artists**: Queries `MusicDiscoveryRepository` in parallel for track radio, artist top tracks + `relatedArtists` (1-hop peer artist top tracks), genre charts, and global charts.
3. **Metadata Coalescing**: `coalesceCandidates` merges duplicate candidates by `id` and `(title, artist)` match key while uniting genre tags and retaining the richest release year, cover, and rank so genre-less chart rows never shadow genre-enriched rows.
4. **Cosine Similarity Ranking, Novelty & Diversity**: Maps positive scores logarithmically, scales popularity logarithmically, filters out explicitly disliked (`score == 0`) tracks and artists, applies a novelty cooldown to recently played non-liked tracks, and diversifies **Discovery Mix**, **Genre Fusion**, **Taste Match**, and **Autoplay Radio** (`rankAutoplayCandidates`) with per-artist and genre caps.
