package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens

/**
 * Renders single-line [text] that remains static when it fits and slowly scrolls horizontally
 * using Compose Foundation's marquee animation when it overflows its container.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IvidsMarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    velocity: Dp = 24.dp,
    repeatDelayMillis: Int = 2_000,
    initialDelayMillis: Int = 1_200,
    textAlign: TextAlign? = null
) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        textAlign = textAlign,
        modifier = modifier.basicMarquee(
            iterations = Int.MAX_VALUE,
            repeatDelayMillis = repeatDelayMillis,
            initialDelayMillis = initialDelayMillis,
            spacing = MarqueeSpacing(36.dp),
            velocity = velocity
        )
    )
}

/**
 * Displays [text] capped at [collapsedMaxLines] with ellipsis and an underlined [moreLabel]
 * indicator when overflowing; tapping expands to full text without a "less" button and tapping
 * again collapses back to compact form.
 */
@Composable
fun ExpandableOverflowText(
    text: String,
    style: TextStyle,
    color: Color,
    moreLabel: String,
    modifier: Modifier = Modifier,
    collapsedMaxLines: Int = 1,
    moreColor: Color = IvidsColorTokens.ChalkInk,
    textAlign: TextAlign = TextAlign.Start,
    onCollapsedClick: (() -> Unit)? = null
) {
    var expanded by remember(text) { mutableStateOf(false) }
    var isOverflowing by remember(text) { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    if (expanded) {
        Text(
            text = text,
            style = style,
            color = color,
            textAlign = textAlign,
            maxLines = Int.MAX_VALUE,
            modifier = modifier.clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { expanded = false }
            )
        )
        return
    }

    val clickAction: (() -> Unit)? = when {
        isOverflowing -> ({ expanded = true })
        onCollapsedClick != null -> onCollapsedClick
        else -> null
    }

    Row(
        modifier = modifier.then(
            if (clickAction != null) {
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = clickAction
                )
            } else {
                Modifier
            }
        ),
        verticalAlignment = Alignment.Bottom
    ) {
        Text(
            text = text,
            style = style,
            color = color,
            textAlign = textAlign,
            maxLines = collapsedMaxLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> isOverflowing = result.hasVisualOverflow },
            modifier = Modifier.weight(1f, fill = false)
        )
        if (isOverflowing) {
            Text(
                text = moreLabel,
                style = style.copy(textDecoration = TextDecoration.Underline),
                color = moreColor,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

/**
 * Renders a pure inline text link with pointer hand cursor and underline on hover, with no button frame or icon.
 */
@Composable
fun InlineTextLink(
    text: String,
    style: TextStyle,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    Text(
        text = text,
        style = if (enabled && isHovered) style.copy(textDecoration = TextDecoration.Underline) else style,
        color = if (enabled && isHovered) IvidsColorTokens.ChalkInk else color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .then(
                if (enabled) {
                    Modifier
                        .hoverable(interactionSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                } else {
                    Modifier
                }
            )
    )
}

/**
 * Renders a shared borderless editorial description card with a 3-line justified [ExpandableOverflowText]
 * and spinner loading indicator for Song, Album, and Artist detail screens.
 */
@Composable
fun EditorialDescriptionCard(
    title: String,
    descriptionState: com.kenjigames.ividsmusic.ui.state.AsyncFieldState<String>,
    loadingLabel: String,
    moreLabel: String,
    modifier: Modifier = Modifier
) {
    if (descriptionState is com.kenjigames.ividsmusic.ui.state.AsyncFieldState.Empty) return
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = IvidsColorTokens.GlassSurface,
        modifier = modifier
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = IvidsColorTokens.ChalkInk
            )
            when (descriptionState) {
                com.kenjigames.ividsmusic.ui.state.AsyncFieldState.Loading -> IvidsLoadingIndicator(
                    style = IvidsLoaderStyle.Spinner(size = 16.dp),
                    layout = IvidsLoaderLayout.INLINE_ROW,
                    label = loadingLabel
                )
                is com.kenjigames.ividsmusic.ui.state.AsyncFieldState.Ready -> ExpandableOverflowText(
                    text = descriptionState.value,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = IvidsColorTokens.SlateMuted,
                    moreLabel = moreLabel,
                    collapsedMaxLines = 3,
                    textAlign = TextAlign.Justify
                )
                com.kenjigames.ividsmusic.ui.state.AsyncFieldState.Empty -> Unit
            }
        }
    }
}
