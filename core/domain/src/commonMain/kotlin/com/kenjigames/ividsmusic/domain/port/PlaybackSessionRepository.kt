package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.PlaybackSessionSnapshot

/**
 * Local persistence port storing the user's last active queue, index, and playback cursor across restarts.
 */
interface PlaybackSessionRepository {
    /** Loads the last persisted [PlaybackSessionSnapshot], returning `null` if absent or unreadable. */
    suspend fun load(): PlaybackSessionSnapshot?

    /** Persists [snapshot] atomically to local storage without blocking UI state updates. */
    suspend fun save(snapshot: PlaybackSessionSnapshot): AppResult<Unit>

    /** Removes any persisted session snapshot from local storage. */
    suspend fun clear(): AppResult<Unit>
}
