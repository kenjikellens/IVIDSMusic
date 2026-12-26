package com.kenjigames.ividsmusic.ui.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.kenjigames.ividsmusic.resources.Res
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.ExperimentalResourceApi

/**
 * Enumerates all 16 supported application locales with their ISO code, native display name,
 * and right-to-left script flag for instant UI relocalization.
 */
enum class SupportedLanguage(
    val code: String,
    val displayName: String,
    val isRtl: Boolean = false
) {
    EN("en", "English"),
    NL("nl", "Nederlands"),
    FR("fr", "Français"),
    DE("de", "Deutsch"),
    ES("es", "Español"),
    PT("pt", "Português"),
    IT("it", "Italiano"),
    ZH("zh", "简体中文"),
    HI("hi", "हिन्दी"),
    AR("ar", "العربية", isRtl = true),
    RU("ru", "Русский"),
    RO("ro", "Română"),
    JA("ja", "日本語"),
    TR("tr", "Türkçe"),
    KO("ko", "한국어"),
    PL("pl", "Polski");

    companion object {
        /**
         * Resolves a persisted language [code] into a [SupportedLanguage], falling back to [EN]
         * when an unknown or blank code is supplied.
         */
        fun fromCode(code: String?): SupportedLanguage =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: EN
    }
}

/**
 * Immutable lookup table of localized strings for the active language, backed by English and
 * built-in Compose UI defaults so missing translation keys never render raw placeholders.
 */
