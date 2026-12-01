package com.kenjigames.ividsmusic

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.player.android.AndroidPlaybackService
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import org.koin.android.ext.android.inject
import org.koin.compose.KoinContext
import org.koin.core.context.GlobalContext
import java.io.File

/**
 * Single-Activity Jetpack Compose host for both Android Mobile and Android TV (`mobile` and `tv`
 * flavors) replacing legacy WebView rendering with pure GPU-accelerated native Compose UI.
 */
class MainActivity : ComponentActivity() {

    private val navigator: AppNavigator by inject()
    private val platformBridge: PlatformBridge by inject()
    private var pendingImageCallback: ((String?) -> Unit)? = null
    private var openNowPlayingFromIntent by mutableStateOf(false)
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }
    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val callback = pendingImageCallback
        pendingImageCallback = null
        if (callback == null) return@registerForActivityResult
        if (uri == null) {
            callback(null)
            return@registerForActivityResult
        }
        val savedUri = runCatching {
            filesDir.listFiles { _, name -> name.startsWith("profile_avatar_") }?.forEach { it.delete() }
            val dest = File(filesDir, "profile_avatar_${System.currentTimeMillis()}.jpg")
            contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: return@runCatching null
            Uri.fromFile(dest).toString()
        }.getOrNull()
        callback(savedUri)
    }

    /**
     * Configures edge-to-edge dark system bars, requests notification permission on Android 13+
     * mobile devices, handles notification deep-links, and mounts [IvidsApp].
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        maybeRequestNotificationPermission()
        handleLaunchIntent(intent)
        PlatformBridge.registerImagePicker { callback ->
            pendingImageCallback = callback
            imagePickerLauncher.launch("image/*")
        }

        setContent {
            val backStack by navigator.backStack.collectAsState()
            var nowPlayingExpanded by rememberSaveable { mutableStateOf(false) }

            LaunchedEffect(openNowPlayingFromIntent) {
                if (openNowPlayingFromIntent) {
                    nowPlayingExpanded = true
                    openNowPlayingFromIntent = false
                }
            }

            BackHandler(enabled = nowPlayingExpanded || backStack.size > 1) {
                if (nowPlayingExpanded) {
                    nowPlayingExpanded = false
                } else {
                    navigator.navigateBack()
                }
            }

            KoinContext(context = GlobalContext.get()) {
                IvidsApp(
                    nowPlayingExpanded = nowPlayingExpanded,
                    onNowPlayingExpandedChange = { nowPlayingExpanded = it }
                )
            }
        }
    }

    /**
     * Processes relaunch intents when the user taps the media notification while the activity is
     * already running in `singleTop` mode.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    /**
     * Requests runtime `POST_NOTIFICATIONS` permission on Android 13+ phones/tablets so Media3
     * foreground playback notifications appear in the shade and lockscreen.
     */
    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || platformBridge.isTvDevice) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /**
     * Inspects [launchIntent] for [AndroidPlaybackService.EXTRA_OPEN_NOW_PLAYING] and triggers
     * expanding the Now Playing sheet when launched from the media notification.
     */
    private fun handleLaunchIntent(launchIntent: Intent?) {
        if (launchIntent?.getBooleanExtra(AndroidPlaybackService.EXTRA_OPEN_NOW_PLAYING, false) == true) {
            openNowPlayingFromIntent = true
            launchIntent.removeExtra(AndroidPlaybackService.EXTRA_OPEN_NOW_PLAYING)
        }
    }

    /** Unregisters the Activity image-picker callback on destroy to avoid leaking the activity. */
    override fun onDestroy() {
        PlatformBridge.registerImagePicker(null)
        pendingImageCallback = null
        super.onDestroy()
    }
}
