package com.nuvio.tv.ui.components

import androidx.compose.foundation.Canvas
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.components.GlassRole
import com.nuvio.tv.ui.v2.components.nuvioGlass

/** Fork: the pill shape of the Pill style; half the height rounds the ends fully. */
internal val PillCardShape = RoundedCornerShape(percent = 50)

/** Fork: a pill is as wide as its text needs, between these multiples of its height; longer text scrolls on focus. */
internal const val PILL_MIN_WIDTH_RATIO = 2.6f
internal const val PILL_MAX_WIDTH_RATIO = 3.5f
private val PILL_CHIP_PADDING = 7.dp

/**
 * Fork: the Pill style of a Continue watching card. A round picture with the watched part drawn as a ring
 * around it (in the theme colour), then the title and a line with the episode and time left. Chips in the
 * top right corner give an upcoming episode's air time ([badgeText]). Otherwise Next or New ([labelText]) and
 * the episodes left get their own line above the title, so the title keeps its whole width. Glass in the V2
 * look, the card colour otherwise. The card frame around it handles focus, clicks and the long press.
 */
@Composable
internal fun PillCardContent(
    imageRequest: ImageRequest,
    hasImage: Boolean,
    backgroundPainter: Painter,
    isV2: Boolean,
    focused: State<Boolean>,
    title: String,
    subtitle: String,
    titleStyle: TextStyle,
    titleMarqueeActive: State<Boolean>,
    progressFraction: Float,
    hasProgress: Boolean,
    height: Dp,
    episodesLeftText: String? = null,
    badgeText: String? = null,
    labelText: String? = null,
    /** Fork: a shuffled show shows the shuffle icon where the count goes. */
    shuffle: Boolean = false,
    onImageError: () -> Unit,
) {
    val accent = NuvioTheme.colors.Secondary
    val track = Color.White.copy(alpha = 0.18f)
    // The round part keeps the unfocused colour, so the progress ring stays clear when the pill lights up.
    val ringBacking = NuvioTheme.colors.BackgroundCard
    val density = LocalDensity.current
    // The chips sit over the title line, so the title stops short of them.
    var chipsWidth by remember { mutableStateOf(0.dp) }
    val cornerEpisodesLeft = episodesLeftText.takeIf { badgeText != null }
    val chipLine = badgeText == null && (labelText != null || episodesLeftText != null || shuffle)
    val hasChips = cornerEpisodesLeft != null || badgeText != null
    val titleEndRoom = if (hasChips) (chipsWidth + height * 0.3f - 16.dp + 6.dp).coerceAtLeast(0.dp) else 0.dp
    val surface = if (isV2) {
        Modifier.nuvioGlass(GlassRole.CONTROL, focused.value, PillCardShape)
    } else {
        Modifier.background(NuvioTheme.colors.BackgroundCard, PillCardShape)
    }
    Box(
        modifier = Modifier
            .height(height)
            .widthIn(min = height * PILL_MIN_WIDTH_RATIO, max = height * PILL_MAX_WIDTH_RATIO)
            // As wide as the text needs within those bounds, so the chip line can reach the right end.
            .width(IntrinsicSize.Max)
            .then(surface)
    ) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 6.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(vertical = 6.dp)
                .aspectRatio(1f)
                .drawBehind {
                    val stroke = 2.5.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    val topLeft = Offset(inset, inset)
                    drawCircle(ringBacking)
                    drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                    if (hasProgress && progressFraction > 0f) {
                        drawArc(
                            accent, -90f, 360f * progressFraction.coerceIn(0f, 1f), false, topLeft, arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round)
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val picture = Modifier.fillMaxSize().padding(4.dp).clip(CircleShape)
            if (!hasImage) {
                Box(picture.background(NuvioTheme.colors.BackgroundElevated))
            } else {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    modifier = picture,
                    placeholder = backgroundPainter,
                    error = backgroundPainter,
                    fallback = backgroundPainter,
                    contentScale = ContentScale.Crop,
                    onError = { onImageError() },
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = titleStyle.copy(fontWeight = FontWeight.SemiBold),
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 1,
                overflow = if (titleMarqueeActive.value) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(end = titleEndRoom)
                    .then(if (titleMarqueeActive.value) Modifier.basicMarquee() else Modifier),
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.extendedColors.textSecondary,
                    maxLines = 1,
                    overflow = if (titleMarqueeActive.value) TextOverflow.Clip else TextOverflow.Ellipsis,
                    modifier = if (titleMarqueeActive.value) Modifier.basicMarquee() else Modifier,
                )
            }
        }
    }
    if (chipLine) {
        // Above the title, at the corner chips' height, from where the text starts to the corner chips' place.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = height * 0.12f, start = height + 4.dp, end = height * 0.3f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Moved left by the chip's padding, so its first letter lines up with the title's.
            labelText?.let { PillChip(it, Modifier.offset(x = -PILL_CHIP_PADDING)) }
            Spacer(Modifier.weight(1f).widthIn(min = 8.dp))
            episodesLeftText?.let { PillChip(it) } ?: if (shuffle) PillShuffleChip() else Unit
        }
    }
    if (hasChips) {
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = height * 0.12f, end = height * 0.3f)
                .onSizeChanged { chipsWidth = with(density) { it.width.toDp() } },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            badgeText?.let { PillChip(it) }
            cornerEpisodesLeft?.let { PillChip(it) }
        }
    }
    }
}