@Immutable
data class AppStrings(
    val language: SupportedLanguage = SupportedLanguage.EN,
    private val entries: Map<String, String> = emptyMap(),
    private val englishFallback: Map<String, String> = emptyMap()
) {
    /**
     * Looks up a localized translation for [key], falling back through English JSON entries
     * and Compose-only defaults before returning the key itself.
     */
    operator fun get(key: String): String =
        entries[key]?.takeIf { it.isNotBlank() }
            ?: englishFallback[key]?.takeIf { it.isNotBlank() }
            ?: COMPOSE_DEFAULT_STRINGS[key]
            ?: key

    /**
     * Resolves a localized template for [key] and substitutes `{placeholder}` tokens supplied in [args].
     */
    fun format(key: String, vararg args: Pair<String, String>): String {
        var resolved = get(key)
        for ((token, value) in args) {
            resolved = resolved.replace("{$token}", value)
        }
        return resolved
    }

    private companion object {
        val COMPOSE_DEFAULT_STRINGS = mapOf(
            "toast_next" to "Playing next: {title}",
            "toast_queue" to "Added to queue: {title}",
            "toast_reduced" to "Reduced recommendations like {title}",
            "toast_sleep" to "Sleep timer paused playback",
            "toast_hidden" to "Hidden {title}",
            "toast_downloading" to "Downloading ({quality}): {title}",
            "toast_added" to "Added to playlist",
            "toast_created" to "Created {title}",
            "toast_updated" to "Playlist updated",
            "toast_deleted" to "Playlist deleted",
            "toast_profile" to "Profile saved",
            "toast_added_to" to "Added to {title}",
            "toast_bulk" to "Queued {count} tracks ({quality})",
            "toast_queued" to "Download queued ({quality})",
            "toast_folder" to "Output folder set to {path}",
            "toast_scanned" to "Scanned {count} offline tracks",
            "toast_removed" to "Deleted offline file",
            "home" to "Home",
            "search" to "Search",
            "library" to "Library",
            "you" to "You",
            "nav_you" to "You",
            "nav_downloader" to "Downloader",
            "settings" to "Settings",
            "your_playlists" to "Your Playlists",
            "create_playlist" to "New playlist",
            "liked_songs" to "Liked Songs",
            "now_playing" to "Now Playing",
            "lyrics" to "Lyrics",
            "lyrics_error" to "Could not load lyrics.",
            "lyrics_follow" to "Back to current line",
            "lyrics_loading" to "Loading lyrics...",
            "lyrics_unavailable" to "No lyrics available for this track.",
            "lyrics_instrumental" to "Instrumental track",
            "song_no_track" to "No song selected",
            "dynamic_tint" to "Dynamic Album Tint",
            "dynamic_tint_desc" to "Subtly tint backgrounds and accents from the active album cover.",
            "data_management" to "Data & Storage",
            "developer_settings" to "Developer Settings",
            "clear_cache" to "Clear Audio Cache",
            "clear_cache_desc" to "Free cached online streaming audio files.",
            "clear_scores" to "Reset Taste Scores",
            "clear_scores_desc" to "Clear personalized local recommendation weights.",
            "reset_defaults" to "Reset Preferences",
            "reset_defaults_desc" to "Restore default UI scale, language, tint, and download bitrate.",
            "saved_offline" to "Saved Offline",
            "storage_used" to "Offline Storage Used",
            "rescan_saved" to "Rescan Folder",
            "play_next" to "Play Next",
            "add_to_queue" to "Add to Queue",
            "add_to_playlist" to "Add to Playlist",
            "saved_albums" to "Saved Albums",
            "year_filter" to "Release Year Range",
            "year_filter_short" to "Year",
            "any_year" to "Any Year",
            "browse_genres" to "Browse genres",
            "trending_now" to "Trending now",
            "top_result" to "Top result",
            "no_results" to "No results found",
            "no_results_hint" to "Try another search term or adjust your filters.",
            "clear_filters" to "Clear filters",
            "nav_you" to "You",
            "album_no_tracks" to "No tracks found for this album.",
            "artist_no_tracks" to "No tracks found for this artist.",
            "view_card" to "Card",
            "view_list" to "List",
            "view_grid" to "Grid",
            "discover_more" to "Discover more",
            "retry" to "Retry",
            "move_track" to "Reorder track",
            "move_up" to "Move Up",
            "move_down" to "Move Down",
            "remove" to "Remove",
            "rename" to "Edit Details",
            "clear_queue" to "Clear queue",
            "clear_queue_desc" to "This will stop playback and remove all tracks from the queue.",
            "confirm" to "Confirm",
            "cancel" to "Cancel",
            "default_quality" to "Default Audio Quality",
            "default_quality_desc" to "Preferred bitrate for offline track downloads.",
            "up_to_date" to "You are on the latest version.",
            "cache_cleared" to "Audio cache cleared.",
            "scores_cleared" to "Recommendation scores reset.",
            "defaults_restored" to "Default preferences restored.",
            "tab_player" to "Player",
            "tab_queue" to "Queue",
            "save_album" to "Save Album",
            "update_available" to "Update Available",
            "update_install" to "Update Now",
            "check_updates_desc" to "A new version of IVIDS Music is ready to download.",
            "update_main_available" to "New Main Build Available",
            "update_main_desc" to "Main branch build ({sha}) is newer than release {release}.",
            "update_opened_browser" to "Update download opened in your browser",
            "error_log" to "Error Log",
            "error_log_empty" to "No errors logged yet.",
            "error_log_count" to "{count} logged entries",
            "copy_all" to "Copy All",
            "copied_to_clipboard" to "Copied to clipboard",
            "clear_log" to "Clear Log",
            "copy" to "Copy",
            "more" to "more",
            "view_queue" to "View queue",
            "taste_quiz_title" to "Interest Test",
            "taste_quiz_cta" to "Take Interest Test",
            "taste_quiz_subtitle" to "Rate genres, artists, and tracks to upgrade your recommendations.",
            "taste_quiz_q_genre" to "Do you enjoy this genre?",
            "taste_quiz_q_artist" to "Do you like this artist?",
            "taste_quiz_q_track" to "How would you rate this track?",
            "taste_quiz_like" to "Like",
            "taste_quiz_neutral" to "Neutral",
            "taste_quiz_dislike" to "Dislike",
            "taste_quiz_skip" to "Skip",
            "taste_quiz_save_finish" to "Save & Upgrade",
            "taste_quiz_progress" to "Question {current} of {total}",
            "taste_quiz_saved_toast" to "Algorithm upgraded with {count} ratings",
            "taste_quiz_preview" to "Preview track",
            "taste_quiz_search_artists_hint" to "Search artists you like...",
            "taste_quiz_seed_artists_label" to "Your favorite artists",
            "taste_quiz_no_artists_found" to "No matching artists found",
            "taste_quiz_remove_seed" to "Remove artist",
            "best_of_artists_more" to "Best of {artist1}, {artist2} & more",
            "picked_for_you" to "Picked for You",
            "not_interested" to "Not interested",
            "era_filter_all" to "All Eras",
            "era_filter_recent" to "2020+",
            "era_filter_modern" to "2005–2019",
            "era_filter_classic" to "Classic (<2005)",
            "offline_mode_banner" to "Offline mode — playing downloaded library",
            "import_as_playlist" to "Import as Playlist",
            "sleep_timer" to "Sleep Timer",
            "sleep_timer_off" to "Off",
            "sleep_timer_track_end" to "End of Track",
            "equalizer" to "Equalizer",
            "eq_flat" to "Flat",
            "eq_bass_boost" to "Bass Boost",
            "eq_vocal_clarity" to "Vocal Clarity",
            "eq_electronic" to "Electronic",
            "eq_rock" to "Rock",
            "eq_late_night" to "Late Night",
            "crossfade" to "Crossfade",
            "off" to "Off",
            "minimize_to_tray" to "Minimize to System Tray on Close",
            "minimize_to_tray_desc" to "Keep music playing in the background when closing the window.",
            "discord_rpc" to "Discord Rich Presence",
            "discord_rpc_desc" to "Show active track status in your local Discord client.",
            "export_backup" to "Export Library Backup",
            "export_backup_desc" to "Save playlists, likes, albums, and taste scores as JSON.",
            "import_backup" to "Import Library Backup",
            "import_backup_desc" to "Restore playlists, likes, and taste scores from JSON.",
            "backup_exported" to "Library backup exported",
            "backup_imported" to "Restored {playlists} playlists & {tracks} tracks",
            "mini_player" to "Mini Player",
            "tray_open" to "Open IVIDS Music",
            "tray_quit" to "Quit",
            "tv_back_confirm_exit" to "Press Back again to exit",
            "tv_search_activate" to "Press OK to type a search",
            "tv_file_picker_unavailable" to "File picker is unavailable on this TV device",
            "tv_menu_actions_hint" to "Hold OK or press Menu for options",
            "tv_open_stage" to "Open TV Player Stage"
        )
    }
}

