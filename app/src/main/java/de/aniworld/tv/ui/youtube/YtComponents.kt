package de.aniworld.tv.ui.youtube

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.aniworld.tv.ui.components.TvFocusableButton
import de.aniworld.tv.ui.theme.AccentCyan
import de.aniworld.tv.ui.theme.BgElevated
import de.aniworld.tv.ui.theme.BgSurface
import de.aniworld.tv.ui.theme.FocusBorder
import de.aniworld.tv.ui.theme.TextMuted
import de.aniworld.tv.ui.theme.TextPrimary
import de.aniworld.tv.ui.theme.TextSecondary
import de.aniworld.tv.youtube.YtChannelRef
import de.aniworld.tv.youtube.YtVideo
import de.aniworld.tv.youtube.metaLine
import de.aniworld.tv.youtube.ytCount
import de.aniworld.tv.youtube.ytDuration

val YtRed = Color(0xFFFF0033)

/** Video-Karte mit 16:9-Vorschaubild, Dauer, optional rotem Fortschrittsbalken. */
@Composable
fun YtVideoCard(
    video: YtVideo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 260.dp,
    progress: Float = 0f,
    showChannel: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(150), label = "ytCardScale")
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            // Dp.Unspecified = so breit wie die Spalte (Raster)
            .then(if (width == Dp.Unspecified) Modifier.fillMaxWidth() else Modifier.width(width))
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(BgSurface)
                .border(if (focused) 3.dp else 1.dp, if (focused) FocusBorder else Color.White.copy(alpha = 0.08f), shape)
        ) {
            AsyncImage(
                model = video.thumbnailOrDefault,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            val badge = when {
                video.isLive -> "LIVE"
                video.durationSec > 0 -> ytDuration(video.durationSec)
                else -> null
            }
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (video.isLive) YtRed else Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(badge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.White.copy(alpha = 0.3f))
                ) {
                    Box(modifier = Modifier.fillMaxWidth(progress).fillMaxHeight().background(YtRed))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = video.title,
            color = if (focused) TextPrimary else TextPrimary.copy(alpha = 0.9f),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp
        )
        if (showChannel && video.channelName.isNotBlank()) {
            Text(
                text = video.channelName,
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
        val meta = video.metaLine()
        if (meta.isNotBlank()) {
            Text(text = meta, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Kanal als runder Avatar mit Namen (Suche, Abo-Liste). */
@Composable
fun YtChannelCard(
    channel: YtChannelRef,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 110.dp,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, tween(150), label = "ytChannelScale")
    Column(
        modifier = modifier
            .width(size + 40.dp)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(BgElevated)
                .border(if (focused) 3.dp else 1.dp, if (focused) FocusBorder else Color.White.copy(alpha = 0.08f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (channel.avatar != null) {
                AsyncImage(
                    model = channel.avatar,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(channel.name.take(1).uppercase(), color = AccentCyan, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = channel.name,
            color = if (focused) TextPrimary else TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (channel.subscriberCount >= 0) {
            Text(ytCount(channel.subscriberCount) + " Abos", color = TextMuted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

/** Überschrift + waagerechte Reihe von Videos. */
@Composable
fun YtVideoRow(
    title: String,
    videos: List<YtVideo>,
    onOpen: (YtVideo) -> Unit,
    progressOf: (YtVideo) -> Float = { 0f },
) {
    if (videos.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 36.dp, bottom = 10.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            items(videos, key = { it.id }) { v ->
                YtVideoCard(video = v, onClick = { onOpen(v) }, progress = progressOf(v))
            }
        }
    }
}

@Composable
fun YtLoading(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = YtRed)
            Spacer(Modifier.height(12.dp))
            Text(text, color = TextSecondary, fontSize = 14.sp)
        }
    }
}

@Composable
fun YtMessage(text: String, buttonText: String? = null, onButton: () -> Unit = {}) {
    Box(modifier = Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = TextSecondary, fontSize = 15.sp)
            if (buttonText != null) {
                Spacer(Modifier.height(14.dp))
                TvFocusableButton(text = buttonText, isPrimary = true, onClick = onButton)
            }
        }
    }
}

/** Kleines "YouTube"-Logo (rotes Play-Symbol). */
@Composable
fun YtLogo(modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(YtRed)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text("▶", color = Color.White, fontSize = 12.sp)
        }
        Spacer(Modifier.width(6.dp))
        Text("YouTube", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}
