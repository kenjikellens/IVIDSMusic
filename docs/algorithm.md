# IVIDS Music Recommendation Algorithm

`RecommendationEngine` (`core/domain/src/commonMain/kotlin/com/kenjigames/ividsmusic/domain/usecase/RecommendationEngine.kt`) computes personalized recommendations ("For You") and Autoplay Radio queues 100% locally on-device with zero external telemetry.

---

## 1. Local Scoring Rules (`0..100` Clamped)

All scores are stored in SQLDelight's `discovery_scores` table (`SqlScoreRepository`), keyed by `track:<id>`, `artist:<id>`, and `genre:<lowercase-name>`. Mutations are serialized under an internal `Mutex` (`scoreMutex`) and clamped strictly to **`[0, 100]`**.

| User Action | Trigger Condition | Method | Track Delta | Artist Delta | Genre Delta |
|---|---|---|---|---|---|
| **Track Play / Click** | Triggered when playback starts for a track | `recordTrackClick` | `+1` | `+1` | `+1` distributed across track genres (lazy `getTrackDetails` enrichment if genres missing) |
| **Track Completion** | Playback reaches **`>= 90%`** of track duration (for tracks `>= 30s`) or reaches `PlaybackStatus.ENDED` (once per playback session) | `recordTrackCompletion` | `+1` bonus | — | — |
| **Early Skip** | Skipping away between **`0s` and `< 20s`** (`< 20,000 ms`), **only** after playback actually started (`wasPlayingActiveSession \|\| pos > 0`) and **never** on stream/network errors | `recordEarlySkip` | `-1` | — | — |
| **Artist Page Open** | Opening an Artist detail screen | `recordArtistClick` | — | `+1` | — |
| **Like Track** | Tapping Heart (Like) on a track | `recordLikeTrack` | `+3` | `+2` | `+maxOf(1, 2 / genres.size)` per genre |
| **Unlike Track** | Removing Heart (prevents like-spam score inflation) | `recordUnlikeTrack` | `-3` | `-2` | `-maxOf(1, 2 / genres.size)` per genre |
| **Like Artist** | Liking an artist | `recordLikeArtist` | — | `+3` | — |
| **Dislike Track** | Explicit dislike action on a track | `recordDislikeTrack` | Halves score (`score / 2`) | `-2` | `-1` distributed across track genres |
| **Dislike Artist** | Explicit dislike action on an artist | `recordDislikeArtist` | — | Halves score (`score / 2`) | — |
| **Interest Test: Genre** | Icon-only `Like` / `Dislike` (or Skip) in `TasteQuizPage` | `applyTasteQuizAnswers` | — | — | `+4` (`Like`), `score / 2` (`Dislike`) |
| **Interest Test: Artist** | Icon-only `Like` / `Dislike` (or Skip) in `TasteQuizPage` | `applyTasteQuizAnswers` | — | `+5` (`Like`), `score / 2` (`Dislike`) | — |
| **Interest Test: Track (`1–5★`)** | 5-star rating in For You Interest Test (early save allowed) | `applyTasteQuizAnswers` | `5★:+6`, `4★:+3`, `3★:+1`, `2★:-2`, `1★:score/2` | `5★:+3`, `4★:+2`, `2★:-1`, `1★:-2` | `5★:+3`, `4★:+2`, `1★:-1` distributed |

### Listening Time Tracking
- When a track finishes naturally (`handleTrackCompleted`), `preferencesRepository.addListeningSeconds(track.durationSeconds)` increments the listener's local listening minutes shown in `ProfileScreen`.
- Playback session state (`queue`, active index, position) auto-saves every **15 seconds** (`SESSION_AUTOSAVE_INTERVAL_MS = 15_000L`) and on clean shutdown.

---

## 2. Recency Decay & Seed Selection

When building recommendations (`generateRecommendations`), each stored score is weighted by exponential recency decay:

- **Half-life**: `RECENCY_HALF_LIFE_DAYS = 21.0` days (a score from 21 days ago retains `50%` weight).
- **Minimum Floor**: `MIN_RECENCY_WEIGHT = 0.25` (older favorites never decay completely to zero).
- **Top Seeds Selected**:
  - Top **`5`** Tracks (`MAX_SEED_ITEMS = 5`)
  - Top **`5`** Artists (`MAX_SEED_ITEMS = 5`)
  - Top **`3`** Genres (`MAX_GENRE_SEEDS = 3`)
  - Plus **`4`** 1-hop Related Artists (`MAX_RELATED_ARTIST_SEEDS = 4`, fetching up to `5` tracks each)

If both `topTracks` and `topArtists` are empty (e.g., fresh install or after Reset Taste Scores), `hasHistory = false` is returned and `RecommendedScreen` shows the onboarding/empty state.

---

## 3. Candidate Expansion & Metadata Coalescing

1. **Library Hydration**: Loads recent history and liked tracks from `LibraryRepository` so recently played tracks can receive novelty penalties and liked tracks enrich genre/era profile vectors.
2. **Parallel Discovery**: Queries `MusicDiscoveryRepository` in parallel for:
   - Related tracks / radio for top seed tracks
   - Top tracks + `relatedArtists` (1-hop peer expansion) for top seed artists
   - Top charts for top genres and global charts
3. **Metadata Coalescing (`coalesceCandidates`)**: Merges duplicates by exact `id` and canonical `lowercase(title)|lowercase(artist)` key, uniting genre tags and keeping the richest release year, cover artwork, and popularity rank.

---

## 4. Vector Scoring, Penalties & Feed Diversification

Each user profile vector and candidate track vector is compared via **Cosine Similarity**:

- **Logarithmic Score Scaling**: Positive entity scores are compressed via `ln(1 + score) / ln(31)` so a single heavily replayed song cannot drown out broader taste.
- **Era Feature Weight**: `ERA_FEATURE_WEIGHT = 0.35` (release-year decade affinity).
- **Popularity Feature Weight**: `POPULARITY_FEATURE_WEIGHT = 0.15` (log-scaled with `ln(1_000_001)`).
- **Dislike Filtering & Penalty**: Tracks or artists whose recorded score dropped to `0` are filtered out; disliked signals carry `DISLIKED_PENALTY_WEIGHT = 0.25`.
- **Novelty Cooldown**: Recently played **non-liked** tracks receive `-0.22` (`NOVELTY_PENALTY_WEIGHT = 0.22`) to keep the Discovery Mix fresh.

### Output Sections & Caps
| Section | Limit | Diversity Rules |
|---|---|---|
| **Discovery Mix** | `12` tracks | Max `2` tracks per artist (`MAX_TRACKS_PER_ARTIST`), max `4` tracks per primary genre (`MAX_TRACKS_PER_GENRE`) |
| **Genre Fusion** | `10` tracks | Matched to top 1–2 genres, max `2` tracks per artist |
| **Taste Match** | `10` tracks | Matched to top 1–2 artists (`More from X` / `Best of X & Y`) |
| **Autoplay Radio** | Up to `8` tracks | Proactively seeded when `RepeatMode.OFF` and Autoplay Radio is enabled |
