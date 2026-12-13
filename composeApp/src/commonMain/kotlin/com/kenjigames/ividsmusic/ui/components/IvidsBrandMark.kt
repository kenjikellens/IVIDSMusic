package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kenjigames.ividsmusic.resources.Res
import com.kenjigames.ividsmusic.resources.ic_ivids_brand
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import org.jetbrains.compose.resources.painterResource

/**
 * Defines scale presets for [IvidsBrandMark] across compact sidebar rails and full-screen splash headers.
 */
enum class IvidsBrandSize(
    val iconSize: Dp,
    val cornerRadius: Dp,
    val fontSize: TextUnit,
    val wordmarkGap: Dp
) {
    COMPACT(iconSize = 32.dp, cornerRadius = 8.dp, fontSize = 20.sp, wordmarkGap = 10.dp),
    HERO(iconSize = 68.dp, cornerRadius = 18.dp, fontSize = 32.sp, wordmarkGap = 14.dp)
}

/**
 * Unified IVIDS Music brand mark pairing either the crisp vector vinyl disc (in TV mode) or app
 * icon with a matching-height `"IVIDS"` (cyan) + `"MUSIC"`/`"TV"` wordmark.
 */
@Composable
fun IvidsBrandMark(
    size: IvidsBrandSize = IvidsBrandSize.COMPACT,
    isTv: Boolean = false,
    showWordmark: Boolean = true,
    showIcon: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(size.wordmarkGap)
    ) {
        if (showIcon) {
            if (isTv) {
                Canvas(modifier = Modifier.size(size.iconSize)) {
                    val outerRadius = this.size.minDimension / 2f
                    drawCircle(color = IvidsColorTokens.VinylSurface, radius = outerRadius)
                    drawCircle(
                        color = Color(0x33FFFFFF),
                        radius = outerRadius * 0.78f,
                        style = Stroke(width = 1.2f)
                    )
                    drawCircle(color = IvidsColorTokens.PrimaryCyan, radius = outerRadius * 0.38f)
                    drawCircle(color = IvidsColorTokens.ObsidianStage, radius = outerRadius * 0.13f)
                }
            } else {
                Image(
                    painter = painterResource(Res.drawable.ic_ivids_brand),
                    contentDescription = "IVIDS Music",
                    modifier = Modifier
                        .size(size.iconSize)
                        .clip(RoundedCornerShape(size.cornerRadius))
                )
            }
        }
        if (showWordmark) {
            val suffix = if (isTv) "TV" else "MUSIC"
            val wordmark = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        color = IvidsColorTokens.PrimaryCyan,
                        fontSize = size.fontSize,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp
                    )
                ) {
                    append("IVIDS")
                }
                append(" ")
                withStyle(
                    SpanStyle(
                        color = IvidsColorTokens.ChalkInk,
                        fontSize = size.fontSize,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp
                    )
                ) {
                    append(suffix)
                }
            }
            Text(
                text = wordmark,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
