package com.kenjigames.ividsmusic.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens

private val GROOVE_FACTORS = floatArrayOf(0.88f, 0.77f, 0.66f, 0.55f, 0.45f)

/**
 * Unified spinning vinyl record loader rendered on Canvas across buffering play controls and
 * screen loading states with pressed micro-grooves, studio light sheen, and pulsing center label.
 */
@Composable
fun IvidsVinylLoader(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    centerLabelColor: Color = IvidsColorTokens.PrimaryCyan,
    discColor: Color = Color(0xFF141414),
    grooveColor: Color = Color(0x34FFFFFF)
) {
    val transition = rememberInfiniteTransition(label = "VinylLoaderSpin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "VinylRotation"
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "VinylPulse"
    )

    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val grooveStroke = (radius * 0.042f).coerceAtLeast(0.9f)

        // Base vinyl disc and subtle studio conical reflection
        drawCircle(color = discColor, radius = radius, center = center)
        drawCircle(
            brush = Brush.sweepGradient(
                0.00f to Color.Transparent,
                0.10f to Color(0x16FFFFFF),
                0.22f to Color.Transparent,
                0.50f to Color.Transparent,
                0.60f to Color(0x14FFFFFF),
                0.72f to Color.Transparent,
                1.00f to Color.Transparent,
                center = center
            ),
            radius = radius * 0.96f,
            center = center
        )

        // Rotating grooves, specular arcs, and center label index mark
        rotate(degrees = angle, pivot = center) {
            drawCircle(
                color = grooveColor.copy(alpha = 0.28f),
                radius = radius - grooveStroke * 0.5f,
                center = center,
                style = Stroke(width = grooveStroke)
            )
            GROOVE_FACTORS.forEachIndexed { idx, factor ->
                val ringAlpha = if (idx % 2 == 0) 0.22f else 0.13f
                drawCircle(
                    color = grooveColor.copy(alpha = ringAlpha),
                    radius = radius * factor,
                    center = center,
                    style = Stroke(width = grooveStroke * 0.8f)
                )
            }

            val outerArcR = radius * 0.78f
            drawArc(
                color = IvidsColorTokens.ChalkInk.copy(alpha = 0.32f),
                startAngle = 12f,
                sweepAngle = 48f,
                useCenter = false,
                topLeft = Offset(center.x - outerArcR, center.y - outerArcR),
                size = Size(outerArcR * 2f, outerArcR * 2f),
                style = Stroke(width = grooveStroke * 1.25f, cap = StrokeCap.Round)
            )
            drawArc(
                color = IvidsColorTokens.ChalkInk.copy(alpha = 0.24f),
                startAngle = 192f,
                sweepAngle = 48f,
                useCenter = false,
                topLeft = Offset(center.x - outerArcR, center.y - outerArcR),
                size = Size(outerArcR * 2f, outerArcR * 2f),
                style = Stroke(width = grooveStroke * 1.25f, cap = StrokeCap.Round)
            )

            // Soft breathing cyan halo + crisp center label
            val labelRadius = radius * 0.34f
            drawCircle(
                color = centerLabelColor.copy(alpha = 0.14f + 0.10f * pulse),
                radius = labelRadius * (1.16f + 0.08f * pulse),
                center = center
            )
            drawCircle(color = centerLabelColor, radius = labelRadius, center = center)

            // Subtle label index dot so rotation remains clearly readable at small button sizes
            val dotRadius = (radius * 0.045f).coerceAtLeast(1.1f)
            drawCircle(
                color = discColor.copy(alpha = 0.72f),
                radius = dotRadius,
                center = Offset(center.x + labelRadius * 0.62f, center.y)
            )

            // Spindle hole
            drawCircle(color = discColor, radius = (radius * 0.105f).coerceAtLeast(1.5f), center = center)
        }
    }
}

/**
 * Polymorphic visual strategy selecting between the media-only [Vinyl] record loader and the general [Spinner] arc loader.
 * Encapsulates rendering inside [Render] so [IvidsLoadingIndicator] and callers stay free of loader type branching.
 */
@Immutable
sealed interface IvidsLoaderStyle {

    /**
     * Renders this loader style inside Compose using the given [modifier].
     */
    @Composable
    fun Render(modifier: Modifier)

    /**
     * Spinning vinyl record loader reserved strictly for artwork loading and audio player buffering.
     */
    data class Vinyl(val size: Dp = 36.dp) : IvidsLoaderStyle {
        /**
         * Draws [IvidsVinylLoader] with [size].
         */
        @Composable
        override fun Render(modifier: Modifier) {
            IvidsVinylLoader(size = size, modifier = modifier)
        }
    }

