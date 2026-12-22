package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens

/**
 * Shared borderless media artwork container rendering [artworkUrl] via [IvidsArtworkImage]
 * with centered vinyl loading feedback, optional [shape], and optional overlay slot.
 */
@Composable
fun MediaArtworkBox(
    artworkUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isCircular: Boolean = false,
    shape: Shape = if (isCircular) CircleShape else RoundedCornerShape(10.dp),
    placeholderIconSize: Dp = 24.dp,
    loaderSize: Dp = (placeholderIconSize * 1.1f).coerceIn(20.dp, 42.dp),
    backgroundColor: Color = IvidsColorTokens.GlassSurface,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        IvidsArtworkImage(
            artworkUrl = artworkUrl,
            contentDescription = contentDescription,
            loaderSize = loaderSize,
            fallbackIcon = if (isCircular) Icons.Rounded.Person else Icons.Rounded.MusicNote,
            fallbackIconSize = placeholderIconSize,
            modifier = Modifier.fillMaxSize()
        )
        overlay()
    }
}
