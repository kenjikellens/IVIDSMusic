package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
