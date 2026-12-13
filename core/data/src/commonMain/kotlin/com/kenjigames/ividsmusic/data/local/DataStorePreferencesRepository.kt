package com.kenjigames.ividsmusic.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.EqualizerPreset
import com.kenjigames.ividsmusic.domain.model.LayoutMode
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import com.kenjigames.ividsmusic.domain.model.UserPreferences
import com.kenjigames.ividsmusic.domain.model.UserProfile
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/**
 * Multiplatform DataStore Preferences implementation of [PreferencesRepository] storing settings and local profile.
 * Also persists optional custom download folder overrides without sending any external telemetry.
 */
class DataStorePreferencesRepository(
    private val dataStore: DataStore<Preferences>
) : PreferencesRepository {

    private val safeData: Flow<Preferences> = dataStore.data.catch { throwable ->
        if (throwable is CancellationException) throw throwable
        emit(emptyPreferences())
    }

    /** Reactive [UserPreferences] flow reflecting quality, UI scale, language, tint, update, and layout settings. */
    override val preferences: Flow<UserPreferences> = safeData.map { prefs ->
        val rawQuality = prefs[KEY_DOWNLOAD_QUALITY] ?: AudioQuality.Q196.kbps
        val rawScale = prefs[KEY_UI_SCALE] ?: DEFAULT_UI_SCALE
        val rawUpdateMode = prefs[KEY_UPDATE_MODE]?.let { name ->
            UpdateMode.entries.firstOrNull { it.name == name }
        } ?: UpdateMode.AUTO
        val rawAutoUpdate = prefs[KEY_AUTO_UPDATE_ENABLED] ?: (rawUpdateMode == UpdateMode.AUTO)
        val rawLayoutMode = prefs[KEY_LAYOUT_MODE]?.let { name ->
            LayoutMode.entries.firstOrNull { it.name == name }
        } ?: LayoutMode.AUTO
        val rawVolume = (prefs[KEY_VOLUME] ?: 1.0f).coerceIn(0f, 1f)
        val rawMuted = prefs[KEY_IS_MUTED] ?: false
        val rawRecent = decodeRecentSearches(prefs[KEY_RECENT_SEARCHES])
        val rawAutoplay = prefs[KEY_AUTOPLAY_ENABLED] ?: true
        val rawTrayClose = prefs[KEY_MINIMIZE_TO_TRAY] ?: true
        val rawCrossfade = (prefs[KEY_CROSSFADE_SECONDS] ?: 0).coerceIn(0, MAX_CROSSFADE_SECONDS)
        val rawEq = prefs[KEY_EQUALIZER_PRESET]?.let { name ->
            EqualizerPreset.entries.firstOrNull { it.name == name }
        } ?: EqualizerPreset.FLAT
        val rawDiscord = prefs[KEY_DISCORD_RPC_ENABLED] ?: false

        UserPreferences(
            downloadQuality = AudioQuality.fromKbps(rawQuality),
            uiScale = clampScale(rawScale),
            languageCode = prefs[KEY_LANGUAGE_CODE]?.takeIf { it.isNotBlank() } ?: DEFAULT_LANGUAGE_CODE,
            dynamicTintEnabled = prefs[KEY_DYNAMIC_TINT_ENABLED] ?: true,
            autoUpdateEnabled = rawAutoUpdate,
            updateMode = rawUpdateMode,
            layoutMode = rawLayoutMode,
            volume = rawVolume,
            isMuted = rawMuted,
            recentSearches = rawRecent,
            autoplayEnabled = rawAutoplay,
            minimizeToTrayOnClose = rawTrayClose,
            crossfadeSeconds = rawCrossfade,
            equalizerPreset = rawEq,
            discordRichPresenceEnabled = rawDiscord
        )
    }

    /** Reactive [UserProfile] flow holding local display name, bio, avatar URI, and listening time. */
    override val profile: Flow<UserProfile> = safeData.map { prefs ->
        UserProfile(
            displayName = prefs[KEY_PROFILE_NAME]?.takeIf { it.isNotBlank() } ?: DEFAULT_DISPLAY_NAME,
            bio = prefs[KEY_PROFILE_BIO] ?: "",
            totalListeningSeconds = (prefs[KEY_LISTENING_SECONDS] ?: 0L).coerceAtLeast(0L),
            avatarUri = prefs[KEY_PROFILE_AVATAR]?.takeIf { it.isNotBlank() } ?: ""
        )
    }

    /** Persists the preferred offline [AudioQuality] bitrate into DataStore. */
    override suspend fun setDownloadQuality(quality: AudioQuality): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_DOWNLOAD_QUALITY] = quality.kbps
    }

    /** Persists UI scale factor clamped within `0.75f..1.50f` rounded to 5% increments. */
    override suspend fun setUiScale(scale: Float): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_UI_SCALE] = clampScale(scale)
    }

    /** Persists active localization language [code] after trimming whitespace. */
    override suspend fun setLanguageCode(code: String): AppResult<Unit> {
        val normalized = code.trim().lowercase()
        if (normalized.isEmpty()) {
            return AppResult.Failure(DomainError.Validation("Language code cannot be blank"))
        }
        return editPrefs { prefs -> prefs[KEY_LANGUAGE_CODE] = normalized }
    }

    /** Enables or disables dynamic album-art ambient tinting in DataStore. */
    override suspend fun setDynamicTintEnabled(enabled: Boolean): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_DYNAMIC_TINT_ENABLED] = enabled
    }

    /** Updates auto-update flag and aligns [UpdateMode] between `AUTO` and `MANUAL`. */
    override suspend fun setAutoUpdateEnabled(enabled: Boolean): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_AUTO_UPDATE_ENABLED] = enabled
        val existing = prefs[KEY_UPDATE_MODE]?.let { name -> UpdateMode.entries.firstOrNull { it.name == name } }
        val nextMode = when {
            enabled -> UpdateMode.AUTO
            existing == UpdateMode.OFF || existing == UpdateMode.DEVELOPER -> existing
            else -> UpdateMode.MANUAL
        }
        prefs[KEY_UPDATE_MODE] = nextMode.name
    }

    /** Persists [UpdateMode] and synchronizes `autoUpdateEnabled` accordingly. */
    override suspend fun setUpdateMode(mode: UpdateMode): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_UPDATE_MODE] = mode.name
        prefs[KEY_AUTO_UPDATE_ENABLED] = (mode == UpdateMode.AUTO)
    }

    /** Persists the shell [LayoutMode] preference in DataStore. */
    override suspend fun setLayoutMode(mode: LayoutMode): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_LAYOUT_MODE] = mode.name
    }

    /** Updates local profile [displayName] (max 30 chars), [bio] (max 120 chars), and optional [avatarUri]. */
    override suspend fun updateProfile(displayName: String, bio: String, avatarUri: String?): AppResult<Unit> {
        val cleanName = displayName.trim().take(MAX_NAME_LENGTH).ifEmpty { DEFAULT_DISPLAY_NAME }
        val cleanBio = bio.trim().take(MAX_BIO_LENGTH)
        return editPrefs { prefs ->
            prefs[KEY_PROFILE_NAME] = cleanName
            prefs[KEY_PROFILE_BIO] = cleanBio
            if (avatarUri != null) {
                val cleanAvatar = avatarUri.trim()
                if (cleanAvatar.isEmpty()) prefs.remove(KEY_PROFILE_AVATAR) else prefs[KEY_PROFILE_AVATAR] = cleanAvatar
            }
        }
    }

    /** Persists normalized playback volume (`0.0f..1.0f`) and mute flag into DataStore. */
    override suspend fun setVolumeState(volume: Float, isMuted: Boolean): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_VOLUME] = volume.coerceIn(0f, 1f)
        prefs[KEY_IS_MUTED] = isMuted
    }

    /** Reads epoch millis of the last `yt-dlp.exe` release check, or `0L` if never checked. */
    suspend fun getLastYtDlpCheckMs(): Long =
        (safeData.first()[KEY_YTDLP_LAST_CHECK_MS] ?: 0L).coerceAtLeast(0L)

    /** Persists epoch millis of the most recent `yt-dlp.exe` release check. */
    suspend fun setLastYtDlpCheckMs(timestampMs: Long): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_YTDLP_LAST_CHECK_MS] = timestampMs.coerceAtLeast(0L)
    }

    /** Increments cumulative listening duration by [seconds] when strictly positive. */
    override suspend fun addListeningSeconds(seconds: Long): AppResult<Unit> {
        if (seconds <= 0L) return AppResult.Success(Unit)
        return editPrefs { prefs ->
            val current = (prefs[KEY_LISTENING_SECONDS] ?: 0L).coerceAtLeast(0L)
            prefs[KEY_LISTENING_SECONDS] = current + seconds
        }
    }

    /** Prepends [query] to persisted recent searches with case-insensitive deduplication, capped at 10 items. */
    override suspend fun addRecentSearch(query: String): AppResult<Unit> {
        val clean = query.trim().replace(RECENT_SEARCH_DELIMITER, ' ')
        if (clean.isEmpty()) return AppResult.Success(Unit)
        return editPrefs { prefs ->
            val existing = decodeRecentSearches(prefs[KEY_RECENT_SEARCHES])
            val updated = (listOf(clean) + existing.filterNot { it.equals(clean, ignoreCase = true) })
                .take(MAX_RECENT_SEARCHES)
            prefs[KEY_RECENT_SEARCHES] = updated.joinToString(RECENT_SEARCH_DELIMITER.toString())
        }
    }

    /** Removes any recent search matching [query] (case-insensitive) from DataStore. */
    override suspend fun removeRecentSearch(query: String): AppResult<Unit> {
        val clean = query.trim()
        if (clean.isEmpty()) return AppResult.Success(Unit)
        return editPrefs { prefs ->
            val updated = decodeRecentSearches(prefs[KEY_RECENT_SEARCHES])
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[KEY_RECENT_SEARCHES] = updated.joinToString(RECENT_SEARCH_DELIMITER.toString())
        }
    }

    /** Clears all persisted recent search history entries from DataStore. */
    override suspend fun clearRecentSearches(): AppResult<Unit> = editPrefs { prefs ->
        prefs.remove(KEY_RECENT_SEARCHES)
    }

    /** Persists whether infinite recommendation radio autoplay is enabled when the queue ends. */
    override suspend fun setAutoplayEnabled(enabled: Boolean): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_AUTOPLAY_ENABLED] = enabled
    }

    /** Persists whether closing the Desktop window hides it to the Windows system tray. */
    override suspend fun setMinimizeToTrayOnClose(enabled: Boolean): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_MINIMIZE_TO_TRAY] = enabled
    }

    /** Persists smooth track crossfade duration clamped to `0..8` seconds. */
    override suspend fun setCrossfadeSeconds(seconds: Int): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_CROSSFADE_SECONDS] = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS)
    }

    /** Persists the selected multi-band [EqualizerPreset] in DataStore. */
    override suspend fun setEqualizerPreset(preset: EqualizerPreset): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_EQUALIZER_PRESET] = preset.name
    }

    /** Persists opt-in Discord Rich Presence visibility on Windows Desktop. */
    override suspend fun setDiscordRichPresenceEnabled(enabled: Boolean): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_DISCORD_RPC_ENABLED] = enabled
    }

    /** Reads any user-configured custom offline save directory path persisted in DataStore, or `null`. */
    suspend fun getCustomSaveDirectory(): String? =
        safeData.first()[KEY_CUSTOM_SAVE_DIR]?.takeIf { it.isNotBlank() }

    /** Persists a custom offline save directory override [path] in DataStore. */
    suspend fun setCustomSaveDirectory(path: String): AppResult<Unit> = editPrefs { prefs ->
        prefs[KEY_CUSTOM_SAVE_DIR] = path
    }

    private suspend inline fun editPrefs(
        crossinline block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit
    ): AppResult<Unit> = try {
        dataStore.edit { prefs -> block(prefs) }
        AppResult.Success(Unit)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        AppResult.Failure(DomainError.Storage(error.message ?: "Failed to update DataStore preferences"))
    }

    private fun clampScale(raw: Float): Float {
        val clamped = raw.coerceIn(MIN_UI_SCALE, MAX_UI_SCALE)
        return (clamped * 20f).roundToInt() / 20f
    }

    /** Splits serialized recent search string on the unit-separator delimiter into non-blank queries. */
    private fun decodeRecentSearches(raw: String?): List<String> =
        raw.orEmpty()
            .split(RECENT_SEARCH_DELIMITER)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(MAX_RECENT_SEARCHES)

    companion object {
        const val MIN_UI_SCALE = 0.75f
        const val MAX_UI_SCALE = 1.50f
        const val DEFAULT_UI_SCALE = 1.0f
        const val DEFAULT_LANGUAGE_CODE = "en"
        const val DEFAULT_DISPLAY_NAME = "Listener"
        private const val MAX_NAME_LENGTH = 30
        private const val MAX_BIO_LENGTH = 120
        private const val MAX_RECENT_SEARCHES = 10
        private const val MAX_CROSSFADE_SECONDS = 8
        private const val RECENT_SEARCH_DELIMITER = '\u001F'

        private val KEY_DOWNLOAD_QUALITY = intPreferencesKey("download_quality_kbps")
        private val KEY_UI_SCALE = floatPreferencesKey("ui_scale_factor")
        private val KEY_LANGUAGE_CODE = stringPreferencesKey("language_code")
        private val KEY_DYNAMIC_TINT_ENABLED = booleanPreferencesKey("dynamic_tint_enabled")
        private val KEY_AUTO_UPDATE_ENABLED = booleanPreferencesKey("auto_update_enabled")
        private val KEY_UPDATE_MODE = stringPreferencesKey("update_mode")
        private val KEY_LAYOUT_MODE = stringPreferencesKey("layout_mode")
        private val KEY_PROFILE_NAME = stringPreferencesKey("profile_display_name")
        private val KEY_PROFILE_BIO = stringPreferencesKey("profile_bio")
        private val KEY_PROFILE_AVATAR = stringPreferencesKey("profile_avatar_uri")
        private val KEY_LISTENING_SECONDS = longPreferencesKey("total_listening_seconds")
        private val KEY_CUSTOM_SAVE_DIR = stringPreferencesKey("custom_save_directory")
        private val KEY_VOLUME = floatPreferencesKey("playback_volume")
        private val KEY_IS_MUTED = booleanPreferencesKey("playback_muted")
        private val KEY_YTDLP_LAST_CHECK_MS = longPreferencesKey("ytdlp_last_check_ms")
        private val KEY_RECENT_SEARCHES = stringPreferencesKey("recent_search_queries")
        private val KEY_AUTOPLAY_ENABLED = booleanPreferencesKey("autoplay_enabled")
        private val KEY_MINIMIZE_TO_TRAY = booleanPreferencesKey("minimize_to_tray_on_close")
        private val KEY_CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        private val KEY_EQUALIZER_PRESET = stringPreferencesKey("equalizer_preset")
        private val KEY_DISCORD_RPC_ENABLED = booleanPreferencesKey("discord_rpc_enabled")
    }
}
