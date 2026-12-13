package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.Track

/**
 * Pure domain filter suppressing seasonal/holiday releases and non-music catalog noise
 * (`Kids`, `Audiobooks`, `Karaoke`, ambient sleep noise) from quiz decks and recommendations
 * unless the listener's own taste signals explicitly embrace seasonal content.
 */
class CatalogNoiseFilter {

    /**
     * Returns `true` when [track] represents non-music utility audio or seasonal holiday content
     * that should be suppressed when [userAllowsSeasonal] is `false`.
     */
    fun isSeasonalNoise(track: Track, userAllowsSeasonal: Boolean): Boolean {
        val combinedText = listOf(track.title, track.album, track.artist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (isUtilityNoiseText(combinedText)) return true
        if (track.genres.any { isAlwaysExcludedGenre(it) }) return true
        if (userAllowsSeasonal) return false
        return isSeasonalText(combinedText) || track.genres.any { isSeasonalGenre(it) }
    }

    /**
     * Returns `true` when [genreName] is a non-music category or seasonal genre that should be
     * omitted from discovery/quiz prompts unless [userAllowsGenre] is `true`.
     */
    fun isExcludedGenre(genreName: String, userAllowsGenre: Boolean = false): Boolean {
        val trimmed = genreName.trim()
        if (trimmed.isEmpty()) return true
        if (isAlwaysExcludedGenre(trimmed)) return true
        if (userAllowsGenre) return false
        return isSeasonalGenre(trimmed) || isSeasonalText(trimmed)
    }

    /**
     * Returns `true` when [artist] represents a utility/karaoke/kids act or a seasonal holiday act
     * when [userAllowsSeasonal] is `false`.
     */
    fun isNoisyArtist(artist: Artist, userAllowsSeasonal: Boolean): Boolean {
        val combinedText = "${artist.name} ${artist.genre}"
        if (isUtilityNoiseText(combinedText)) return true
        if (artist.genre.isNotBlank() && isAlwaysExcludedGenre(artist.genre)) return true
        if (userAllowsSeasonal) return false
        return isSeasonalText(combinedText) || isSeasonalGenre(artist.genre)
    }

    /**
     * Checks whether [text] contains holiday or Christmas keywords using word-boundary matching
     * to avoid false positives on regular artist names.
     */
    fun isSeasonalText(text: String): Boolean {
        if (text.isBlank()) return false
        return SEASONAL_TEXT_REGEX.containsMatchIn(text.lowercase())
    }

    private fun isUtilityNoiseText(text: String): Boolean {
        if (text.isBlank()) return false
        return UTILITY_NOISE_REGEX.containsMatchIn(text.lowercase())
    }

    private fun isAlwaysExcludedGenre(genreName: String): Boolean =
        genreName.trim().lowercase() in ALWAYS_EXCLUDED_GENRES

    private fun isSeasonalGenre(genreName: String): Boolean =
        genreName.trim().lowercase() in SEASONAL_GENRES

    private companion object {
        val ALWAYS_EXCLUDED_GENRES = setOf(
            "all",
            "tous",
            "kids",
            "children",
            "children's music",
            "kids & family",
            "audiobooks",
            "audio books",
            "spoken word",
            "podcasts",
            "podcast",
            "comedy",
            "karaoke",
            "sleep",
            "sound effects",
            "ringtones"
        )

        val SEASONAL_GENRES = setOf(
            "holiday",
            "holidays",
            "christmas",
            "kerst",
            "seasonal",
            "christian",
            "christian & gospel",
            "gospel",
            "religious"
        )

        val SEASONAL_TEXT_REGEX = Regex(
            """\b(?:christmas|xmas|x-mas|kerst(?:mis|lied|liedjes|feest|muziek)?|noël|joyeux\s+noel|p[eè]re\s+noel|weihnacht\w*|navidad|feliz\s+navidad|santa\s+claus|santa\s+baby|santa\s+tell\s+me|jingle\s+bells|silent\s+night|winter\s+wonderland|white\s+christmas|last\s+christmas|all\s+i\s+want\s+for\s+christmas|driving\s+home\s+for\s+christmas|rockin['’]?\s+around\s+the\s+christmas|rudolph\s+the\s+red|frosty\s+the\s+snowman|holly\s+jolly|sleigh\s+ride|mistletoe|holiday\s+(?:hits|classics|favorites|special|playlist))\b"""
        )

        val UTILITY_NOISE_REGEX = Regex(
            """\b(?:karaoke|lullab(?:y|ies)|white\s+noise|brown\s+noise|pink\s+noise|sleep\s+sounds|rain\s+sounds|sound\s+effects|ringtone)\b"""
        )
    }
}
