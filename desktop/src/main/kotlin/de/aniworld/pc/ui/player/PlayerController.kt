package de.aniworld.pc.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.aniworld.pc.cast.PcCastManager
import de.aniworld.pc.platform.VlcSupport
import de.aniworld.tv.cast.CastStatus
import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.AnimeDetail
import de.aniworld.tv.data.model.SeasonLink
import de.aniworld.tv.data.model.HosterLink
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.ResolvedStream
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.data.model.nextAfter
import de.aniworld.tv.data.remote.AniWorldScraper
import de.aniworld.tv.data.remote.FilmpalastScraper
import de.aniworld.tv.data.remote.HdFilmeScraper
import de.aniworld.tv.data.remote.HttpClient
import de.aniworld.tv.data.remote.KissAsianScraper
import de.aniworld.tv.data.remote.LiveTvRepository
import de.aniworld.tv.data.remote.SerienStreamScraper
import de.aniworld.tv.data.remote.StreamResolver
import de.aniworld.tv.data.remote.TitlePreview
import de.aniworld.tv.data.remote.catchingUnlessCancelled
import de.aniworld.tv.data.remote.loadErrorMessage
import de.aniworld.tv.platform.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import java.awt.Canvas
import javax.swing.SwingUtilities

/** Was der Player abspielen soll – vom Detailbildschirm, aus „Weiterschauen“, Live TV oder vom Handy. */
/** Bewusst keine data class: Derselbe Titel, noch einmal vom Handy geschickt, ist ein neuer Auftrag. */
sealed interface PlayRequest {
    class Episode(
        val animeSlug: String,
        val animeTitle: String,
        val coverUrl: String,
        val episode: EpisodeItem,
        val seasonEpisodes: List<EpisodeItem>,
        val preferredLangKey: Int
    ) : PlayRequest

    class Live(
        val channelName: String,
        val streamUrl: String,
        val logoUrl: String,
        val headers: Map<String, String>,
        /** Film oder Serienfolge aus einer IPTV-Liste: mit Zeitleiste und Spulen statt Live-Wiederverbindung. */
        val isVod: Boolean = false
    ) : PlayRequest
}

/**
 * Logik des PC-Players, übernommen aus der TV-PlayerActivity (Hoster-Auswahl, Fallback-Kette,
 * Fortschritt, Live-Wiederverbindung); statt ExoPlayer spielt VLC ab.
 */
class PlayerController(private val scope: CoroutineScope) {

    var animeSlug by mutableStateOf("")
        private set
    var animeTitle by mutableStateOf("")
        private set
    private var coverUrl = ""
    var seasonEpisodes by mutableStateOf<List<EpisodeItem>>(emptyList())
        private set

    var currentEpisode by mutableStateOf<EpisodeItem?>(null)
        private set
    var availableHosters by mutableStateOf<List<HosterLink>>(emptyList())
        private set
    var activeHoster by mutableStateOf<HosterLink?>(null)
        private set
    /**
     * Gewünschte Sprache; ändert sich nur, wenn jemand sie auswählt. Gibt es die Folge darin nicht, läuft eine andere
     * ([activeHoster]) – die nächste Folge versucht es trotzdem wieder mit der gewünschten.
     */
    private var selectedLangKey = LanguageOption.GER_DUB.langKey
    private val failedHosterPaths = mutableSetOf<String>()

    var isLiveStream by mutableStateOf(false)
        private set
    /** Film/Folge aus einer IPTV-Liste: direkte Adresse, aber mit Zeitleiste (kein Hoster, kein Fortschritt im Weiterschauen). */
    var isDirectVod by mutableStateOf(false)
        private set
    private var directStreamUrl: String? = null
    private var streamHeaders: Map<String, String> = emptyMap()
    private var liveRetryCount = 0
    /** Seit wann der Sender (wieder) läuft; 0 = gerade nicht. */
    private var liveRunningSince = 0L

