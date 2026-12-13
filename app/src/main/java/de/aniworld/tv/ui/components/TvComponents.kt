package de.aniworld.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.ui.theme.AccentBlue
import de.aniworld.tv.ui.theme.AccentCyan
import de.aniworld.tv.ui.theme.BgElevated
import de.aniworld.tv.ui.theme.BgSurface
import de.aniworld.tv.ui.theme.FocusBorder
import de.aniworld.tv.ui.theme.TextMuted
import de.aniworld.tv.ui.theme.TextPrimary
import de.aniworld.tv.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/**
 * TV-optimierte Anime-Posterkarte mit 10-Foot-D-Pad-Fokus-Vergrößerung,
 * Leuchtrahmen und optionalem Favoriten-Indikator.
 */
@Composable
fun TvAnimeCard(
    anime: AnimeCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 152.dp,
    isBookmarked: Boolean = false,
    onFocused: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1.0f,
        animationSpec = tween(160),
        label = "cardScale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) FocusBorder else Color.Transparent,
        animationSpec = tween(160),
        label = "cardBorder"
    )

    Column(
        modifier = modifier
            .width(width)
            .scale(scale)
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) onFocused?.invoke()
            }
            .clip(RoundedCornerShape(12.dp))
            // clickable ist selbst fokussierbar; ein zusätzliches focusable() davor erzeugte einen zweiten
            // Fokus-Knoten, auf dem OK nichts auslöst (z. B. wenn der Fokus dorthin zurückkehrt)
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(BgSurface)
                .border(
                    width = if (isFocused) 3.dp else 1.dp,
                    color = if (isFocused) borderColor else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp)
                )
        ) {
            if (anime.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = anime.coverUrl,
                    contentDescription = anime.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(BgElevated, BgSurface)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = anime.title.take(2).uppercase(),
                        color = AccentCyan,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Dezenter Verlauf unten für bessere Lesbarkeit
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )

            if (isBookmarked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(AccentBlue.copy(alpha = 0.92f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "★ WATCHLIST",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = anime.title,
            color = if (isFocused) AccentCyan else TextPrimary,
            fontSize = 13.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        val subtitle = de.aniworld.tv.data.remote.TitlePreview.realGenre(anime)
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}

/**
 * Breite Weiterschauen-Karte mit Staffel-/Folgenanzeige und Fortschrittsbalken.
 */
@Composable
fun TvContinueWatchingCard(
    entry: WatchProgressEntry,
    onClick: () -> Unit,
    onDetailClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    // OK lange gehalten: Optionen (Details, aus "Weiterschauen" entfernen) statt Abspielen
    var longPressed by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1.0f,
        animationSpec = tween(160),
        label = "continueScale"
    )

    Row(
        modifier = modifier
            .width(300.dp)
            .height(110.dp)
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .clip(RoundedCornerShape(12.dp))
            .background(if (isFocused) BgElevated else BgSurface)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = if (isFocused) FocusBorder else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(12.dp)
            )
            .onPreviewKeyEvent { event ->
                val center = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (!center) return@onPreviewKeyEvent false
                when {
                    event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 -> {
                        longPressed = false
                        false
                    }
                    event.type == KeyEventType.KeyDown -> {
                        if (!longPressed) {
                            longPressed = true
                            showOptions = true
                        }
                        true
                    }
                    // Das Loslassen nach dem langen Drücken startet nicht noch die Folge
                    event.type == KeyEventType.KeyUp && longPressed -> {
                        longPressed = false
                        true
                    }
                    else -> false
                }
            }
            // clickable ist selbst fokussierbar; ein zusätzliches focusable() davor erzeugte einen zweiten
            // Fokus-Knoten, auf dem OK nichts auslöst
            .clickable { onClick() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(64.dp)
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .background(BgElevated)
        ) {
            if (entry.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = entry.coverUrl,
                    contentDescription = entry.animeTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = entry.animeTitle,
                color = if (isFocused) AccentCyan else TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val seasonPrefix = when {
                entry.seasonLabel.equals("Film", true) -> "Film"
                entry.seasonLabel.equals("Filme", true) -> "Film ${entry.episodeNumber}"
                else -> "S${entry.seasonLabel} • E${entry.episodeNumber}"
            }

            Text(
                text = "$seasonPrefix: ${entry.episodeTitle}",
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                LanguageOption.fromKey(entry.preferredLangKey)?.let { lang ->
                    LanguageBadge(lang)
                }
                val minsLeft = ((entry.durationMs - entry.positionMs).coerceAtLeast(0L) / 60000L)
                when {
                    entry.isUpNext -> Text(text = "Nächste Folge", color = AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    entry.durationMs > 0 -> Text(
                        text = if (minsLeft > 0) "noch $minsLeft Min." else "Fast fertig",
                        color = TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LinearProgressIndicator(
                // Noch nicht begonnene nächste Folge: leerer Balken statt eines Stücks Fortschritt
                progress = { if (entry.isUpNext) 0f else entry.progressFraction.coerceIn(0.05f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = AccentCyan,
                trackColor = Color.White.copy(alpha = 0.15f)
            )
        }
    }

    if (showOptions) {
        ContinueWatchingOptionsDialog(
            entry = entry,
            onResume = {
                showOptions = false
                onClick()
            },
            onDetails = {
                showOptions = false
                onDetailClick()
            },
            onRemove = {
                showOptions = false
                LocalStorage.removeFromContinueWatching(entry.animeSlug)
            },
            onDismiss = { showOptions = false }
        )
    }
}

/** Optionen zu einem Titel in "Weiterschauen" (OK lange gedrückt): Weiterschauen, Details, Entfernen. */
@Composable
private fun ContinueWatchingOptionsDialog(
    entry: WatchProgressEntry,
    onResume: () -> Unit,
    onDetails: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BgElevated)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = entry.animeTitle,
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TvFocusableButton(
                text = if (entry.isUpNext) "▶  Nächste Folge abspielen" else "▶  Weiterschauen",
                isPrimary = true,
                modifier = Modifier.fillMaxWidth().focusRequester(firstFocus),
                onClick = onResume
            )
            TvFocusableButton(
                text = "ⓘ  Details & alle Folgen",
                modifier = Modifier.fillMaxWidth(),
                onClick = onDetails
            )
            TvFocusableButton(
                text = "✕  Aus „Weiterschauen“ entfernen",
                modifier = Modifier.fillMaxWidth(),
                onClick = onRemove
            )
        }
    }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }
}

/**
 * TV-Button / Chip mit klar sichtbarem Fokus-Zustand für die Fernbedienung.
 */
@Composable
fun TvFocusableButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isPrimary: Boolean = false,
    badgeColor: Color? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.06f else 1.0f,
        animationSpec = tween(140),
        label = "btnScale"
    )

    val bgColor = when {
        isFocused -> AccentCyan
        isPrimary -> AccentBlue
        isSelected -> BgElevated
        else -> BgSurface
    }
    val contentColor = when {
        isFocused -> Color(0xFF060911)
        isPrimary || isSelected -> TextPrimary
        else -> TextSecondary
    }
    val borderStroke = when {
        isFocused -> BorderStroke(2.5.dp, Color.White)
        isSelected -> BorderStroke(1.5.dp, AccentCyan)
        else -> BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
    }

    Surface(
        modifier = modifier
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .clip(RoundedCornerShape(10.dp))
            // clickable ist selbst fokussierbar; ein zusätzliches focusable() davor würde einen zweiten
            // Fokus-Knoten erzeugen, auf dem OK/Enter nichts auslöst (z. B. nach focusRequester)
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = borderStroke
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (badgeColor != null) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isFocused) Color(0xFF060911) else badgeColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (isFocused || isSelected || isPrimary) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
fun LanguageBadge(language: LanguageOption, modifier: Modifier = Modifier) {
    val color = Color(language.badgeColorHex)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.22f))
            .border(1.dp, color.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = language.shortLabel,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
