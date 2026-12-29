package de.aniworld.tv.ui.player

import androidx.compose.runtime.collectAsState
import de.aniworld.tv.data.model.LiveTvChannel
import de.aniworld.tv.data.model.LiveTvNode
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import de.aniworld.tv.data.model.AnimeDetail
import de.aniworld.tv.data.model.SeasonLink
import de.aniworld.tv.ui.theme.FocusBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import de.aniworld.tv.cast.PlayCommand
import de.aniworld.tv.cast.TvCastManager
import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.IntroSkip
import de.aniworld.tv.data.model.HosterLink
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.ResolvedStream
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.data.model.nextAfter
import de.aniworld.tv.data.remote.AniWorldScraper
import de.aniworld.tv.data.remote.FilmpalastScraper
import de.aniworld.tv.data.remote.HdFilmeScraper
import de.aniworld.tv.data.remote.KissAsianScraper
import de.aniworld.tv.data.remote.SerienStreamScraper
import de.aniworld.tv.data.remote.HttpClient
import de.aniworld.tv.data.remote.LiveTvRepository
import de.aniworld.tv.data.remote.LiveTvTree
import de.aniworld.tv.data.remote.StreamResolver
import de.aniworld.tv.data.remote.TitlePreview
import de.aniworld.tv.data.remote.catchingUnlessCancelled
import de.aniworld.tv.data.remote.loadErrorMessage
import de.aniworld.tv.ui.components.LanguageBadge
import de.aniworld.tv.ui.components.TvFocusableButton
import de.aniworld.tv.ui.components.TvPairingOverlay
import de.aniworld.tv.ui.theme.AccentCyan
import de.aniworld.tv.ui.theme.AniWorldTvTheme
import de.aniworld.tv.ui.theme.BgElevated
import de.aniworld.tv.ui.theme.BgPrimary
import de.aniworld.tv.ui.theme.BgSurface
import de.aniworld.tv.ui.theme.TextMuted
import de.aniworld.tv.ui.theme.TextPrimary
import de.aniworld.tv.ui.theme.TextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@UnstableApi
class PlayerActivity : ComponentActivity() {

    // Als Compose-Zustand, damit die Videofläche nach Neuverbinden/Hoster-Wechsel den neuen Player bekommt
    private var exoPlayer by mutableStateOf<ExoPlayer?>(null)

    private var animeSlug: String = ""
    private var animeTitle: String = ""
    private var coverUrl: String = ""
    private var seasonEpisodes by mutableStateOf<ArrayList<EpisodeItem>>(arrayListOf())

    private var currentEpisode by mutableStateOf<EpisodeItem?>(null)
    private var availableHosters by mutableStateOf<List<HosterLink>>(emptyList())
    private var activeHoster by mutableStateOf<HosterLink?>(null)
    /**
     * Gewünschte Sprache; ändert sich nur, wenn jemand sie auswählt. Gibt es die Folge darin nicht, läuft eine andere
     * ([activeHoster]) – die nächste Folge versucht es trotzdem wieder mit der gewünschten.
     */
    private var selectedLangKey by mutableStateOf(LanguageOption.GER_DUB.langKey)
    private val failedHosterPaths = mutableSetOf<String>()

    private var isLiveStream by mutableStateOf(false)
    /** Film oder Serienfolge aus einer IPTV-Liste: Zeitleiste und Spulen, bei Abbruch an derselben Stelle weiter. */
    private var isDirectVod by mutableStateOf(false)
    private var directStreamUrl: String? = null
    private var streamHeaders: Map<String, String> = emptyMap()
    private var liveRetryCount = 0
    /** Seit wann der Sender (wieder) läuft; 0 = gerade nicht. */
    private var liveRunningSince = 0L

    private var isResolving by mutableStateOf(true)
    private var statusMessage by mutableStateOf("Lade verfügbare Streams...")
    private var errorMessage by mutableStateOf<String?>(null)

    private var isBuffering by mutableStateOf(false)
    /** Seit wann der Live-Sender puffert (0 = gerade nicht). */
    private var liveStallSince = 0L
    /** Soll laufen – auch während des Pufferns; danach richtet sich der Play/Pause-Knopf. */
    private var playWhenReady by mutableStateOf(true)
    private var currentPositionMs by mutableLongStateOf(0L)
    private var durationMs by mutableLongStateOf(0L)
    private var controlsVisible by mutableStateOf(true)
    private var lastInteractionTime by mutableLongStateOf(System.currentTimeMillis())
    private var resolveJob: Job? = null
    private var releasedInBackground = false
    /** Player nicht sichtbar (Home-Taste, Bildschirmschoner): Dann darf nichts anfangen zu spielen. */
    private var inBackground = false

    /** Seitenleiste rechts (Folgen, Sprache) oder null. */
    private var sidePanel by mutableStateOf<PlayerPanel?>(null)
    /** Staffeln der Serie (für "Folgen" und "Nächste Staffel"); leer bei Filmen und Live TV. */
    private var seasons by mutableStateOf<List<SeasonLink>>(emptyList())
    /** Beschreibung des Titels (für die Pausen-Ansicht). */
    private var titleDescription by mutableStateOf("")
    private var seasonsLoadedFor = ""
    /** Im Abspann der letzten Folge im Voraus geladene nächste Staffel. */
    private var upcomingSeason: SeasonLink? = null
    private var upcomingEpisodes: List<EpisodeItem> = emptyList()
    private var introSkip by mutableStateOf<IntroSkip?>(null)
    /** Zählt jede Sekunde hoch, damit zeitabhängige Anzeigen (Pausen-Ansicht) neu geprüft werden. */
    private var idleTick by mutableIntStateOf(0)
    /** Steht "Intro überspringen"/"Nächste Folge" im Bild? Dann geht OK an diesen Knopf. */
    private var overlayButtonVisible = false
    /** Wird die Pausen-Ansicht gezeigt? Dann spielt OK weiter. */
    private var pauseInfoVisible = false

    // ------------------- Senderwahl (wie am Fernseher) -------------------
    /** Ordner des laufenden Live-Senders; nur dann öffnet OK die Senderwahl. */
    private var channelFolderId by mutableStateOf<String?>(null)
    /** Offene Senderwahl: der gezeigte Ordner (null = zu). */
    private var channelMenuNode by mutableStateOf<LiveTvNode?>(null)
    private var channelMenuIndex by mutableIntStateOf(0)
    private var channelMenuLastInput by mutableLongStateOf(0L)
    /** So viele Zeilen passen gerade auf den Bildschirm (für Links/Rechts = eine Seite weiter). */
    private var channelMenuPageSize = 8
    /** OK gedrückt (kurz = auswählen, lang gehalten = Optionen); wird beim Loslassen ausgewertet. */
    private var menuCenterDown = false
    private var menuLongHandled = false
    /** Optionen zu einem Sender (Abspielen / Favorisieren); null = zu. */
    private var channelOptions by mutableStateOf<LiveTvChannel?>(null)
    private var channelOptionsIndex by mutableIntStateOf(0)

    /** Befehle der Handy-Fernbedienung an diesen Player. */
    private val remoteControl: (String, Long) -> Unit = { action, arg ->
        when (action.lowercase()) {
            "play" -> exoPlayer?.play()
            "pause" -> exoPlayer?.pause()
            "toggle" -> togglePause()
            "seek" -> if (arg >= 0) exoPlayer?.seekTo(arg)
            "seek_by" -> seekBy(arg)
        }
        keepControlsAlive()
    }

    /** Neuer Titel vom Handy, während der Player schon läuft. */
    private val remotePlay: (PlayCommand) -> Unit = { cmd ->
        val ep = EpisodeItem(
            number = cmd.episodeNumber,
            seasonLabel = cmd.seasonLabel,
            path = cmd.episodePath,
            titleDe = cmd.titleDe.ifBlank { "Folge ${cmd.episodeNumber}" },
            titleEn = "",
            languages = listOfNotNull(LanguageOption.fromKey(cmd.preferredLangKey))
        )
        leaveCurrentTitle(cmd.animeSlug)
        animeSlug = cmd.animeSlug
        animeTitle = cmd.animeTitle
        coverUrl = cmd.coverUrl
        selectedLangKey = cmd.preferredLangKey
        seasonEpisodes = arrayListOf(ep)
        loadEpisodeAndPlay(ep)
    }