@Composable
private fun PillShuffleChip() {
    Icon(
        imageVector = Icons.Default.Shuffle,
        contentDescription = stringResource(R.string.shuffle_badge),
        tint = NuvioTheme.colors.TextPrimary,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = PILL_CHIP_PADDING, vertical = 1.dp)
            .size(14.dp),
    )
}

@Composable
private fun PillChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = NuvioTheme.colors.TextPrimary,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = PILL_CHIP_PADDING, vertical = 1.dp),
    )
}

/** Fork: the settings preview of the Pill style. */
@Composable
fun PillCwStylePreview(
    modifier: Modifier = Modifier,
    accentColor: Color = NuvioTheme.colors.Primary,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(NuvioTheme.radii.sm))
            .background(NuvioTheme.colors.Background)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pillW = w * 0.82f
            val pillH = minOf(h * 0.34f, pillW * 0.26f)
            val x = (w - pillW) / 2f
            val y = (h - pillH) / 2f
            drawRoundRect(
                color = accentColor.copy(alpha = 0.2f),
                topLeft = Offset(x, y),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH / 2f)
            )
            val d = pillH * 0.78f
            val cx = x + pillH / 2f
            val cy = y + pillH / 2f
            drawCircle(color = accentColor.copy(alpha = 0.5f), radius = d * 0.38f, center = Offset(cx, cy))
            val ring = d * 0.09f
            drawArc(
                color = Color.White.copy(alpha = 0.25f), startAngle = 0f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(cx - d / 2f, cy - d / 2f), size = Size(d, d), style = Stroke(ring)
            )
            drawArc(
                color = accentColor, startAngle = -90f, sweepAngle = 230f, useCenter = false,
                topLeft = Offset(cx - d / 2f, cy - d / 2f), size = Size(d, d), style = Stroke(ring, cap = StrokeCap.Round)
            )
            val textX = x + pillH * 1.1f
            val lineH = pillH * 0.16f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.82f),
                topLeft = Offset(textX, cy - lineH * 1.4f),
                size = Size(pillW * 0.45f, lineH),
                cornerRadius = CornerRadius(lineH)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.4f),
                topLeft = Offset(textX, cy + lineH * 0.4f),
                size = Size(pillW * 0.32f, lineH),
                cornerRadius = CornerRadius(lineH)
            )
        }
    }
}
