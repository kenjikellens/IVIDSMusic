package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.EqualizerPreset
import com.kenjigames.ividsmusic.domain.model.LayoutMode
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import com.kenjigames.ividsmusic.domain.model.UserPreferences
import com.kenjigames.ividsmusic.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

/**
 * Persistence port for reactive user settings and local listener profile state backed by DataStore Preferences.
 * Maintains zero external network telemetry or account state.
 */
interface PreferencesRepository {
    /** Reactive stream of persisted [UserPreferences] updated immediately on any mutation. */
    val preferences: Flow<UserPreferences>

    /** Reactive stream of the local [UserProfile] including cumulative listening minutes. */
    val profile: Flow<UserProfile>

    /** Persists the preferred offline [AudioQuality] bitrate preset. */
    suspend fun setDownloadQuality(quality: AudioQuality): AppResult<Unit>

    /** Persists UI scale factor clamped safely within `0.75f..1.50f`. */
    suspend fun setUiScale(scale: Float): AppResult<Unit>

    /** Persists active two-letter localization [code] (one of the 16 supported languages). */
    suspend fun setLanguageCode(code: String): AppResult<Unit>

    /** Enables or disables dynamic album-art ambient background tinting. */
    suspend fun setDynamicTintEnabled(enabled: Boolean): AppResult<Unit>

    /** Toggles automatic background update checks and synchronizes [UpdateMode]. */
    suspend fun setAutoUpdateEnabled(enabled: Boolean): AppResult<Unit>

    /** Persists the selected [UpdateMode] and synchronizes `autoUpdateEnabled`. */
    suspend fun setUpdateMode(mode: UpdateMode): AppResult<Unit>

    /** Persists the shell [LayoutMode] override (`AUTO`, `MOBILE`, `DESKTOP`, or `TV`). */
    suspend fun setLayoutMode(mode: LayoutMode): AppResult<Unit>

    /** Updates the local profile [displayName], [bio], and optional [avatarUri]. */
    suspend fun updateProfile(displayName: String, bio: String, avatarUri: String? = null): AppResult<Unit>

    /** Persists normalized playback volume (`0.0f..1.0f`) and mute toggle across app launches. */
    suspend fun setVolumeState(volume: Float, isMuted: Boolean): AppResult<Unit>

    /** Increments cumulative listening duration by [seconds] when positive. */
    suspend fun addListeningSeconds(seconds: Long): AppResult<Unit>

    /** Prepends a non-blank [query] to recent search history (case-insensitive deduplication, capped at 10). */
    suspend fun addRecentSearch(query: String): AppResult<Unit>

    /** Removes a matching [query] from persisted recent search history. */
    suspend fun removeRecentSearch(query: String): AppResult<Unit>

    /** Clears all persisted recent search queries from DataStore. */
    suspend fun clearRecentSearches(): AppResult<Unit>

    /** Enables or disables infinite radio autoplay when the active queue reaches its end. */
    suspend fun setAutoplayEnabled(enabled: Boolean): AppResult<Unit>

    /** Enables or disables minimizing the Desktop window to the Windows system tray when closing (`X`). */
    suspend fun setMinimizeToTrayOnClose(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)

    /** Persists track crossfade duration in seconds (`0..8`). */
    suspend fun setCrossfadeSeconds(seconds: Int): AppResult<Unit> = AppResult.Success(Unit)

    /** Persists the active [EqualizerPreset] selection. */
    suspend fun setEqualizerPreset(preset: EqualizerPreset): AppResult<Unit> = AppResult.Success(Unit)

    /** Enables or disables opt-in Discord Rich Presence updates on Windows Desktop. */
    suspend fun setDiscordRichPresenceEnabled(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)
}
