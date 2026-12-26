package com.kenjigames.ividsmusic.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import com.kenjigames.ividsmusic.domain.model.Track

/**
 * Presentation variants for [TrackItem] encapsulating per-variant UI capabilities such as Like
 * button visibility, 3-dots menu availability, queue reorder controls, duration display, and Home selector options.
 */
enum class TrackDisplayStyle {
    CARD,
    LIST,
    GRID,
    QUEUE;

    /** Returns `true` when this style renders a Like heart toggle button (`LIST` and `GRID`). */
    fun showsLikeButton(): Boolean = this == LIST || this == GRID

    /** Returns `true` when this style exposes a 3-dots overflow / context action menu. */
    fun showsOverflowMenu(): Boolean = this == CARD || this == LIST || this == GRID

    /** Returns `true` when this style renders queue move-up, move-down, and remove controls. */
    fun showsQueueControls(): Boolean = this == QUEUE

    /** Returns `true` when this style renders the track's formatted duration column. */
    fun showsDuration(): Boolean = this == LIST

    /** Returns `true` when this style downloads and navigates to artists directly from its overflow menu. */
    fun showsExtendedOverflowActions(): Boolean = this == LIST || this == GRID

    /** Returns the localization key representing this display style in view-mode switchers. */
    fun labelKey(): String = when (this) {
        CARD -> "view_card"
        GRID -> "view_grid"
        LIST -> "view_list"
        QUEUE -> "tab_queue"
    }

    /** Returns the Material Rounded [ImageVector] icon representing this display style. */
    fun icon(): ImageVector = when (this) {
        CARD -> Icons.Rounded.ViewCarousel
        GRID -> Icons.Rounded.GridView
        LIST -> Icons.AutoMirrored.Rounded.ViewList
        QUEUE -> Icons.AutoMirrored.Rounded.QueueMusic
    }

    companion object {
        /** Ordered presentation modes selectable on Home. */
        fun homeStyles(): List<TrackDisplayStyle> = listOf(CARD, GRID, LIST)
    }
}

/**
 * Immutable presentation state for a single [TrackItem] across card, list, and queue contexts.
 */
@Immutable
data class TrackItemState(
    val track: Track,
    val index: Int? = null,
    val isCurrentlyPlaying: Boolean = false,
    val isLiked: Boolean = track.isLiked,
    val isDownloaded: Boolean = track.isDownloaded,
    val canMoveUp: Boolean = false,
    val canMoveDown: Boolean = false,
    val showArtwork: Boolean = true
)

/**
 * Immutable callback bundle wired into [TrackItem] for playback, queue, library, and navigation.
 */
@Immutable
data class TrackItemActions(
    val onPlay: () -> Unit,
    val onOpenDetails: () -> Unit = {},
    val onPlayNext: () -> Unit = {},
    val onAddToQueue: () -> Unit = {},
    val onAddToPlaylist: (() -> Unit)? = null,
    val onDownload: (() -> Unit)? = null,
    val onToggleLike: (() -> Unit)? = null,
    val onNotInterested: (() -> Unit)? = null,
    val onOpenArtist: (() -> Unit)? = null,
    val onMoveUp: (() -> Unit)? = null,
    val onMoveDown: (() -> Unit)? = null,
    val onRemove: (() -> Unit)? = null
)