val LocalStrings = staticCompositionLocalOf { AppStrings() }

/**
 * Loads and hot-swaps the 16 bundled JSON locale dictionaries from Compose Resources (`files/lang/`)
 * and exposes an observable [StateFlow] of [AppStrings] for instant app-wide relocalization.
 */
class LocalizationManager(private val json: Json = Json { ignoreUnknownKeys = true }) {

    private val loadMutex = Mutex()
    private val cache = mutableMapOf<String, Map<String, String>>()
    private val _strings = MutableStateFlow(AppStrings())

    /** Observable active localized string table collected by the root Compose app. */
    val strings: StateFlow<AppStrings> = _strings.asStateFlow()

    /**
     * Loads the baseline English dictionary and switches immediately to [initialLanguageCode].
     * Reuses cached dictionaries cleanly and preserves fallback keys if background resource loading cancels.
     */
    suspend fun initialize(initialLanguageCode: String) {
        loadMutex.withLock {
            val fallback = getOrLoadDictionary(SupportedLanguage.EN.code)
            val target = SupportedLanguage.fromCode(initialLanguageCode)
            val targetMap = getOrLoadDictionary(target.code)
            _strings.value = AppStrings(target, targetMap, fallback)
        }
    }

    /**
     * Hot-swaps the active translation dictionary to [languageCode] without restarting the app.
     * Ensures the baseline English fallback dictionary is loaded before updating [_strings].
     */
    suspend fun setLanguage(languageCode: String) {
        loadMutex.withLock {
            val target = SupportedLanguage.fromCode(languageCode)
            val fallback = getOrLoadDictionary(SupportedLanguage.EN.code)
            val targetMap = getOrLoadDictionary(target.code)
            _strings.value = AppStrings(target, targetMap, fallback)
        }
    }

    /**
     * Returns the cached dictionary for [code] or loads it from disk, caching only non-empty results.
     * Prevents transient IO failures or coroutine cancellations from poisoning [cache] with an empty map.
     */
    private suspend fun getOrLoadDictionary(code: String): Map<String, String> {
        cache[code]?.takeIf { it.isNotEmpty() }?.let { return it }
        val loaded = loadDictionary(code)
        if (loaded.isNotEmpty()) {
            cache[code] = loaded
        }
        return loaded
    }

    /**
     * Reads and parses `files/lang/{code}.json` from Compose Multiplatform resources on IO dispatcher.
     * Rethrows [CancellationException] for structured concurrency and returns an empty map on parse/IO errors.
     */
    @OptIn(ExperimentalResourceApi::class)
    private suspend fun loadDictionary(code: String): Map<String, String> =
        withContext(Dispatchers.IO) {
            try {
                val rawBytes = Res.readBytes("files/lang/$code.json")
                val obj = json.parseToJsonElement(rawBytes.decodeToString()).jsonObject
                obj.mapValues { (_, element) -> element.jsonPrimitive.content }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                emptyMap()
            }
        }
}
