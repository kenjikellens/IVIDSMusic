package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.ui.components.ToastController

internal sealed interface PlayerNotice {
    data class PlayingNext(val title: String) : PlayerNotice
    data class AddedToQueue(val title: String) : PlayerNotice
    data class Reduced(val title: String) : PlayerNotice
    data object SleepPaused : PlayerNotice
    data class Hidden(val title: String) : PlayerNotice
    data class Downloading(val title: String, val quality: String) : PlayerNotice
    data object AddedToPlaylist : PlayerNotice
}

internal fun ToastController.showNotice(notice: PlayerNotice) {
    when (notice) {
        is PlayerNotice.PlayingNext -> showLocalized("toast_next", "title" to notice.title)
        is PlayerNotice.AddedToQueue -> showLocalized("toast_queue", "title" to notice.title)
        is PlayerNotice.Reduced -> showLocalized("toast_reduced", "title" to notice.title)
        PlayerNotice.SleepPaused -> showLocalized("toast_sleep")
        is PlayerNotice.Hidden -> showLocalized("toast_hidden", "title" to notice.title)
        is PlayerNotice.Downloading -> showLocalized(
            "toast_downloading", "quality" to notice.quality, "title" to notice.title
        )
        PlayerNotice.AddedToPlaylist -> showLocalized("toast_added")
    }
}