    /**
     * Startet beim Beenden schon der nächste Player, hat der sich bereits angemeldet: Dann bleiben seine Befehle und
     * sein Status stehen (onDestroy des alten läuft erst danach).
     */
    private fun detachRemote() {
        if (TvCastManager.activePlayerControl !== remoteControl) return
        TvCastManager.activePlayerControl = null
        TvCastManager.activePlayerPlayCommand = null
        TvCastManager.resetPlaybackStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        handleIntent(intent)

        TvCastManager.activePlayerControl = remoteControl
        TvCastManager.activePlayerPlayCommand = remotePlay

        setContent {
            AniWorldTvTheme {
                PlayerScreenContent()
                TvPairingOverlay()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Ohne Titel nur nach vorn geholt (Handy hat den Auftrag schon direkt übergeben): nichts überschreiben
        if (!intent.hasExtra(EXTRA_EPISODE) && !intent.hasExtra(EXTRA_DIRECT_STREAM_URL)) return
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val live = intent.getBooleanExtra(EXTRA_IS_LIVE, false)
        val directUrl = intent.getStringExtra(EXTRA_DIRECT_STREAM_URL)
        @Suppress("UNCHECKED_CAST")
        val headers = intent.getSerializableExtra(EXTRA_STREAM_HEADERS) as? HashMap<String, String>

        val newSlug = intent.getStringExtra(EXTRA_ANIME_SLUG).orEmpty()
        val newTitle = intent.getStringExtra(EXTRA_ANIME_TITLE).orEmpty()
        val newCover = intent.getStringExtra(EXTRA_COVER_URL).orEmpty()
        val newLangKey = intent.getIntExtra(
            EXTRA_PREFERRED_LANG_KEY,
            LocalStorage.preferredLanguage.langKey
        )

        leaveCurrentTitle(newSlug)
        if (newSlug.isNotBlank()) animeSlug = newSlug
        if (newTitle.isNotBlank()) animeTitle = newTitle
        if (newCover.isNotBlank()) coverUrl = newCover
        selectedLangKey = newLangKey

        if (live && !directUrl.isNullOrBlank()) {
            channelFolderId = intent.getStringExtra(EXTRA_FOLDER_ID)
            closeChannelMenu()
            sidePanel = null
            resolveJob?.cancel()
            isDirectVod = LiveTvTree.isVod(directUrl)
            isLiveStream = !isDirectVod
            // Kein Titel aus den Katalogen: Staffeln und Folgen des vorigen Titels gelten nicht mehr
            animeSlug = ""
            seasons = emptyList()
            seasonsLoadedFor = ""
            titleDescription = ""
            directStreamUrl = directUrl
            streamHeaders = headers ?: emptyMap()
            activeHoster = null
            availableHosters = emptyList()
            seasonEpisodes = arrayListOf()
            currentPositionMs = 0L
            durationMs = 0L
            liveRetryCount = 0
            currentEpisode = EpisodeItem(
                number = 1,
                seasonLabel = if (isDirectVod) "" else LIVE_SEASON_LABEL,
                path = "live_stream",
                titleDe = newTitle.ifBlank { "Live TV" },
                titleEn = "",
                languages = emptyList()
            )
            statusMessage = if (isDirectVod) "Starte …" else "Starte Live Stream..."
            playLive()
            return
        }

        val ep = IntentCompat.getSerializableExtra(intent, EXTRA_EPISODE, EpisodeItem::class.java)
        @Suppress("UNCHECKED_CAST")
        val eps = IntentCompat.getSerializableExtra(
            intent,
            EXTRA_SEASON_EPISODES,
            ArrayList::class.java
        ) as? ArrayList<EpisodeItem>

        if (eps != null) seasonEpisodes = eps

        if (ep != null) {
            loadEpisodeAndPlay(ep)
        } else {
            errorMessage = "Keine Episode ausgewählt."
            isResolving = false
        }
    }

    @Composable
    private fun PlayerScreenContent() {
        // Regelmäßiges Aktualisieren der Zeitleiste & automatisches Speichern des Fortschritts
        LaunchedEffect(Unit) {
            var tick = 0
            while (true) {
                delay(1000L)
                exoPlayer?.let { p ->
                    currentPositionMs = p.currentPosition.coerceAtLeast(0L)
                    durationMs = p.duration.coerceAtLeast(0L)
                    playWhenReady = p.playWhenReady
                    checkLiveStall(p)

                    currentEpisode?.takeIf { TvCastManager.activePlayerControl === remoteControl }?.let { currentEp ->
                        TvCastManager.updatePlaybackStatus(
                            // Beim Puffern weiter "läuft" melden, sonst zeigt das Handy "Abspielen"
                            isPlaying = p.playWhenReady && p.playbackState != Player.STATE_ENDED,
                            title = animeTitle,
                            episodeTitle = currentEp.displayTitle,
                            seasonLabel = currentEp.seasonLabel,
                            episodeNumber = currentEp.number,
                            positionMs = currentPositionMs,
                            durationMs = durationMs
                        )
                    }
                }
                tick++
                if (tick % 8 == 0) {
                    persistCurrentProgress()
                }
                // Leisten nach kurzer Zeit ohne Eingabe ausblenden (nicht, solange eine Seitenleiste offen ist)
                if (controlsVisible && sidePanel == null && !isResolving && errorMessage == null) {
                    if (System.currentTimeMillis() - lastInteractionTime > CONTROLS_HIDE_MS) {
                        controlsVisible = false
                    }
                }
                idleTick++
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                persistCurrentProgress()
                releasePlayer()
            }
        }

        val videoReady = !isResolving && errorMessage == null && exoPlayer != null

        // Serien: "Intro überspringen" am Anfang, "Nächste Folge"/"Nächste Staffel" im Abspann
        val isSeries = !isLiveStream && (seasonEpisodes.size > 1 || seasons.size > 1)
        val episodePath = currentEpisode?.path
        val nextEpisode = if (isLiveStream) null else findNextEpisode()
        val nextSeason = if (isLiveStream || nextEpisode != null) null else findNextSeason()
        val longEnough = durationMs > 10 * 60_000L
        val introOffered = isSeries && videoReady && longEnough &&
            IntroSkip.isOffered(introSkip, episodePath, currentPositionMs)
        // Ohne Leisten belegt der Knopf die OK-Taste: nach kurzer Zeit weg damit, dann pausiert OK wieder.
        // In der Leiste bleibt "Intro überspringen" erreichbar.
        var introTimedOut by remember(episodePath, introOffered) { mutableStateOf(false) }
        LaunchedEffect(episodePath, introOffered, controlsVisible) {
            if (introOffered && !controlsVisible) {
                delay(INTRO_BUTTON_MS)
                introTimedOut = true
            }
        }
        val showIntroSkip = introOffered && !introTimedOut
        val showNextUp = isSeries && videoReady && longEnough &&
            durationMs - currentPositionMs in 0L..CREDITS_WINDOW_MS && (nextEpisode != null || nextSeason != null)
        overlayButtonVisible = (showIntroSkip || showNextUp) && sidePanel == null

        // Pausen-Ansicht wie bei Netflix: nach kurzer Pause ohne Eingabe Titel und Beschreibung über dem Bild
        // (idleTick zählt jede Sekunde hoch, damit diese Zeitbedingung neu geprüft wird)
        // Nicht bei Live TV: Dort kam sie bei Hängern des Senders, obwohl niemand pausiert hatte
        val pausedIdle = idleTick >= 0 && !isLiveStream && !playWhenReady && videoReady && sidePanel == null &&
            System.currentTimeMillis() - lastInteractionTime > PAUSE_INFO_DELAY_MS
        pauseInfoVisible = pausedIdle

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // ExoPlayer Video-Surface
            val playerInstance = exoPlayer
            if (playerInstance != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            player = playerInstance
                        }
                    },
                    update = { view ->
                        if (view.player !== playerInstance) {
                            view.player = playerInstance
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Laden: nur "Starte …" statt Hoster-Namen
            if ((isResolving || isBuffering) && errorMessage == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    StatusCard {
                        CircularProgressIndicator(color = AccentCyan)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (isResolving) statusMessage else "Lädt …",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Pausen-Ansicht
            AnimatedVisibility(
                visible = pausedIdle,
                enter = fadeIn(tween(600)),
                exit = fadeOut(tween(200)),
                modifier = Modifier.fillMaxSize()
            ) {
                PauseInfo(isSeries = isSeries)
            }

            // Leisten unten (Fortschritt, Bedienung, Titel)
            AnimatedVisibility(
                visible = controlsVisible && !pausedIdle && errorMessage == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                PlayerBottomBar(nextEpisode = nextEpisode, nextSeason = nextSeason)
            }

            // "Intro überspringen" / "Nächste Folge" unten rechts im Bild
            if (overlayButtonVisible && !pausedIdle) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(showNextUp, controlsVisible) {
                    // Ohne Leisten bekommt der Knopf den Fokus: OK löst ihn direkt aus
                    if (!controlsVisible) {
                        delay(50)
                        runCatching { focus.requestFocus() }
                    }
                }
                VideoOverlayButton(
                    label = when {
                        showNextUp && nextEpisode != null -> "Nächste Folge"
                        showNextUp -> "Nächste Staffel"
                        else -> "Intro überspringen"
                    },
                    icon = if (showNextUp) Icons.Filled.SkipNext else Icons.Filled.FastForward,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 48.dp, bottom = if (controlsVisible) 150.dp else 56.dp)
                        .focusRequester(focus),
                    onClick = {
                        if (showNextUp) {
                            if (nextEpisode != null) playNextEpisode() else playNextSeason()
                        } else {
                            skipIntro()
                        }
                        keepControlsAlive()
                    }
                )
            }

            // Seitenleisten rechts über dem Bild
            if (sidePanel != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                )
                Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                    when (sidePanel) {
                        PlayerPanel.EPISODES -> EpisodesPanel(
                            onPick = { episode, episodes ->
                                sidePanel = null
                                playEpisodeOf(episode, episodes)
                            }
                        )
                        PlayerPanel.LANGUAGE -> LanguagePanel(
                            onPick = { language ->
                                sidePanel = null
                                selectLanguage(language)
                            }
                        )
                        null -> Unit
                    }
                }
            }

            // Fehler
            errorMessage?.let { message ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.8f)),
                    contentAlignment = Alignment.Center
                ) {
                    val retryFocus = remember { FocusRequester() }
                    LaunchedEffect(message) {
                        delay(50)
                        runCatching { retryFocus.requestFocus() }
                    }
                    StatusCard {
                        Text(text = "Wiedergabefehler", color = AccentCyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = message, color = TextSecondary, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvFocusableButton(
                                text = "Erneut versuchen",
                                isPrimary = true,
                                modifier = Modifier.focusRequester(retryFocus),
                                onClick = {
                                    if (isLiveStream || isDirectVod) reconnectLive() else currentEpisode?.let { loadEpisodeAndPlay(it) }
                                }
                            )
                            TvFocusableButton(text = "Zurück", onClick = { finish() })
                        }
                    }
                }
            }

            channelMenuNode?.let { ChannelMenuOverlay(it) }
        }
    }

    @Composable
    private fun StatusCard(content: @Composable () -> Unit) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(BgSurface.copy(alpha = 0.92f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                .padding(horizontal = 28.dp, vertical = 20.dp)
        ) {
            content()
        }
    }

    /**
     * Pausen-Ansicht: Bild abgedunkelt, links "Sie sehen gerade", Titel, Staffel, Folge und
     * Beschreibung, rechts unten "Angehalten". OK spielt weiter, jede andere Taste zeigt die Leisten.
     */
    @Composable
    private fun PauseInfo(isSeries: Boolean) {
        val episode = currentEpisode
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.82f),
                        0.6f to Color.Black.copy(alpha = 0.58f),
                        1f to Color.Black.copy(alpha = 0.45f)
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 64.dp, end = 48.dp)
                    .widthIn(max = 620.dp)
            ) {
                Text(text = "Sie sehen gerade", color = TextSecondary, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isLiveStream) "Live TV" else animeTitle,
                    color = Color.White,
                    fontSize = 38.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSeries && episode != null) {
                    episode.seasonLabel.takeIf { it.isNotBlank() }?.let { season ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (season.equals("Filme", true)) "Filme & Specials" else "Staffel $season",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = episode.displayTitle.takeIf { it.isNotBlank() && !it.startsWith("Folge ") }
                            ?.let { "$it: Flg. ${episode.number}" } ?: "Folge ${episode.number}",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (isLiveStream) {
                    episode?.displayTitle?.takeIf { it.isNotBlank() }?.let {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = it, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                titleDescription.takeIf { it.isNotBlank() && !isLiveStream }?.let { description ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = description,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "Angehalten",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 15.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = 36.dp)
            )
        }
    }

    /**
     * Unten: Fortschritt über die ganze Breite mit Restzeit (fokussiert: Links/Rechts spult),
     * darunter links Play/Spulen, in der Mitte der Titel, rechts Intro überspringen, nächste Folge, Folgen und Sprache.
     */
    @Composable
    private fun PlayerBottomBar(nextEpisode: EpisodeItem?, nextSeason: SeasonLink?) {
        val hasEpisodes = !isLiveStream && (seasonEpisodes.size > 1 || seasons.size > 1)
        val playFocus = remember { FocusRequester() }
        val channelsFocus = remember { FocusRequester() }
        val hasChannels = isLiveStream && channelFolderId != null
        val episodesFocus = remember { FocusRequester() }
        val languageFocus = remember { FocusRequester() }
        // Beim Einblenden steht der Fokus auf Play/Pause, bei Live TV auf der Senderwahl
        LaunchedEffect(Unit) {
            delay(60)
            runCatching { (if (hasChannels) channelsFocus else playFocus).requestFocus() }
        }
        // Nach dem Schließen einer Seitenleiste zurück auf den Knopf, der sie geöffnet hat
        var lastPanel by remember { mutableStateOf<PlayerPanel?>(null) }
        LaunchedEffect(sidePanel) {
            val closed = lastPanel
            lastPanel = sidePanel
            if (sidePanel == null && closed != null) {
                delay(60)
                runCatching {
                    when (closed) {
                        PlayerPanel.EPISODES -> episodesFocus.requestFocus()
                        PlayerPanel.LANGUAGE -> languageFocus.requestFocus()
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))))
                .padding(start = 36.dp, end = 36.dp, top = 40.dp, bottom = 18.dp)
        ) {
            // Titel in eigener Zeile (Serie fett, dann "St. 1 · Flg. 22  Episodentitel"): Zwischen den
            // Knöpfen blieben nur ein paar Buchstaben übrig
            val episode = currentEpisode
            val title = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(if (isLiveStream) "Live TV" else animeTitle) }
                if (episode != null && !isLiveStream) {
                    val isMovie = episode.seasonLabel.equals("Film", true) || (seasonEpisodes.size <= 1 && seasons.size <= 1)
                    if (!isMovie) {
                        val season = episode.seasonLabel.takeIf { it.isNotBlank() && !it.equals("Filme", true) }
                        append("   ")
                        append(if (season != null) "St. $season · Flg. ${episode.number}" else "Flg. ${episode.number}")
                        episode.displayTitle.takeIf { it.isNotBlank() && it != animeTitle && !it.startsWith("Folge ") }
                            ?.let { append("   $it") }
                    }
                } else if (isLiveStream) {
                    episode?.displayTitle?.takeIf { it.isNotBlank() }?.let { append("   $it") }
                }
            }
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))

            if (!isLiveStream) {
                var barFocused by remember { mutableStateOf(false) }
                val fraction = if (durationMs > 0) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .onFocusChanged { barFocused = it.isFocused }
                            .onKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                                when (event.key) {
                                    Key.DirectionLeft -> { seekBy(-10_000L); keepControlsAlive(); true }
                                    Key.DirectionRight -> { seekBy(10_000L); keepControlsAlive(); true }
                                    else -> false
                                }
                            }
                            .focusable(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (barFocused) 8.dp else 5.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = AccentCyan,
                            trackColor = Color.White.copy(alpha = 0.25f),
                            // Ohne Lücke und ohne Punkt am Ende (schlichte Leiste wie bei Streaming-Apps)
                            gapSize = 0.dp,
                            drawStopIndicator = {}
                        )
                        if (barFocused) {
                            // Punkt an der aktuellen Stelle
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = (maxWidth * fraction) - 8.dp)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    // Restzeit wie bei Streaming-Apps
                    Text(
                        text = if (durationMs > 0) formatDuration(durationMs - currentPositionMs) else "--:--",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFEF4444)))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "LIVE", color = Color(0xFFEF4444), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                // Links: Play, Spulen
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PlayerIconButton(
                        icon = if (playWhenReady) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        label = if (playWhenReady) "Pause" else "Abspielen",
                        large = true,
                        modifier = Modifier.focusRequester(playFocus),
                        onClick = { togglePause(); keepControlsAlive() }
                    )
                    if (!isLiveStream) {
                        PlayerIconButton(icon = Icons.Filled.Replay10, label = "−10 s", onClick = { seekBy(-10_000L); keepControlsAlive() })
                        PlayerIconButton(icon = Icons.Filled.Forward10, label = "+10 s", onClick = { seekBy(10_000L); keepControlsAlive() })
                    } else {
                        PlayerIconButton(icon = Icons.Filled.Refresh, label = "Neu verbinden", onClick = { reconnectLive(); keepControlsAlive() })
                        if (hasChannels) {
                            PlayerIconButton(
                                icon = Icons.AutoMirrored.Filled.List,
                                label = "Sender",
                                modifier = Modifier.focusRequester(channelsFocus),
                                onClick = { if (!openChannelMenu()) keepControlsAlive() }
                            )
                        }
                    }
                }

                // Rechts: Intro überspringen, nächste Folge, Folgen, Sprache
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)
                ) {
                    if (hasEpisodes) {
                        PlayerIconButton(icon = Icons.Filled.FastForward, label = "Intro überspringen", onClick = { skipIntro(); keepControlsAlive() })
                    }
                    if (nextEpisode != null) {
                        PlayerIconButton(icon = Icons.Filled.SkipNext, label = "Nächste Folge", onClick = { playNextEpisode(); keepControlsAlive() })
                    } else if (nextSeason != null) {
                        PlayerIconButton(icon = Icons.Filled.SkipNext, label = "Nächste Staffel", onClick = { playNextSeason(); keepControlsAlive() })
                    }
                    if (hasEpisodes) {
                        PlayerIconButton(
                            icon = Icons.Filled.VideoLibrary,
                            label = "Folgen",
                            selected = sidePanel == PlayerPanel.EPISODES,
                            modifier = Modifier.focusRequester(episodesFocus),
                            onClick = { sidePanel = PlayerPanel.EPISODES; keepControlsAlive() }
                        )
                    }
                    if (!isLiveStream && availableLanguages.isNotEmpty()) {
                        PlayerIconButton(
                            icon = Icons.Filled.Subtitles,
                            label = "Sprache",
                            selected = sidePanel == PlayerPanel.LANGUAGE,
                            modifier = Modifier.focusRequester(languageFocus),
                            onClick = { sidePanel = PlayerPanel.LANGUAGE; keepControlsAlive() }
                        )
                    }
                }
            }
        }
    }

    /** Rundes Symbol; mit Fokus hell hinterlegt, darunter steht dann, was es tut. */
    @Composable
    private fun PlayerIconButton(
        icon: ImageVector,
        label: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        large: Boolean = false,
        selected: Boolean = false
    ) {
        var focused by remember { mutableStateOf(false) }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(76.dp)) {
            Box(
                modifier = modifier
                    .size(if (large) 50.dp else 44.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            focused -> Color.White
                            selected -> Color.White.copy(alpha = 0.22f)
                            else -> Color.Transparent
                        }
                    )
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (focused) Color.Black else Color.White,
                    modifier = Modifier.size(if (large) 34.dp else 28.dp)
                )
            }
            Text(
                text = label,
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .padding(top = 3.dp)
                    // Lange Beschriftungen dürfen über den Knopf hinausragen (nur eine ist sichtbar)
                    .wrapContentWidth(unbounded = true)
                    .alpha(if (focused) 1f else 0f)
            )
        }
    }

    /** Knopf über dem Bild ("Intro überspringen", "Nächste Folge"). */
    @Composable
    private fun VideoOverlayButton(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
        var focused by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(8.dp)
        Row(
            modifier = modifier
                .clip(shape)
                .background(if (focused) Color.White else Color(0xFF1C1C1C).copy(alpha = 0.85f))
                .border(1.dp, Color.White.copy(alpha = if (focused) 1f else 0.5f), shape)
                .onFocusChanged { focused = it.isFocused }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = if (focused) Color.Black else Color.White, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = label, color = if (focused) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }

    /** Rahmen der Seitenleisten (Folgen, Sprache). */
    @Composable
    private fun SidePanelFrame(content: @Composable ColumnScope.() -> Unit) {
        Column(
            modifier = Modifier
                .width(360.dp)
                .fillMaxHeight()
                .background(BgSurface)
                .padding(16.dp),
            content = content
        )
    }

    /**
     * Folgen-Leiste wie bei Netflix: oben "‹ Staffel N", darunter die Folgen. OK auf "‹ Staffel"
     * zeigt alle Staffeln (und "Filme & Specials") untereinander; die gewählte trägt ein Häkchen.
     */
    @Composable
    private fun EpisodesPanel(onPick: (EpisodeItem, List<EpisodeItem>) -> Unit) {
        val scope = rememberCoroutineScope()
        val currentPath = currentEpisode?.path
        var viewSeason by remember { mutableStateOf(currentSeason) }
        var viewEpisodes by remember { mutableStateOf<List<EpisodeItem>>(seasonEpisodes) }
        var choosingSeason by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(false) }
        var loadFailed by remember { mutableStateOf(false) }
        var loadJob by remember { mutableStateOf<Job?>(null) }
        val listState = rememberLazyListState()
        val itemFocus = remember { FocusRequester() }
        var focusTarget by remember { mutableStateOf(currentPath) }

        // Aus "Weiterschauen" kommen Staffeln und Folgen erst dazu, wenn die Leiste schon offen sein kann
        LaunchedEffect(seasonEpisodes, currentSeason) {
            if (!loading && (viewSeason == null || viewSeason == currentSeason)) {
                viewSeason = currentSeason
                viewEpisodes = seasonEpisodes
            }
        }

        fun seasonLabel(season: SeasonLink?): String = when {
            season == null -> "Folgen"
            season.isMovies -> "Filme & Specials"
            else -> "Staffel ${season.label}"
        }

        fun showSeason(season: SeasonLink) {
            // Die vorher gewählte Staffel darf nicht später noch über diese geschrieben werden
            loadJob?.cancel()
            loading = false
            loadFailed = false
            choosingSeason = false
            viewSeason = season
            if (season == currentSeason) {
                viewEpisodes = seasonEpisodes
                focusTarget = currentPath
                return
            }
            loading = true
            loadJob = scope.launch {
                viewEpisodes = catchingUnlessCancelled { fetchSeasonEpisodes(season) }.getOrDefault(emptyList())
                loadFailed = viewEpisodes.isEmpty()
                loading = false
                focusTarget = viewEpisodes.firstOrNull()?.path
            }
        }

        // Fokus auf die laufende (bzw. erste) Folge oder die gewählte Staffel
        LaunchedEffect(choosingSeason, focusTarget, loading, viewEpisodes) {
            if (loading) return@LaunchedEffect
            val index = if (choosingSeason) {
                seasons.indexOf(viewSeason).coerceAtLeast(0)
            } else {
                viewEpisodes.indexOfFirst { it.path == focusTarget }.coerceAtLeast(0)
            }
            runCatching { listState.scrollToItem((index - 2).coerceAtLeast(0)) }
            delay(80)
            runCatching { itemFocus.requestFocus() }
        }

        SidePanelFrame {
            // ---------- Kopf ----------
            if (choosingSeason) {
                Text(
                    text = animeTitle,
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                val canChoose = seasons.size > 1
                PanelRow(
                    selected = false,
                    enabled = canChoose,
                    onClick = { if (canChoose) choosingSeason = true }
                ) {
                    if (canChoose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Staffel wählen",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = seasonLabel(viewSeason),
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            // ---------- Inhalt ----------
            when {
                choosingSeason -> LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(seasons, key = { it.path }) { season ->
                        val selected = season == viewSeason
                        PanelRow(
                            selected = selected,
                            modifier = if (selected) Modifier.focusRequester(itemFocus) else Modifier,
                            onClick = { showSeason(season) }
                        ) {
                            Box(modifier = Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                                if (selected) {
                                    Icon(imageVector = Icons.Filled.Check, contentDescription = "Gewählt", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            Text(
                                text = seasonLabel(season),
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (season == currentSeason) {
                                Text(text = "läuft", color = AccentCyan, fontSize = 12.sp)
                            }
                        }
                    }
                }

                loading -> Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentCyan)
                }

                loadFailed -> Column {
                    Text(
                        text = "Diese Staffel lässt sich gerade nicht laden.",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                    PanelRow(
                        selected = false,
                        modifier = Modifier.focusRequester(itemFocus),
                        onClick = { viewSeason?.let { showSeason(it) } }
                    ) {
                        Text(text = "Erneut versuchen", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }

                else -> LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(viewEpisodes, key = { it.path }) { episode ->
                        val isCurrent = episode.path == currentPath
                        PanelRow(
                            selected = isCurrent,
                            modifier = if (episode.path == focusTarget) Modifier.focusRequester(itemFocus) else Modifier,
                            onClick = { if (!isCurrent) onPick(episode, viewEpisodes) }
                        ) {
                            Text(
                                text = "${episode.number}",
                                color = if (isCurrent) AccentCyan else TextSecondary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(38.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = episode.displayTitle.ifBlank { "Folge ${episode.number}" },
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isCurrent) Text(text = "Läuft gerade", color = AccentCyan, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    /** Sprachen der aktuellen Folge; die gewählte wird auch für die nächsten Titel gemerkt. */
    @Composable
    private fun LanguagePanel(onPick: (LanguageOption) -> Unit) {
        val active = activeHoster?.language
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(80)
            runCatching { firstFocus.requestFocus() }
        }
        SidePanelFrame {
            Text(text = "Sprache", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(10.dp))
            val languages = availableLanguages
            val focusIndex = languages.indexOf(active).coerceAtLeast(0)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                languages.forEachIndexed { index, language ->
                    PanelRow(
                        selected = language == active,
                        modifier = if (index == focusIndex) Modifier.focusRequester(firstFocus) else Modifier,
                        onClick = { onPick(language) }
                    ) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(language.badgeColorHex)))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = language.shortLabel, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(text = language.fullLabel, color = TextSecondary, fontSize = 12.sp)
                        }
                        if (language == active) {
                            Icon(imageVector = Icons.Filled.Check, contentDescription = "Aktiv", tint = AccentCyan, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PanelRow(
        selected: Boolean,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        content: @Composable RowScope.() -> Unit
    ) {
        var focused by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(10.dp)
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    when {
                        focused -> Color.White.copy(alpha = 0.16f)
                        selected -> Color.White.copy(alpha = 0.10f)
                        else -> Color.Transparent
                    }
                )
                .border(2.dp, if (focused) FocusBorder else Color.Transparent, shape)
                .onFocusChanged { focused = it.isFocused }
                .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }

    // ------------------- Sprache, Staffeln, nächste Folge -------------------

    /** Sprachen, in denen es die aktuelle Folge gibt (aus den Hostern). */
    private val availableLanguages: List<LanguageOption>
        get() = availableHosters.map { it.language }.distinct().sortedBy { it.ordinal }

    /**
     * Sprache im Player wechseln: ersten funktionierenden Hoster dieser Sprache nehmen, an der
     * aktuellen Stelle weiterspielen und die Sprache als Standard für die nächsten Titel merken.
     */
    private fun selectLanguage(language: LanguageOption) {
        LocalStorage.preferredLanguage = language
        selectedLangKey = language.langKey
        val ep = currentEpisode ?: return
        if (activeHoster?.language == language) {
            // Zurück zur laufenden Sprache, während noch nach einer anderen gesucht wird
            if (isResolving && isStreamUsable) {
                resolveJob?.cancel()
                isResolving = false
            }
            return
        }
        val candidates = availableHosters.filter { it.language == language }
        if (candidates.isEmpty()) return
        persistCurrentProgress()
        currentPositionMs = exoPlayer?.currentPosition ?: currentPositionMs
        resolveJob?.cancel()
        failedHosterPaths.removeAll(candidates.map { it.redirectPath }.toSet())
        isResolving = true
        errorMessage = null
        statusMessage = "Starte …"
        resolveJob = lifecycleScope.launch {
            if (!playFirstWorkingHoster(ep, candidates)) {
                switchFailed("In dieser Sprache lässt sich die Folge gerade nicht abspielen.")
            }
        }
    }

    /** Ist noch ein Stream da, der weiterlaufen kann? */
    private val isStreamUsable: Boolean
        get() = exoPlayer?.let { it.playerError == null && it.playbackState != Player.STATE_IDLE } == true

    /**
     * Umschalten (Sprache, nächste Staffel) hat nicht geklappt: Der bisherige Stream läuft weiter, dazu nur ein kurzer
     * Hinweis. Die Fehlerkarte läge sonst über dem Bild, während der Ton weiterläuft.
     */
    private fun switchFailed(message: String) {
        isResolving = false
        if (!isStreamUsable) {
            errorMessage = message
            return
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        if (exoPlayer?.playbackState == Player.STATE_ENDED) stopAtEnd()
    }

    private fun loadSeasonsIfNeeded() {
        if (isLiveStream || animeSlug.isBlank()) return
        val slug = animeSlug
        val needSeasons = seasonsLoadedFor != slug
        // Aus "Weiterschauen" oder vom Handy kommt nur die eine Folge: die ganze Staffel dazuladen,
        // sonst fehlen Folgenliste und "Nächste Folge"
        val needEpisodes = needsSeasonEpisodes()
        if (!needSeasons && !needEpisodes) return
        if (needSeasons) {
            seasonsLoadedFor = slug
            seasons = emptyList()
            titleDescription = ""
        }
        lifecycleScope.launch {
            var loaded: AnimeDetail? = null
            // Ein kurzer Aussetzer soll nicht den ganzen Titel über Folgenliste und "Nächste Folge" kosten
            for (waitMs in TitlePreview.START_RETRY_DELAYS_MS) {
                delay(waitMs)
                if (animeSlug != slug) return@launch
                val detail = loaded ?: catchingUnlessCancelled { fetchDetailFor(slug, null) }.getOrNull() ?: continue
                loaded = detail
                if (animeSlug != slug) return@launch
                if (needSeasons) {
                    seasons = detail.seasons
                    titleDescription = detail.description
                }
                val episode = currentEpisode ?: return@launch
                if (!needsSeasonEpisodes()) return@launch
                val episodes = if (detail.episodes.any { it.path == episode.path }) {
                    detail.episodes
                } else {
                    val season = detail.seasons.firstOrNull { it.label == episode.seasonLabel } ?: return@launch
                    catchingUnlessCancelled { fetchDetailFor(slug, season.path).episodes }.getOrNull() ?: continue
                }
                if (animeSlug == slug && currentEpisode?.path == episode.path && episodes.any { it.path == episode.path }) {
                    seasonEpisodes = ArrayList(episodes)
                }
                return@launch
            }
            // Mit der nächsten Folge erneut versuchen
            if (loaded == null && needSeasons && seasonsLoadedFor == slug) seasonsLoadedFor = ""
        }
    }

    /** Fehlt die Staffel zur laufenden Folge (nur die Folge selbst bekannt)? */
    private fun needsSeasonEpisodes(): Boolean {
        val episode = currentEpisode ?: return false
        return seasonEpisodes.size <= 1 || seasonEpisodes.none { it.path == episode.path }
    }

    /** Staffel der laufenden Folge. */
    private val currentSeason: SeasonLink?
        get() = currentEpisode?.seasonLabel?.let { label -> seasons.firstOrNull { it.label == label } }

    /** Nächste reguläre Staffel nach der laufenden (ohne "Filme"). */
    private fun findNextSeason(): SeasonLink? = currentEpisode?.let { seasons.nextAfter(it.seasonLabel) }

    /**
     * Erste Folge der nächsten Staffel, sobald die letzte Folge der laufenden fast zu Ende ist: Dann zeigt
     * "Weiterschauen" gleich dorthin, und der Wechsel geht ohne Warten.
     */
    private fun prefetchNextSeason() {
        if (durationMs <= 0L || currentPositionMs < durationMs * 0.9f || findNextEpisode() != null) return
        val season = findNextSeason() ?: return
        if (upcomingSeason == season) return
        val slug = animeSlug
        upcomingSeason = season
        upcomingEpisodes = emptyList()
        lifecycleScope.launch {
            val episodes = catchingUnlessCancelled { fetchSeasonEpisodes(season) }.getOrDefault(emptyList())
            if (animeSlug != slug || upcomingSeason != season) return@launch
            // Nicht geladen: beim nächsten Speichern nochmal versuchen
            if (episodes.isEmpty()) upcomingSeason = null else upcomingEpisodes = episodes
        }
    }

    /** Folgen der Staffel, falls sie schon im Voraus geladen sind; sonst jetzt laden. */
    private suspend fun episodesOfNextSeason(season: SeasonLink): List<EpisodeItem> =
        upcomingEpisodes.takeIf { upcomingSeason == season && it.isNotEmpty() }
            ?: catchingUnlessCancelled { fetchSeasonEpisodes(season) }.getOrDefault(emptyList())

    private suspend fun fetchSeasonEpisodes(season: SeasonLink): List<EpisodeItem> =
        fetchDetailFor(animeSlug, season.path).episodes

    private suspend fun fetchDetailFor(slug: String, seasonPath: String?): AnimeDetail = withContext(Dispatchers.IO) {
        when {
            FilmpalastScraper.isFilmpalastSlug(slug) -> FilmpalastScraper.fetchDetail(slug)
            HdFilmeScraper.isHdFilmeSlug(slug) -> HdFilmeScraper.fetchDetail(slug, seasonPath)
            SerienStreamScraper.isStoSlug(slug) -> SerienStreamScraper.fetchDetail(slug, seasonPath)
            KissAsianScraper.isKissAsianSlug(slug) -> KissAsianScraper.fetchDetail(slug, seasonPath)
            else -> AniWorldScraper.fetchAnimeDetail(slug, seasonPath)
        }
    }

    /** Folge aus einer (evtl. anderen) Staffel spielen. */
    private fun playEpisodeOf(episode: EpisodeItem, episodes: List<EpisodeItem>) {
        persistCurrentProgress()
        seasonEpisodes = ArrayList(episodes)
        loadEpisodeAndPlay(episode)
    }

    private fun playNextEpisode() {
        val next = findNextEpisode() ?: return
        persistCurrentProgress()
        loadEpisodeAndPlay(next)
    }

    /** Erste Folge der nächsten Staffel spielen. */
    private fun playNextSeason() {
        val next = findNextSeason() ?: return
        val slug = animeSlug
        val episodePath = currentEpisode?.path
        // Als resolveJob: Wird inzwischen etwas anderes gestartet, bricht das hier ab
        resolveJob?.cancel()
        isResolving = true
        statusMessage = "Lade nächste Staffel …"
        resolveJob = lifecycleScope.launch {
            val episodes = episodesOfNextSeason(next)
            if (animeSlug != slug || currentEpisode?.path != episodePath) return@launch
            val first = episodes.firstOrNull()
            // playEpisodeOf ersetzt diesen Job; danach darf hier nichts mehr kommen
            if (first != null) playEpisodeOf(first, episodes) else switchFailed("Die nächste Staffel lässt sich gerade nicht laden.")
        }
    }

    private fun togglePause() {
        val player = exoPlayer ?: return
        if (player.playWhenReady) {
            player.pause()
        } else {
            // Nach dem Ende spielt "Abspielen" wieder von vorne
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            player.play()
        }
    }

    /** Ende ohne weitere Folge: Der Knopf zeigt wieder "Abspielen". */
    private fun stopAtEnd() {
        exoPlayer?.pause()
        keepControlsAlive()
    }

    /** Startet den Live-Sender (neu) am aktuellen Live-Punkt. */
    private fun playLive() {
        val url = directStreamUrl ?: return
        val ep = currentEpisode ?: return
        errorMessage = null
        isResolving = false
        startExoPlayer(
            ep,
            ResolvedStream(
                streamUrl = url,
                isHls = LiveTvRepository.isLikelyHls(url),
                hosterName = "Live TV",
                language = LanguageOption.GER_DUB,
                headers = streamHeaders
            )
        )
    }

    private fun reconnectLive() {
        resolveJob?.cancel()
        liveRetryCount = 0
        playLive()
    }

    private fun handleLiveError(error: PlaybackException) {
        // Nach Pause oder Hänger zu weit hinter dem Live-Punkt: einfach zum aktuellen Live-Punkt springen
        val player = exoPlayer
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && player != null) {
            player.seekToDefaultPosition()
            player.prepare()
            return
        }
        reconnectLive(error.errorCodeName)
    }

    /**
     * Lief der Sender eine Weile, bekommt der nächste Aussetzer wieder alle Versuche. Bricht er dagegen
     * jedes Mal gleich wieder ab, kommt nach dem letzten Versuch die Fehlermeldung statt einer Endlosschleife.
     */
    private fun resetRetriesAfterStableRun() {
        if (liveRunningSince > 0L && System.currentTimeMillis() - liveRunningSince > LIVE_STABLE_MS) liveRetryCount = 0
        liveRunningSince = 0L
    }

    /** Kurze Aussetzer der Quelle selbst abfangen, statt sofort einen Fehler zu zeigen. */
    private fun reconnectLive(reason: String) {
        liveStallSince = 0L
        resetRetriesAfterStableRun()
        if (liveRetryCount < MAX_LIVE_RETRIES) {
            liveRetryCount++
            isResolving = true
            statusMessage = "Verbindung unterbrochen – verbinde neu ($liveRetryCount/$MAX_LIVE_RETRIES)..."
            resolveJob?.cancel()
            resolveJob = lifecycleScope.launch {
                delay(2_000L * liveRetryCount)
                playLive()
            }
            return
        }
        isResolving = false
        errorMessage = if (isDirectVod) {
            "Der Titel ist gerade nicht erreichbar ($reason)."
        } else {
            "Der Sender ist gerade nicht erreichbar ($reason)."
        }
    }

    /** Live-Sender hängt (puffert ohne Fortschritt): nach einer Weile selbst neu verbinden. */
    private fun checkLiveStall(player: ExoPlayer) {
        val stalled = isLiveStream && !isResolving && errorMessage == null && player.playWhenReady &&
            player.playbackState == Player.STATE_BUFFERING
        if (!stalled) {
            liveStallSince = 0L
            return
        }
        val now = System.currentTimeMillis()
        if (liveStallSince == 0L) {
            liveStallSince = now
        } else if (now - liveStallSince > LIVE_STALL_MS) {
            reconnectLive("Sender hängt")
        }
    }

    private fun loadEpisodeAndPlay(episode: EpisodeItem) {
        resolveJob?.cancel()
        persistCurrentProgress()
        isLiveStream = false
        isDirectVod = false
        directStreamUrl = null
        currentPositionMs = 0L
        durationMs = 0L
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()

        currentEpisode = episode
        failedHosterPaths.clear()
        // Gehört zur vorigen Folge; nach der Rückkehr aus dem Hintergrund liefe sonst deren Stream
        activeHoster = null
        availableHosters = emptyList()
        isResolving = true
        errorMessage = null
        statusMessage = "Lade Folge ${episode.number} …"
        sidePanel = null
        loadSeasonsIfNeeded()

        resolveJob = lifecycleScope.launch {
            val loaded = catchingUnlessCancelled {
                when {
                    // Nur das eindeutige Präfix: AniWorld-Pfade (/anime/stream/...) enthalten ebenfalls "/stream/"
                    FilmpalastScraper.isFilmpalastEpisodePath(episode.path) -> {
                        FilmpalastScraper.fetchHostersForFilm(episode.path)
                    }
                    episode.path.startsWith("sto_") || episode.path.startsWith("/serie/") -> {
                        SerienStreamScraper.fetchEpisodeHosters(episode.path)
                    }
                    KissAsianScraper.isKissAsianEpisodePath(episode.path) -> {
                        KissAsianScraper.fetchEpisodeHosters(episode.path)
                    }
                    episode.path.startsWith("hdfilme_") -> {
                        HdFilmeScraper.fetchHostersForEpisode(episode.path)
                    }
                    else -> {
                        AniWorldScraper.fetchEpisodeHosters(episode.path)
                    }
                }
            }
            val hosters = loaded.getOrDefault(emptyList())

            if (hosters.isEmpty()) {
                isResolving = false
                errorMessage = loaded.exceptionOrNull()?.let { loadErrorMessage(it) } ?: "Keine Streams für diese Episode gefunden."
                return@launch
            }

            availableHosters = hosters

            // Zuerst Hoster mit der bevorzugten Sprache probieren, danach andere Sprachen als Fallback
            val orderedCandidates = hosters.sortedWith(
                compareBy<HosterLink> { if (it.langKey == selectedLangKey) 0 else 1 }
            )

            if (!playFirstWorkingHoster(episode, orderedCandidates)) {
                isResolving = false
                errorMessage = "Dieser Titel lässt sich gerade nicht abspielen. Bitte später erneut versuchen."
            }
        }
    }

    /**
     * Probiert die Hoster der Reihe nach durch und startet den ersten, der sich auflösen lässt.
     * Nicht auflösbare Hoster werden gemerkt, damit ein späterer Fallback sie überspringt.
     */
    private suspend fun playFirstWorkingHoster(episode: EpisodeItem, candidates: List<HosterLink>): Boolean {
        for (candidate in candidates) {
            if (candidate.redirectPath in failedHosterPaths) continue
            statusMessage = "Starte …"
            val resolved = catchingUnlessCancelled { StreamResolver.resolveHoster(candidate) }.getOrNull()
            // Inzwischen etwas anderes gestartet: Abbruch nicht als kaputten Hoster werten
            currentCoroutineContext().ensureActive()
            if (resolved != null) {
                activeHoster = candidate
                isResolving = false
                startExoPlayer(episode, resolved)
                return true
            }
            failedHosterPaths.add(candidate.redirectPath)
        }
        return false
    }

    /** Automatischer Fallback nach einem Wiedergabefehler: alle übrigen Hoster nacheinander probieren. */
    private fun fallbackToRemainingHosters(error: PlaybackException) {
        val ep = currentEpisode ?: return
        val remaining = availableHosters
            .filter { it.redirectPath !in failedHosterPaths }
            .sortedBy {
                when (it.langKey) {
                    selectedLangKey -> 0
                    // Sonst bei der Sprache bleiben, die gerade läuft
                    activeHoster?.langKey -> 1
                    else -> 2
                }
            }
        if (remaining.isEmpty()) {
            isResolving = false
            errorMessage = "Wiedergabe abgebrochen (${error.errorCodeName}). Bitte erneut versuchen."
            return
        }

        persistCurrentProgress()
        isResolving = true
        errorMessage = null
        resolveJob?.cancel()
        resolveJob = lifecycleScope.launch {
            if (!playFirstWorkingHoster(ep, remaining)) {
                isResolving = false
                errorMessage = "Wiedergabe abgebrochen (${error.errorCodeName}). Bitte erneut versuchen."
            }
        }
    }

    private fun resolveAndPlaySingleHoster(hoster: HosterLink) {
        val ep = currentEpisode ?: return
        persistCurrentProgress()
        isResolving = true
        errorMessage = null
        statusMessage = "Starte …"

        resolveJob?.cancel()
        resolveJob = lifecycleScope.launch {
            val result = catchingUnlessCancelled { StreamResolver.resolveHoster(hoster) }
            ensureActive()
            result.onSuccess { resolved ->
                activeHoster = hoster
                isResolving = false
                startExoPlayer(ep, resolved)
            }.onFailure {
                isResolving = false
                errorMessage = "Wiedergabe fehlgeschlagen. Bitte erneut versuchen."
            }
        }
    }

    private fun startExoPlayer(episode: EpisodeItem, stream: ResolvedStream) {
        if (inBackground) {
            // Stream wurde erst nach der Home-Taste gefunden: beim Zurückkommen starten (siehe onStart)
            releasedInBackground = true
            return
        }
        // Adressen eigener Listen enthalten Benutzername und Passwort: nie im Klartext ins Protokoll
        Log.i("PlayerActivity", "Starting ExoPlayer url=${LiveTvRepository.maskCredentials(stream.streamUrl)}")
        val resumePos = if (isLiveStream) {
            0L
        } else if (currentPositionMs > 5_000L) {
            currentPositionMs
        } else {
            LocalStorage.getSavedPositionForEpisode(episode.path)
        }

        releasePlayer()

        val nonUaHeaders = stream.headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
        val httpFactory = OkHttpDataSource.Factory(HttpClient.okHttp)
            .setUserAgent(stream.headers["User-Agent"] ?: HttpClient.USER_AGENT)
            .setDefaultRequestProperties(nonUaHeaders)

        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val renderersFactory = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)

        val player = ExoPlayer.Builder(this)
            .setRenderersFactory(renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, true)
                setHandleAudioBecomingNoisy(true)
                setWakeMode(C.WAKE_MODE_NETWORK)
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        isBuffering = playbackState == Player.STATE_BUFFERING
                        if (playbackState == Player.STATE_READY && liveRunningSince == 0L) {
                            liveRunningSince = System.currentTimeMillis()
                        }
                        if (isLiveStream && playbackState == Player.STATE_ENDED) {
                            reconnectLive("Sender unterbrochen")
                        }
                        if (isDirectVod && playbackState == Player.STATE_ENDED) stopAtEnd()
                        if (!isLiveStream && !isDirectVod && playbackState == Player.STATE_ENDED) {
                            LocalStorage.markEpisodeWatched(episode.path)
                            val next = findNextEpisode()
                            if (next != null) {
                                currentPositionMs = 0L
                                loadEpisodeAndPlay(next)
                            } else if (findNextSeason() != null) {
                                currentPositionMs = 0L
                                playNextSeason()
                            } else {
                                stopAtEnd()
                            }
                        }
                    }

                    override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
                        this@PlayerActivity.playWhenReady = ready
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (isLiveStream || isDirectVod) {
                            handleLiveError(error)
                            return
                        }
                        // Automatischer Hoster-Fallback bei Stream-Abbruch
                        val current = activeHoster
                        if (current != null) {
                            failedHosterPaths.add(current.redirectPath)
                            StreamResolver.invalidateCache(current.redirectPath)
                        }
                        fallbackToRemainingHosters(error)
                    }
                })
            }

        val mediaItemBuilder = MediaItem.Builder().setUri(stream.streamUrl)
        if (stream.isHls) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        player.setMediaItem(mediaItemBuilder.build())
        if (!isLiveStream && resumePos > 0L) {
            player.seekTo(resumePos)
        }
        player.playWhenReady = true
        playWhenReady = true
        player.prepare()

        exoPlayer = player
        keepControlsAlive()
    }

    private fun findNextEpisode(): EpisodeItem? {
        val current = currentEpisode ?: return null
        val idx = seasonEpisodes.indexOfFirst { it.path == current.path }
        return if (idx >= 0 && idx + 1 < seasonEpisodes.size) {
            seasonEpisodes[idx + 1]
        } else null
    }

    private fun seekBy(deltaMs: Long) {
        // Live-Sender haben keine Zeitleiste: Spulen (auch vom Handy) ignorieren
        if (isLiveStream) return
        val p = exoPlayer ?: return
        val dur = p.duration
        val target = (p.currentPosition + deltaMs).coerceAtLeast(0L)
        p.seekTo(if (dur != C.TIME_UNSET && dur > 0) target.coerceAtMost(dur) else target)
        currentPositionMs = p.currentPosition
    }

    /** "Intro überspringen" – aus der Leiste jederzeit, über dem Bild nur in den ersten Minuten. */
    private fun skipIntro() {
        seekBy(IntroSkip.SKIP_MS)
        introSkip = IntroSkip(currentEpisode?.path, currentPositionMs, System.currentTimeMillis())
    }

    private fun keepControlsAlive() {
        controlsVisible = true
        lastInteractionTime = System.currentTimeMillis()
    }

    /**
     * Vor dem Wechsel auf einen anderen Titel: Fortschritt der laufenden Folge noch unter ihrem eigenen Titel
     * sichern und sie dann vergessen, damit sie nicht unter dem neuen Titel gespeichert wird.
     */
    private fun leaveCurrentTitle(newSlug: String) {
        // "Weiterschauen" kennt pro Serie nur eine Stelle – bei derselben Serie gilt die gerade vom Handy geschickte
        if (newSlug.isBlank() || newSlug != animeSlug) {
            persistCurrentProgress()
            // Gehört zum alten Titel; bei HD-Filme heißt die Staffel in jeder Serie gleich ("2") und passte sonst auch hier
            upcomingSeason = null
            upcomingEpisodes = emptyList()
        }
        currentEpisode = null
    }

    private fun persistCurrentProgress() {
        // Titel aus eigenen Listen gehören nicht in "Weiterschauen" (die Adresse enthält Zugangsdaten)
        if (isLiveStream || isDirectVod) return
        val ep = currentEpisode ?: return
        val p = exoPlayer ?: return
        val pos = p.currentPosition
        val dur = p.duration
        if (pos < 5_000L || dur <= 0L) return

        prefetchNextSeason()
        val nextSeason = findNextSeason()
        LocalStorage.saveWatchProgress(
            WatchProgressEntry(
                animeSlug = animeSlug,
                animeTitle = animeTitle,
                coverUrl = coverUrl,
                seasonLabel = ep.seasonLabel,
                episodeNumber = ep.number,
                episodeTitle = ep.displayTitle,
                episodePath = ep.path,
                preferredLangKey = selectedLangKey,
                positionMs = pos,
                durationMs = dur,
                updatedAt = System.currentTimeMillis()
            ),
            next = findNextEpisode() ?: upcomingEpisodes.firstOrNull()?.takeIf { nextSeason != null && upcomingSeason == nextSeason },
            isLast = findNextEpisode() == null && nextSeason == null && currentSeason != null && !needsSeasonEpisodes()
        )
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Offene Senderwahl bekommt alle Tasten (auch das Loslassen, damit nichts dahinter auslöst)
        val menu = channelMenuNode
        if (menu != null) {
            handleChannelMenuEvent(event, menu)
            return true
        }
        // Live-Sender aus Live TV: OK öffnet die Senderwahl des Ordners (wie die OK-Taste am Fernseher). Sind die
        // Leisten zu sehen, gehört OK dem gewählten Knopf (Sender, Pause, Neu verbinden)
        if (event.action == KeyEvent.ACTION_DOWN && isLiveStream && channelFolderId != null &&
            errorMessage == null && sidePanel == null && !controlsVisible &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER)
        ) {
            if (openChannelMenu()) return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            val wasPauseInfo = pauseInfoVisible
            lastInteractionTime = System.currentTimeMillis()

            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_HEADSETHOOK -> {
                    togglePause()
                    keepControlsAlive()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    exoPlayer?.play()
                    keepControlsAlive()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    exoPlayer?.pause()
                    keepControlsAlive()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    seekBy(30_000L)
                    keepControlsAlive()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    seekBy(-15_000L)
                    keepControlsAlive()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    // Zuerst eine offene Seitenleiste schließen, sonst den Player beenden
                    if (sidePanel != null) {
                        sidePanel = null
                        keepControlsAlive()
                        return true
                    }
                    persistCurrentProgress()
                    finish()
                    return true
                }
            }

            // Pausen-Ansicht: OK spielt weiter, jede andere Taste zeigt die Leisten
            if (wasPauseInfo) {
                if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER) {
                    exoPlayer?.play()
                }
                keepControlsAlive()
                return true
            }

            // Leisten ausgeblendet: Steuerkreuz steuert direkt Play/Pause und Spulen
            if (!controlsVisible && sidePanel == null && errorMessage == null) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER -> {
                        // "Intro überspringen"/"Nächste Folge" hat dann den Fokus und bekommt das OK
                        if (overlayButtonVisible) return super.dispatchKeyEvent(event)
                        togglePause()
                        keepControlsAlive()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        seekBy(-10_000L)
                        keepControlsAlive()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        seekBy(10_000L)
                        keepControlsAlive()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        keepControlsAlive()
                        return true
                    }
                }
            } else {
                keepControlsAlive()
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /** Einträge eines Ordners in der Senderwahl: erst Unterordner, dann Favoriten, dann die übrigen Sender. */
    private fun channelMenuItems(node: LiveTvNode): List<Any> {
        val favorites = LocalStorage.favoriteChannelsFlow.value
        val (fav, rest) = node.channels.partition { it.streamUrl in favorites }
        return node.children + fav + rest
    }

    /** OK kurz = wie bisher; OK gehalten = Optionen zum Sender; Optionen haben eigene Tasten. */
    private fun handleChannelMenuEvent(event: KeyEvent, node: LiveTvNode) {
        val isCenter = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER ||
            event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        channelMenuLastInput = System.currentTimeMillis()
        if (isCenter) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    menuCenterDown = true
                    menuLongHandled = false
                } else if (menuCenterDown && !menuLongHandled) {
                    // Lang gehalten: Optionen zum gewählten Sender
                    menuLongHandled = true
                    if (channelOptions == null) {
                        (channelMenuItems(node).getOrNull(channelMenuIndex) as? LiveTvChannel)?.let {
                            channelOptions = it
                            channelOptionsIndex = 0
                        }
                    }
                }
                KeyEvent.ACTION_UP -> {
                    val shortPress = menuCenterDown && !menuLongHandled
                    menuCenterDown = false
                    if (shortPress) {
                        val options = channelOptions
                        if (options != null) runChannelOption(options, node) else handleChannelMenuKey(KeyEvent.KEYCODE_DPAD_CENTER, node)
                    }
                }
            }
            return
        }
        if (event.action != KeyEvent.ACTION_DOWN) return
        if (channelOptions != null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> channelOptionsIndex = 0
                KeyEvent.KEYCODE_DPAD_DOWN -> channelOptionsIndex = 1
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU -> channelOptions = null
            }
            return
        }
        handleChannelMenuKey(event.keyCode, node)
    }

    private fun runChannelOption(channel: LiveTvChannel, node: LiveTvNode) {
        channelOptions = null
        if (channelOptionsIndex == 0) {
            closeChannelMenu()
            channelFolderId = node.id
            startChannelFromMenu(channel, node)
        } else {
            LocalStorage.toggleFavoriteChannel(channel.streamUrl)
            // Auswahl bleibt auf dem Sender, auch wenn er durch das Favorisieren nach oben/unten wandert
            channelMenuIndex = channelMenuItems(node).indexOfFirst { (it as? LiveTvChannel)?.streamUrl == channel.streamUrl }
                .coerceAtLeast(0)
        }
    }

    /** Schließt die Senderwahl samt Optionen; blieben die stehen, wären sie beim nächsten Öffnen für den falschen Sender offen. */
    private fun closeChannelMenu() {
        channelMenuNode = null
        channelOptions = null
        menuCenterDown = false
    }

    private fun openChannelMenu(): Boolean {
        val node = channelFolderId?.let { LiveTvRepository.findFolder(it) } ?: return false
        val items = channelMenuItems(node)
        if (items.isEmpty()) return false
        channelMenuIndex = items.indexOfFirst { (it as? LiveTvChannel)?.streamUrl == directStreamUrl }.coerceAtLeast(0)
        channelMenuLastInput = System.currentTimeMillis()
        channelMenuNode = node
        controlsVisible = false
        return true
    }

    private fun handleChannelMenuKey(keyCode: Int, node: LiveTvNode) {
        channelMenuLastInput = System.currentTimeMillis()
        val items = channelMenuItems(node)
        val last = (items.size - 1).coerceAtLeast(0)
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> channelMenuIndex = (channelMenuIndex - 1).coerceIn(0, last)
            KeyEvent.KEYCODE_DPAD_DOWN -> channelMenuIndex = (channelMenuIndex + 1).coerceIn(0, last)
            // Links/Rechts: eine Seite zurück bzw. weiter
            KeyEvent.KEYCODE_DPAD_LEFT -> channelMenuIndex = (channelMenuIndex - channelMenuPageSize).coerceIn(0, last)
            KeyEvent.KEYCODE_DPAD_RIGHT -> channelMenuIndex = (channelMenuIndex + channelMenuPageSize).coerceIn(0, last)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                when (val item = items.getOrNull(channelMenuIndex)) {
                    is LiveTvNode -> {
                        channelMenuNode = item
                        channelMenuIndex = 0
                    }
                    is LiveTvChannel -> {
                        closeChannelMenu()
                        channelFolderId = node.id
                        startChannelFromMenu(item, node)
                    }
                }
            }
            // Play/Pause: in den übergeordneten Ordner
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                val parent = LiveTvRepository.parentFolder(node.id) ?: return
                channelMenuNode = parent
                channelMenuIndex = channelMenuItems(parent).indexOfFirst { (it as? LiveTvNode)?.id == node.id }.coerceAtLeast(0)
            }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU -> closeChannelMenu()
        }
    }

    /** Sender aus der Senderwahl starten (Serienfolgen bekommen den Serientitel davor). */
    private fun startChannelFromMenu(channel: LiveTvChannel, folder: LiveTvNode) {
        val parent = LiveTvRepository.parentFolder(folder.id)
        val showTitle = if (folder.title.startsWith("Staffel ") || folder.title == "Weitere") parent?.title else folder.title
        val title = if (showTitle != null && EPISODE_NAME.matches(channel.name)) {
            "$showTitle · ${channel.name}"
        } else {
            channel.name
        }
        handleIntent(
            liveIntent(this, title, channel.streamUrl, channel.logoUrl, HashMap(channel.headers), folder.id)
        )
    }

    @Composable
    private fun ChannelMenuOverlay(node: LiveTvNode) {
        // Neu zeichnen, wenn sich die Favoriten ändern
        val favorites by LocalStorage.favoriteChannelsFlow.collectAsState()
        val items = remember(node, favorites) { channelMenuItems(node) }
        val listState = rememberLazyListState()
        val index = channelMenuIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        // Auswahl immer sichtbar halten
        LaunchedEffect(node.id, index) {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isNotEmpty()) channelMenuPageSize = (visible.size - 1).coerceAtLeast(1)
            val first = visible.firstOrNull()?.index ?: 0
            val lastVisible = visible.lastOrNull()?.index ?: 0
            if (visible.isEmpty() || index < first + 1 || index > lastVisible - 1) {
                listState.scrollToItem((index - channelMenuPageSize / 2).coerceAtLeast(0))
            }
        }
        // Ohne Eingabe nach einer Weile wieder schließen
        LaunchedEffect(channelMenuLastInput) {
            delay(CHANNEL_MENU_HIDE_MS)
            if (System.currentTimeMillis() - channelMenuLastInput >= CHANNEL_MENU_HIDE_MS) closeChannelMenu()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(520.dp)
                    .background(BgPrimary.copy(alpha = 0.95f))
                    .padding(horizontal = 24.dp, vertical = 20.dp)
            ) {
                Text(
                    text = listOf(node.icon, node.title).filter { it.isNotBlank() }.joinToString(" "),
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val hasParent = LiveTvRepository.parentFolder(node.id) != null
                Text(
                    text = "${index + 1} / ${items.size}" +
                        (if (hasParent) "  ·  ▶❚❚ übergeordneter Ordner" else "") + "  ·  ◀ ▶ Seite",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                channelOptions?.let { channel ->
                    ChannelOptionsBox(channel = channel, isFavorite = channel.streamUrl in favorites)
                    Spacer(modifier = Modifier.height(10.dp))
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(items.size) { i ->
                        val item = items[i]
                        val selected = i == index
                        val playing = (item as? LiveTvChannel)?.streamUrl == directStreamUrl
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) AccentCyan.copy(alpha = 0.22f) else Color.Transparent)
                                .border(
                                    width = if (selected) 2.dp else 0.dp,
                                    color = if (selected) AccentCyan else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when (item) {
                                is LiveTvNode -> {
                                    Text("📁", fontSize = 18.sp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = item.title,
                                        color = TextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("${item.total}", color = TextMuted, fontSize = 13.sp)
                                }
                                is LiveTvChannel -> {
                                    Text(
                                        text = "${i + 1 - node.children.size}",
                                        color = TextMuted,
                                        fontSize = 13.sp,
                                        modifier = Modifier.width(44.dp)
                                    )
                                    if (item.streamUrl in favorites) {
                                        Text("★", color = Color(0xFFFFC94D), fontSize = 14.sp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = item.name,
                                        color = if (playing) AccentCyan else TextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = if (playing || selected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (playing) Text("▶", color = AccentCyan, fontSize = 14.sp)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }
            }
        }
    }

    /** Optionen zum Sender: oben Abspielen, darunter Favorisieren (Hoch/Runter wählt, OK bestätigt). */
    @Composable
    private fun ChannelOptionsBox(channel: LiveTvChannel, isFavorite: Boolean) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(BgElevated)
                .border(1.dp, AccentCyan.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                .padding(10.dp)
        ) {
            Text(
                text = channel.name,
                color = TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
            )
            listOf("▶  Abspielen", if (isFavorite) "☆  Aus Favoriten entfernen" else "★  Favorisieren").forEachIndexed { i, label ->
                val selected = i == channelOptionsIndex
                Text(
                    text = label,
                    color = if (selected) Color.White else TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) AccentCyan.copy(alpha = 0.35f) else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        persistCurrentProgress()
        exoPlayer?.pause()
        // Ab jetzt würde ein Titel vom Handy in diesem Player verloren gehen
        if (isFinishing) detachRemote()
    }

    override fun onStart() {
        super.onStart()
        inBackground = false
        // Nach Home-Taste/Bildschirmschoner wurde der Player in onStop freigegeben: an gleicher Stelle neu starten
        if (releasedInBackground) {
            releasedInBackground = false
            // Eine neue Folge oder ein neuer Sender lädt schon: nicht zusätzlich den alten Stream starten
            if (isResolving && resolveJob?.isActive == true) return
            when {
                isLiveStream || isDirectVod -> reconnectLive()
                activeHoster != null -> resolveAndPlaySingleHoster(activeHoster!!)
                else -> currentEpisode?.let { loadEpisodeAndPlay(it) }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        inBackground = true
        persistCurrentProgress()
        if (exoPlayer != null && !isFinishing) {
            releasedInBackground = true
        }
        releasePlayer()
    }

    override fun onDestroy() {
        super.onDestroy()
        detachRemote()
        resolveJob?.cancel()
        releasePlayer()
    }

    private fun releasePlayer() {
        exoPlayer?.release()
        exoPlayer = null
    }

    private fun enterFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
    }

    companion object {
        /** Kennzeichnet Live-Sender im Status für die Handy-Fernbedienung. */
        const val LIVE_SEASON_LABEL = "LIVE"
        private const val MAX_LIVE_RETRIES = 3
        /** Länger als [LIVE_STALL_MS]: Ein Sender, der nur kurz anläuft und dann hängt, gilt nicht als stabil. */
        private const val LIVE_STABLE_MS = 45_000L
        /** So lange darf ein Live-Sender puffern, bevor neu verbunden wird. */
        private const val LIVE_STALL_MS = 15_000L
        /** Senderwahl ohne Eingabe nach so langer Zeit schließen. */
        private const val CHANNEL_MENU_HIDE_MS = 20_000L
        private val EPISODE_NAME = Regex("^S\\d+ E\\d+.*")

        /** Leisten nach so langer Zeit ohne Eingabe ausblenden. */
        private const val CONTROLS_HIDE_MS = 5_000L
        /** Pausen-Ansicht erst nach kurzer Pause zeigen (kurzes Anhalten soll das Bild nicht verdecken). */
        private const val PAUSE_INFO_DELAY_MS = 2_500L
        /** So lange steht "Intro überspringen" ohne Leisten im Bild und bekommt das OK. */
        private const val INTRO_BUTTON_MS = 10_000L
        /** "Nächste Folge" erscheint in den letzten 100 Sekunden (Abspann). */
        private const val CREDITS_WINDOW_MS = 100_000L

        const val EXTRA_IS_LIVE = "extra_is_live"
        const val EXTRA_DIRECT_STREAM_URL = "extra_direct_stream_url"
        const val EXTRA_STREAM_HEADERS = "extra_stream_headers"
        private const val EXTRA_ANIME_SLUG = "extra_anime_slug"
        private const val EXTRA_ANIME_TITLE = "extra_anime_title"
        private const val EXTRA_COVER_URL = "extra_cover_url"
        private const val EXTRA_EPISODE = "extra_episode"
        private const val EXTRA_SEASON_EPISODES = "extra_season_episodes"
        private const val EXTRA_PREFERRED_LANG_KEY = "extra_preferred_lang_key"
        /** Ordner des Live-Senders (Live TV): OK öffnet die Senderwahl dieses Ordners. */
        private const val EXTRA_FOLDER_ID = "extra_folder_id"

        fun liveIntent(
            context: Context,
            channelName: String,
            streamUrl: String,
            logoUrl: String = "",
            headers: HashMap<String, String> = HashMap(),
            folderId: String? = null
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(EXTRA_IS_LIVE, true)
            putExtra(EXTRA_FOLDER_ID, folderId)
            putExtra(EXTRA_ANIME_TITLE, channelName)
            putExtra(EXTRA_COVER_URL, logoUrl)
            putExtra(EXTRA_DIRECT_STREAM_URL, streamUrl)
            putExtra(EXTRA_STREAM_HEADERS, headers)
        }

        fun intent(
            context: Context,
            animeSlug: String,
            animeTitle: String,
            coverUrl: String,
            episode: EpisodeItem,
            seasonEpisodes: ArrayList<EpisodeItem>,
            preferredLangKey: Int
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(EXTRA_ANIME_SLUG, animeSlug)
            putExtra(EXTRA_ANIME_TITLE, animeTitle)
            putExtra(EXTRA_COVER_URL, coverUrl)
            putExtra(EXTRA_EPISODE, episode)
            putExtra(EXTRA_SEASON_EPISODES, seasonEpisodes)
            putExtra(EXTRA_PREFERRED_LANG_KEY, preferredLangKey)
        }
    }
}

/** Seitenleiste rechts über dem Bild. */
private enum class PlayerPanel { EPISODES, LANGUAGE }
