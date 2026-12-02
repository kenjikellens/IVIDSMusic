package com.kenjigames.ividsmusic.domain.model

/**
 * Binary sentiment choice (`LIKE` / `DISLIKE`) used for Genre and Artist taste calibration questions.
 */
enum class TasteSentiment {
    LIKE,
    DISLIKE
}

/**
 * Closed polymorphic hierarchy of interactive questions presented inside the "For You" Interest Test.
 */
sealed interface TasteQuizQuestion {
    /** Stable identifier used to key answers and restore selection when stepping back. */
    val id: String

    /** Asks whether the listener enjoys [genreName], optionally displaying [artworkUrl]. */
    data class GenreQuestion(
        override val id: String,
        val genreName: String,
        val artworkUrl: String? = null
    ) : TasteQuizQuestion

    /** Asks whether the listener enjoys [artist], displaying portrait artwork and fan count. */
    data class ArtistQuestion(
        override val id: String,
        val artist: Artist
    ) : TasteQuizQuestion

    /** Asks the listener to rate [track] on a `1..5` star scale with optional inline playback preview. */
    data class TrackRatingQuestion(
        override val id: String,
        val track: Track
    ) : TasteQuizQuestion
}

/**
 * Closed polymorphic hierarchy of user answers collected during a taste calibration quiz session.
 */
sealed interface TasteQuizAnswer {
    /** Identifier of the [TasteQuizQuestion] answered. */
    val questionId: String

    /** Sentiment response for a [TasteQuizQuestion.GenreQuestion]. */
    data class GenreAnswer(
        override val questionId: String,
        val genreName: String,
        val sentiment: TasteSentiment
    ) : TasteQuizAnswer

    /** Sentiment response for a [TasteQuizQuestion.ArtistQuestion]. */
    data class ArtistAnswer(
        override val questionId: String,
        val artist: Artist,
        val sentiment: TasteSentiment
    ) : TasteQuizAnswer

    /** Star rating response (`1..5`) for a [TasteQuizQuestion.TrackRatingQuestion]. */
    data class TrackStarAnswer(
        override val questionId: String,
        val track: Track,
        val stars: Int
    ) : TasteQuizAnswer {
        /** Returns [stars] clamped strictly to the `1..5` rating scale. */
        fun clampedStars(): Int = stars.coerceIn(1, 5)
    }
}