    var isResolving by mutableStateOf(true)
        private set
    /** Stream aufgelöst, VLC verbindet aber noch (noch kein Bild). */
    var isStarting by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf("Lade verfügbare Streams...")
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    /** Kurzer Hinweis in der Leiste, während der bisherige Stream weiterläuft. */
    var notice by mutableStateOf<String?>(null)
        private set
    private var noticeJob: Job? = null

    var isBuffering by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var currentPositionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var volume by mutableIntStateOf(100)
        private set

    private var resolveJob: Job? = null
    private var startWatchdog: Job? = null
    private var pendingSeekMs = 0L
    /** Hat der jetzige Stream schon ein Bild gezeigt? */
    private var hasPicture = false

    /**
     * Zählt mit jedem neuen Stream hoch. VLC meldet Ereignisse auf eigenen Threads, sie kommen erst danach im
     * UI-Thread an: Was noch vom vorigen Stream stammt, wird verworfen – sonst stünde dessen Zeit wieder in
     * [currentPositionMs], und die neue Folge begänne an der Stelle der alten.
     */
    @Volatile
    private var streamEpoch = 0

    @Volatile
    private var released = false
    private val nativeLock = Any()

    /** Fläche, in die VLC das Bild zeichnet (wird per SwingPanel eingebettet). */
    val videoCanvas = Canvas().apply {
        background = java.awt.Color.BLACK
        // Tastatur bleibt bei Compose, damit Leertaste & Co. funktionieren
        isFocusable = false
    }