    /**
     * Rotating circular arc spinner reserved for page loads, editorial metadata, lyrics, pagination, and utility actions.
     */
    data class Spinner(
        val size: Dp = 24.dp,
        val strokeWidth: Dp = 2.5.dp,
        val color: Color = IvidsColorTokens.ChalkInk,
        val trackColor: Color = IvidsColorTokens.ChalkInk.copy(alpha = 0.16f)
    ) : IvidsLoaderStyle {
        /**
         * Draws [IvidsSpinnerLoader] with configured [size], [strokeWidth], [color], and [trackColor].
         */
        @Composable
        override fun Render(modifier: Modifier) {
            IvidsSpinnerLoader(
                size = size,
                strokeWidth = strokeWidth,
                color = color,
                trackColor = trackColor,
                modifier = modifier
            )
        }
    }
}

/**
 * Spatial arrangement variants supported by [IvidsLoadingIndicator] for full-screen vs inline contexts.
 */
enum class IvidsLoaderLayout {
    CENTERED_BLOCK,
    INLINE_ROW
}

/**
 * Smooth rotating circular arc spinner drawn directly on [Canvas] without Material border artifacts.
 * Used by [IvidsLoaderStyle.Spinner] for screen loads, descriptions, lyrics, search pagination, and preview buttons.
 */
@Composable
fun IvidsSpinnerLoader(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    strokeWidth: Dp = 2.5.dp,
    color: Color = IvidsColorTokens.ChalkInk,
    trackColor: Color = IvidsColorTokens.ChalkInk.copy(alpha = 0.16f)
) {
    val transition = rememberInfiniteTransition(label = "SpinnerLoaderSpin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "SpinnerAngle"
    )
    Canvas(modifier = modifier.size(size)) {
        val strokePx = strokeWidth.toPx().coerceAtLeast(1.5f)
        val inset = strokePx / 2f
        val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = angle - 90f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }
}

/**
 * Unified OOP loading indicator rendering any [IvidsLoaderStyle] in either centered full-width [IvidsLoaderLayout.CENTERED_BLOCK]
 * or compact [IvidsLoaderLayout.INLINE_ROW] arrangement with an optional localized [label].
 */
@Composable
fun IvidsLoadingIndicator(
    style: IvidsLoaderStyle,
    layout: IvidsLoaderLayout = IvidsLoaderLayout.CENTERED_BLOCK,
    label: String? = null,
    labelColor: Color = IvidsColorTokens.SlateMuted,
    modifier: Modifier = Modifier
) {
    when (layout) {
        IvidsLoaderLayout.CENTERED_BLOCK -> Column(
            modifier = modifier.fillMaxWidth().padding(vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            style.Render(Modifier)
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = labelColor
                )
            }
        }

        IvidsLoaderLayout.INLINE_ROW -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            style.Render(Modifier)
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = labelColor
                )
            }
        }
    }
}

/**
 * Shared asynchronous artwork image that centers [IvidsVinylLoader] while Coil fetches [artworkUrl],
 * crossfades on success, and renders [fallbackIcon] when the URL is blank or loading fails.
 */
@Composable
fun IvidsArtworkImage(
    artworkUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    loaderSize: Dp = 28.dp,
    fallbackIcon: ImageVector? = Icons.Rounded.MusicNote,
    fallbackIconSize: Dp = 24.dp,
    fallbackIconTint: Color = IvidsColorTokens.SlateMuted
) {
    val trimmedUrl = artworkUrl?.trim().orEmpty()
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        if (trimmedUrl.isNotEmpty()) {
            val platformContext = LocalPlatformContext.current
            val request = remember(trimmedUrl, platformContext) {
                ImageRequest.Builder(platformContext)
                    .data(trimmedUrl)
                    .crossfade(true)
                    .build()
            }
            var imageState by remember(trimmedUrl) {
                mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onState = { imageState = it },
                modifier = Modifier.fillMaxSize()
            )
            when (imageState) {
                is AsyncImagePainter.State.Loading,
                AsyncImagePainter.State.Empty -> {
                    IvidsVinylLoader(size = loaderSize)
                }
                is AsyncImagePainter.State.Error -> {
                    if (fallbackIcon != null) {
                        Icon(
                            imageVector = fallbackIcon,
                            contentDescription = null,
                            tint = fallbackIconTint,
                            modifier = Modifier.size(fallbackIconSize)
                        )
                    }
                }
                is AsyncImagePainter.State.Success -> Unit
            }
        } else if (fallbackIcon != null) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = fallbackIconTint,
                modifier = Modifier.size(fallbackIconSize)
            )
        }
    }
}