    private val events = object : MediaPlayerEventAdapter() {
        override fun playing(mediaPlayer: MediaPlayer) = onUi {
            isPlaying = true
            isBuffering = false
            applyPendingSeek()
            applyVolume()
        }

        override fun videoOutput(mediaPlayer: MediaPlayer, newCount: Int) = onUi {
            if (newCount > 0) onFirstPicture()
        }

        override fun paused(mediaPlayer: MediaPlayer) = onUi { isPlaying = false }
        override fun stopped(mediaPlayer: MediaPlayer) = onUi { isPlaying = false }
        override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) = onUi { isBuffering = newCache < 100f }
        override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) = onUi { durationMs = newLength.coerceAtLeast(0L) }
        override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) = onUi {
            currentPositionMs = newTime.coerceAtLeast(0L)
            if (newTime > 0L) onFirstPicture()
        }
        override fun finished(mediaPlayer: MediaPlayer) = onUi { onFinished() }
        override fun error(mediaPlayer: MediaPlayer) = onUi { onPlaybackError("Stream lässt sich nicht öffnen") }
    }

    private val mediaPlayer: EmbeddedMediaPlayer? = VlcSupport.factory?.let { factory ->
        factory.mediaPlayers().newEmbeddedMediaPlayer().apply {
            videoSurface().set(factory.videoSurfaces().newVideoSurface(videoCanvas))
            // Maus & Tastatur nicht an VLC geben, sonst kommen Klicks nicht beim Canvas an
            input().enableMouseInputHandling(false)
            input().enableKeyInputHandling(false)
            events().addMediaPlayerEventListener(events)
        }
    }

    val vlcAvailable: Boolean get() = mediaPlayer != null

    /** VLC-Player für den UI-Thread; nach [release] null, denn ein Aufruf darauf würde die ganze App beenden. */
    private val player: EmbeddedMediaPlayer? get() = mediaPlayer.takeUnless { released }

    /** Aufruf an VLC von einem anderen Thread: [release] wartet, bis er fertig ist; danach gibt es nur noch [fallback]. */
    private fun <T> onNative(fallback: T, block: (EmbeddedMediaPlayer) -> T): T = synchronized(nativeLock) {
        val mp = player ?: return fallback
        runCatching { block(mp) }.getOrDefault(fallback)
    }

    /** Laufenden Stream anhalten und alles vergessen, was er noch meldet. */
    private fun stopCurrentStream() {
        player?.controls()?.stop()
        streamEpoch++
        hasPicture = false
        isPlaying = false
        isBuffering = false
    }

    /** Vor jedem neuen Anlauf: Die Überwachung des vorigen Starts darf den neuen nicht abbrechen. */
    private fun cancelPendingStart() {
        resolveJob?.cancel()
        startWatchdog?.cancel()
        isStarting = false
    }

    // ------------------- Steuerung -------------------

    fun handle(request: PlayRequest) {
        // Neuer Titel startet nie stumm (auch wenn der vorige stummgeschaltet war)
        if (volume == 0) volume = volumeBeforeMute.coerceAtLeast(10)
        if (mediaPlayer == null) {
            isResolving = false
            errorMessage = "VLC konnte nicht gestartet werden. Bitte ABI TV neu installieren."
            return
        }
        when (request) {
            is PlayRequest.Live -> {
                // Läuft gerade eine Folge (z. B. per Handy umgeschaltet), deren Fortschritt vorher sichern
                leaveCurrentTitle("")
                cancelPendingStart()
                stopCurrentStream()
                isLiveStream = !request.isVod
                isDirectVod = request.isVod
                // Kein Titel aus den Katalogen: Staffeln und Folgen des vorigen Titels gelten nicht mehr
                animeSlug = ""
                seasons = emptyList()
                seasonsLoadedFor = ""
                titleDescription = ""
                directStreamUrl = request.streamUrl
                streamHeaders = request.headers
                activeHoster = null
                availableHosters = emptyList()
                seasonEpisodes = emptyList()
                currentPositionMs = 0L
                durationMs = 0L
                liveRetryCount = 0
                animeTitle = request.channelName
                coverUrl = request.logoUrl
                currentEpisode = EpisodeItem(
                    number = 1,
                    seasonLabel = if (request.isVod) "" else LIVE_SEASON_LABEL,
                    path = if (request.isVod) request.streamUrl else "live_stream",
                    titleDe = request.channelName.ifBlank { "Live TV" },
                    titleEn = "",
                    languages = emptyList()
                )
                statusMessage = if (request.isVod) "Starte …" else "Starte Live Stream..."
                playLive()
            }

            is PlayRequest.Episode -> {
                leaveCurrentTitle(request.animeSlug)
                isDirectVod = false
                animeSlug = request.animeSlug
                animeTitle = request.animeTitle
                coverUrl = request.coverUrl
                selectedLangKey = request.preferredLangKey
                seasonEpisodes = request.seasonEpisodes
                loadEpisodeAndPlay(request.episode)
            }
        }
    }

    fun togglePause() {
        val mp = player ?: return
        if (isPlaying) mp.controls().setPause(true) else mp.controls().play()
    }

    fun play() = player?.controls()?.play()
    fun pause() = player?.controls()?.setPause(true)

    fun seekBy(deltaMs: Long) {
        // Live-Sender haben keine Zeitleiste: Spulen (auch vom Handy) ignorieren
        if (isLiveStream) return
        seekTo(currentPositionMs + deltaMs)
    }

    fun seekTo(positionMs: Long) {
        if (isLiveStream) return
        val mp = player ?: return
        val target = positionMs.coerceAtLeast(0L).let { if (durationMs > 0) it.coerceAtMost(durationMs) else it }
        mp.controls().setTime(target)
        currentPositionMs = target
    }

    fun changeVolume(delta: Int) = setVolumeLevel(volume + delta)

    /** Lautstärke an VLC geben; 0 als "Stumm", damit Windows keine 0 für das Programm behält. */
    private fun pushVolume(mp: EmbeddedMediaPlayer, level: Int) = runCatching {
        if (level == 0) {
            mp.audio().setMute(true)
        } else {
            mp.audio().setMute(false)
            mp.audio().setVolume(level)
        }
    }

    /** Sprachen, in denen es die aktuelle Folge gibt (aus den Hostern). */
    val availableLanguages: List<LanguageOption>
        get() = availableHosters.map { it.language }.distinct().sortedBy { it.ordinal }

    /** Sprache, die gerade läuft. */
    val activeLanguage: LanguageOption? get() = activeHoster?.language

    /**
     * Sprache im Player wechseln: ersten funktionierenden Hoster dieser Sprache nehmen, an der
     * aktuellen Stelle weiterspielen und die Sprache als Standard für die nächsten Titel merken.
     */
    fun selectLanguage(language: LanguageOption) {
        LocalStorage.preferredLanguage = language
        selectedLangKey = language.langKey
        val ep = currentEpisode ?: return
        if (activeLanguage == language) {
            // Zurück zur laufenden Sprache, während noch nach einer anderen gesucht wird
            if (isResolving && hasPicture) {
                cancelPendingStart()
                isResolving = false
            }
            return
        }
        val candidates = availableHosters
            .filter { it.language == language }
            .sortedBy { if (failedRecently(it)) 1 else 0 }
        if (candidates.isEmpty()) return
        persistCurrentProgress()
        cancelPendingStart()
        // Von Hand gewählt: auch Hoster noch einmal probieren, die bei dieser Folge schon versagt haben
        failedHosterPaths.removeAll(candidates.map { it.redirectPath }.toSet())
        isResolving = true
        errorMessage = null
        statusMessage = "Starte …"
        resolveJob = scope.launch {
            if (!playFirstWorkingHoster(ep, candidates)) {
                switchFailed("In dieser Sprache lässt sich die Folge gerade nicht abspielen.")
            }
        }
    }

    /**
     * Umschalten (Sprache, nächste Staffel) hat nicht geklappt: Der bisherige Stream läuft weiter, dazu nur ein kurzer
     * Hinweis. Die Fehlerkarte läge sonst über dem Bild, während der Ton weiterläuft.
     */
    private fun switchFailed(message: String) {
        isResolving = false
        if (!hasPicture) {
            stopCurrentStream()
            errorMessage = message
            return
        }
        notice = message
        noticeJob?.cancel()
        noticeJob = scope.launch {
            delay(NOTICE_MS)
            notice = null
        }
    }

    private var volumeBeforeMute = 100

    /**
     * Lautstärke an VLC geben, sobald ein Titel läuft. Windows merkt sich die Lautstärke für das
     * ganze Programm – ohne das startete ein neuer Titel stumm, obwohl "Ton an" angezeigt wurde.
     */
    private fun applyVolume() {
        volumeJob?.cancel()
        // Die Tonausgabe ist beim Start oft noch nicht bereit (VLC meldet dann -1). Sobald sie da ist,
        // die angezeigte Lautstärke aktiv neu setzen – auch wenn VLC schon "100" meldet, kann Windows
        // den Ton für das Programm noch auf 0 halten. Darum kurz verstellen und zurück.
        volumeJob = scope.launch {
            repeat(25) {
                val ready = withContext(Dispatchers.IO) { onNative(-1) { it.audio().volume() } } >= 0
                if (ready) {
                    val wanted = volume
                    withContext(Dispatchers.IO) {
                        onNative(Unit) { mp ->
                            if (wanted == 0) {
                                mp.audio().setMute(true)
                            } else {
                                mp.audio().setMute(false)
                                mp.audio().setVolume(if (wanted > 1) wanted - 1 else wanted + 1)
                                mp.audio().setVolume(wanted)
                            }
                        }
                    }
                    val (actual, muted) = withContext(Dispatchers.IO) {
                        onNative(-1 to false) { it.audio().volume() to it.audio().isMute }
                    }
                    AppLog.i(TAG, "Lautstärke gesetzt: gewünscht $wanted, VLC $actual${if (muted) " (stumm)" else ""}")
                    return@launch
                }
                delay(200)
            }
            AppLog.w(TAG, "Tonausgabe nicht bereit – Lautstärke nicht gesetzt")
        }
    }
    private var volumeJob: Job? = null

    /** Ton aus/an (Lautstärke-Symbol im Player). Über "Stumm", damit Windows keine 0 als Lautstärke behält. */
    fun toggleMute() {
        val mp = player ?: return
        if (volume > 0) {
            volumeBeforeMute = volume
            volume = 0
            runCatching { mp.audio().setMute(true) }
        } else {
            volume = volumeBeforeMute.coerceAtLeast(10)
            runCatching {
                mp.audio().setMute(false)
                mp.audio().setVolume(volume)
            }
        }
    }

    /** Lautstärke direkt setzen (Regler im Player). */
    fun setVolumeLevel(level: Int) {
        val mp = player ?: return
        volume = level.coerceIn(0, 150)
        pushVolume(mp, volume)
    }

    // ------------------- Staffeln -------------------

    /** Staffeln der Serie (für "Folgen" und "Nächste Staffel"); leer bei Filmen und Live TV. */
    var seasons by mutableStateOf<List<SeasonLink>>(emptyList())
        private set
    /** Beschreibung des Titels (für die Pausen-Ansicht). */
    var titleDescription by mutableStateOf("")
        private set
    private var seasonsLoadedFor = ""
    /** Im Abspann der letzten Folge im Voraus geladene nächste Staffel. */
    private var upcomingSeason: SeasonLink? = null
    private var upcomingEpisodes: List<EpisodeItem> = emptyList()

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
        scope.launch {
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
                    seasonEpisodes = episodes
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
    val currentSeason: SeasonLink?
        get() = currentEpisode?.seasonLabel?.let { label -> seasons.firstOrNull { it.label == label } }

    /** Nächste reguläre Staffel nach der laufenden (ohne "Filme"). */
    fun findNextSeason(): SeasonLink? = currentEpisode?.let { seasons.nextAfter(it.seasonLabel) }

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
        scope.launch {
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

    /** Folgen einer Staffel laden (für die Staffelwahl im Player). */
    suspend fun fetchSeasonEpisodes(season: SeasonLink): List<EpisodeItem> =
        fetchDetailFor(animeSlug, season.path).episodes

    /** Folge aus einer (evtl. anderen) Staffel spielen. */
    fun playEpisodeOf(episode: EpisodeItem, episodes: List<EpisodeItem>) {
        persistCurrentProgress()
        seasonEpisodes = episodes
        loadEpisodeAndPlay(episode)
    }

    /** Erste Folge der nächsten Staffel spielen. */
    fun playNextSeason() {
        val next = findNextSeason() ?: return
        val slug = animeSlug
        val episodePath = currentEpisode?.path
        // Als resolveJob: Wird inzwischen etwas anderes gestartet, bricht das hier ab
        cancelPendingStart()
        isResolving = true
        statusMessage = "Lade nächste Staffel …"
        resolveJob = scope.launch {
            val episodes = episodesOfNextSeason(next)
            if (animeSlug != slug || currentEpisode?.path != episodePath) return@launch
            val first = episodes.firstOrNull()
            // playEpisodeOf ersetzt diesen Job; danach darf hier nichts mehr kommen
            if (first != null) playEpisodeOf(first, episodes) else switchFailed("Die nächste Staffel lässt sich gerade nicht laden.")
        }
    }

    private suspend fun fetchDetailFor(slug: String, seasonPath: String?): AnimeDetail = withContext(Dispatchers.IO) {
        when {
            FilmpalastScraper.isFilmpalastSlug(slug) -> FilmpalastScraper.fetchDetail(slug)
            HdFilmeScraper.isHdFilmeSlug(slug) -> HdFilmeScraper.fetchDetail(slug, seasonPath)
            SerienStreamScraper.isStoSlug(slug) -> SerienStreamScraper.fetchDetail(slug, seasonPath)
            KissAsianScraper.isKissAsianSlug(slug) -> KissAsianScraper.fetchDetail(slug, seasonPath)
            else -> AniWorldScraper.fetchAnimeDetail(slug, seasonPath)
        }
    }

    /** Standbild des aktuellen Videobilds (für die Pausen-Ansicht); null, wenn keins verfügbar. */
    fun snapshot(): java.awt.image.BufferedImage? = onNative(null) { it.snapshots().get() }

    fun findNextEpisode(): EpisodeItem? {
        val current = currentEpisode ?: return null
        val idx = seasonEpisodes.indexOfFirst { it.path == current.path }
        return if (idx >= 0 && idx + 1 < seasonEpisodes.size) seasonEpisodes[idx + 1] else null
    }

    fun playNextEpisode() {
        val next = findNextEpisode() ?: return
        persistCurrentProgress()
        loadEpisodeAndPlay(next)
    }

    fun retry() {
        if (isLiveStream || isDirectVod) reconnectLive() else currentEpisode?.let { loadEpisodeAndPlay(it) }
    }

    /** Wird jede Sekunde vom Bildschirm aufgerufen (Handy-Status, Fortschritt sichern). */
    fun onTick(tick: Int) {
        val ep = currentEpisode ?: return
        PcCastManager.updatePlaybackStatus(
            CastStatus(
                isPlaying = isPlaying,
                title = animeTitle,
                episodeTitle = ep.displayTitle,
                seasonLabel = ep.seasonLabel,
                episodeNumber = ep.number,
                positionMs = currentPositionMs,
                durationMs = durationMs
            )
        )
        if (tick % 8 == 0) persistCurrentProgress()
    }

    fun release() {
        persistCurrentProgress()
        cancelPendingStart()
        volumeJob?.cancel()
        PcCastManager.resetPlaybackStatus()
        // Wartet auf einen Aufruf, der gerade noch läuft (Lautstärke, Standbild)
        synchronized(nativeLock) { released = true }
        streamEpoch++
        mediaPlayer?.let { mp ->
            runCatching {
                mp.events().removeMediaPlayerEventListener(events)
                mp.controls().stop()
                mp.release()
            }
        }
    }

    // ------------------- Hoster & Wiedergabe -------------------

    fun loadEpisodeAndPlay(episode: EpisodeItem) {
        cancelPendingStart()
        persistCurrentProgress()
        isLiveStream = false
        directStreamUrl = null
        stopCurrentStream()
        currentPositionMs = 0L
        durationMs = 0L

        currentEpisode = episode
        failedHosterPaths.clear()
        // Gehören zur vorigen Folge; ein Sprachwechsel während des Ladens startete sonst deren Stream
        activeHoster = null
        availableHosters = emptyList()
        isResolving = true
        errorMessage = null
        notice = null
        statusMessage = "Lade Folge ${episode.number} …"
        loadSeasonsIfNeeded()

        resolveJob = scope.launch {
            val loaded = catchingUnlessCancelled {
                withContext(Dispatchers.IO) {
                    when {
                        // Nur das eindeutige Präfix: AniWorld-Pfade (/anime/stream/...) enthalten ebenfalls "/stream/"
                        FilmpalastScraper.isFilmpalastEpisodePath(episode.path) -> FilmpalastScraper.fetchHostersForFilm(episode.path)
                        episode.path.startsWith("sto_") || episode.path.startsWith("/serie/") ->
                            SerienStreamScraper.fetchEpisodeHosters(episode.path)
                        KissAsianScraper.isKissAsianEpisodePath(episode.path) ->
                            KissAsianScraper.fetchEpisodeHosters(episode.path)
                        episode.path.startsWith("hdfilme_") -> HdFilmeScraper.fetchHostersForEpisode(episode.path)
                        else -> AniWorldScraper.fetchEpisodeHosters(episode.path)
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
            // Zuerst Hoster mit der bevorzugten Sprache probieren, danach andere Sprachen als Fallback;
            // Hoster, die eben erst versagt haben, kommen ans Ende (sonst wartet man bei jedem Öffnen erneut)
            val orderedCandidates = hosters.sortedWith(
                compareBy<HosterLink> { if (it.langKey == selectedLangKey) 0 else 1 }
                    .thenBy { if (failedRecently(it)) 1 else 0 }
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
                startPlayback(episode, resolved)
                return true
            }
            markFailed(candidate)
        }
        return false
    }

    /** Automatischer Fallback nach einem Wiedergabefehler: alle übrigen Hoster nacheinander probieren. */
    private fun fallbackToRemainingHosters(reason: String) {
        val ep = currentEpisode ?: return
        activeHoster?.let { current ->
            markFailed(current)
            StreamResolver.invalidateCache(current.redirectPath)
        }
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
            errorMessage = "Wiedergabefehler ($reason)"
            return
        }

        persistCurrentProgress()
        cancelPendingStart()
        isResolving = true
        errorMessage = null
        resolveJob = scope.launch {
            if (!playFirstWorkingHoster(ep, remaining)) {
                isResolving = false
                errorMessage = "Wiedergabefehler ($reason) – kein weiterer Hoster verfügbar."
            }
        }
    }

    private suspend fun startPlayback(episode: EpisodeItem, stream: ResolvedStream) {
        AppLog.i(TAG, "Starte VLC url=${LiveTvRepository.maskCredentials(stream.streamUrl)}, headers=${stream.headers}")
        isStarting = true
        statusMessage = "Starte …"

        // Das Bild muss im Fenster hängen, sonst öffnet VLC ein eigenes Fenster
        withTimeoutOrNull(3_000L) { while (!videoCanvas.isDisplayable) delay(30L) }
        val mp = player ?: return

        val options = buildList {
            add(":http-user-agent=${stream.headers["User-Agent"] ?: HttpClient.USER_AGENT}")
            stream.headers["Referer"]?.let { add(":http-referrer=$it") }
        }
        // Beendet auch den bisherigen Stream; was der bis hierher gemeldet hat, gilt ab jetzt nicht mehr
        val prepared = mp.media().prepare(stream.streamUrl, *options.toTypedArray())
        streamEpoch++
        hasPicture = false
        isStarting = true
        pendingSeekMs = when {
            isLiveStream -> 0L
            currentPositionMs > 5_000L -> currentPositionMs
            else -> LocalStorage.getSavedPositionForEpisode(episode.path)
        }
        durationMs = 0L
        if (!prepared) {
            onPlaybackError("Stream konnte nicht geladen werden")
            return
        }
        mp.controls().play()
        mp.audio().setVolume(volume)

        // Ist der Server hinter der Adresse nicht erreichbar, hängt VLC lange beim Öffnen:
        // nach einer Weile ohne Bild wie bei einem Fehler zum nächsten Hoster wechseln
        startWatchdog?.cancel()
        val startedAt = System.currentTimeMillis()
        startWatchdog = scope.launch {
            delay(START_TIMEOUT_MS)
            if (isStarting && System.currentTimeMillis() - startedAt >= START_TIMEOUT_MS) {
                AppLog.w(TAG, "Kein Bild nach ${START_TIMEOUT_MS / 1000} s: ${stream.hosterName}")
                mp.controls().stop()
                onPlaybackError("Stream antwortet nicht")
            }
        }
    }

    private fun onFirstPicture() {
        hasPicture = true
        if (!isStarting) return
        liveRunningSince = System.currentTimeMillis()
        isStarting = false
        startWatchdog?.cancel()
        activeHoster?.let { recentlyFailed.remove(it.redirectPath) }
    }

    private fun markFailed(hoster: HosterLink) {
        failedHosterPaths.add(hoster.redirectPath)
        recentlyFailed[hoster.redirectPath] = System.currentTimeMillis()
    }

    private fun failedRecently(hoster: HosterLink): Boolean {
        val at = recentlyFailed[hoster.redirectPath] ?: return false
        return System.currentTimeMillis() - at < RECENT_FAILURE_MS
    }

    private fun applyPendingSeek() {
        val target = pendingSeekMs
        if (target <= 0L) return
        pendingSeekMs = 0L
        // Nicht direkt aus dem VLC-Ereignis heraus in VLC zurückrufen (vlcj-Regel)
        player?.let { mp -> mp.submit { onNative(Unit) { it.controls().setTime(target) } } }
    }

    private fun onFinished() {
        if (isLiveStream) {
            handleLiveError("Sender hat die Übertragung beendet")
            return
        }
        if (isDirectVod) return
        val ep = currentEpisode ?: return
        // VLC meldet auch kaputte Streams als "beendet": Ende ohne Laufzeit oder mitten im Film
        val endedEarly = durationMs <= 0L || currentPositionMs < durationMs - 60_000L
        if (endedEarly) {
            onPlaybackError("Stream abgebrochen")
            return
        }
        LocalStorage.markEpisodeWatched(ep.path)
        val next = findNextEpisode()
        if (next != null) {
            currentPositionMs = 0L
            loadEpisodeAndPlay(next)
        } else if (findNextSeason() != null) {
            currentPositionMs = 0L
            playNextSeason()
        }
    }

    private fun onPlaybackError(reason: String) {
        // Meldet derselbe Stream gleich noch etwas ("beendet" nach "Fehler"), zählt das nicht als zweiter Fehler
        streamEpoch++
        hasPicture = false
        isPlaying = false
        isStarting = false
        when {
            isLiveStream -> handleLiveError(reason)
            isDirectVod -> {
                isResolving = false
                errorMessage = "Wiedergabe fehlgeschlagen ($reason)."
            }
            else -> fallbackToRemainingHosters(reason)
        }
    }

    // ------------------- Live TV -------------------

    /** Startet den Live-Sender (neu) am aktuellen Live-Punkt. */
    private fun playLive() {
        val url = directStreamUrl ?: return
        val ep = currentEpisode ?: return
        errorMessage = null
        isResolving = false
        cancelPendingStart()
        resolveJob = scope.launch {
            startPlayback(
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
    }

    fun reconnectLive() {
        liveRetryCount = 0
        playLive()
    }

    /**
     * Lief der Sender eine Weile, bekommt der nächste Aussetzer wieder alle Versuche. Bricht er dagegen
     * jedes Mal gleich wieder ab, kommt nach dem letzten Versuch die Fehlermeldung statt einer Endlosschleife.
     */
    private fun resetRetriesAfterStableRun() {
        if (liveRunningSince > 0L && System.currentTimeMillis() - liveRunningSince > LIVE_STABLE_MS) liveRetryCount = 0
        liveRunningSince = 0L
    }

    private fun handleLiveError(reason: String) {
        resetRetriesAfterStableRun()
        // Kurze Aussetzer der Quelle selbst abfangen, statt sofort einen Fehler zu zeigen
        if (liveRetryCount < MAX_LIVE_RETRIES) {
            liveRetryCount++
            isResolving = true
            statusMessage = "Verbindung unterbrochen – verbinde neu ($liveRetryCount/$MAX_LIVE_RETRIES)..."
            resolveJob?.cancel()
            resolveJob = scope.launch {
                delay(2_000L * liveRetryCount)
                playLive()
            }
            return
        }
        isResolving = false
        errorMessage = "Der Sender ist gerade nicht erreichbar ($reason)."
    }

    // ------------------- Fortschritt -------------------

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

    fun persistCurrentProgress() {
        if (isLiveStream || isDirectVod) return
        val ep = currentEpisode ?: return
        val pos = currentPositionMs
        val dur = durationMs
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

    /** VLC meldet Ereignisse auf eigenen Threads; Zustand nur im UI-Thread ändern und nur für den jetzigen Stream. */
    private fun onUi(block: () -> Unit) {
        val epoch = streamEpoch
        SwingUtilities.invokeLater { if (epoch == streamEpoch) block() }
    }

    companion object {
        private const val TAG = "PcPlayer"

        /** Kennzeichnet Live-Sender im Status für die Handy-Fernbedienung (wie auf dem TV). */
        const val LIVE_SEASON_LABEL = "LIVE"
        private const val MAX_LIVE_RETRIES = 3
        private const val LIVE_STABLE_MS = 45_000L
        private const val START_TIMEOUT_MS = 15_000L
        private const val NOTICE_MS = 6_000L
        private const val RECENT_FAILURE_MS = 30 * 60 * 1000L

        /** Über Player-Neustarts hinweg: welche Hoster gerade nicht gingen (Adresse -> Zeitpunkt). */
        private val recentlyFailed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    }
}
