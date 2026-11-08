package de.aniworld.tv.ui.youtube

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.google.gson.Gson
import de.aniworld.tv.cast.TvCastManager
import de.aniworld.tv.ui.components.TvFocusableButton
import de.aniworld.tv.ui.theme.AniWorldTvTheme
import de.aniworld.tv.ui.theme.BgSurface
import de.aniworld.tv.ui.theme.TextPrimary
import de.aniworld.tv.ui.theme.TextSecondary
import de.aniworld.tv.youtube.SponsorBlock
import de.aniworld.tv.youtube.SponsorSegment
import de.aniworld.tv.youtube.YouTubeRepo
import de.aniworld.tv.youtube.YtLibrary
import de.aniworld.tv.youtube.YtStreamResolver
import de.aniworld.tv.youtube.YtVideo
import de.aniworld.tv.youtube.bestUrl
import de.aniworld.tv.youtube.metaLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType

/**
 * Player für den YouTube-Reiter: Streams über NewPipe Extractor (ohne Werbung), SponsorBlock,
 * Qualität wählbar, "Als Nächstes" mit ähnlichen Videos und Autoplay – wie GX Tube, für die Fernbedienung.
 */
class YouTubePlayerActivity : ComponentActivity() {

    private var exoPlayer by mutableStateOf<ExoPlayer?>(null)
    private var video by mutableStateOf<YtVideo?>(null)
    private var related by mutableStateOf<List<YtVideo>>(emptyList())
    private var options by mutableStateOf<List<YtStreamResolver.VideoOption>>(emptyList())
    private var currentHeight by mutableIntStateOf(0)
    private var selectedHeight = 1080
    private var isLive by mutableStateOf(false)

    private var loading by mutableStateOf(true)
    private var error by mutableStateOf<String?>(null)
    private var isPlaying by mutableStateOf(false)
    private var isBuffering by mutableStateOf(false)
    private var positionMs by mutableLongStateOf(0L)
    private var durationMs by mutableLongStateOf(0L)

    private var controlsVisible by mutableStateOf(true)
    /** Bis wann die kleine Zeitleiste nach Spulen bei ausgeblendeten Leisten zu sehen ist. */
    private var seekBarUntil by mutableLongStateOf(0L)
    private var lastInput = System.currentTimeMillis()
    private var qualityPanel by mutableStateOf(false)
    private var toast by mutableStateOf<String?>(null)
    private var toastUntil = 0L

    private var info: StreamInfo? = null
    private var segments: List<SponsorSegment> = emptyList()
    private val skippedSegments = mutableSetOf<String>()
    private var loadJob: Job? = null
    /** SponsorBlock getrennt laden: Qualitätswechsel oder Hintergrund brechen es sonst ab. */
    private var sponsorJob: Job? = null
    private var retriedAfterError = false
    private var lastSavedAt = 0L
    private var releasedInBackground = false

    private val playFocus = FocusRequester()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        YtLibrary.init(this)
        selectedHeight = YtLibrary.maxHeight

        val start = intent.getStringExtra(EXTRA_VIDEO)?.let { runCatching { Gson().fromJson(it, YtVideo::class.java) }.getOrNull() }
        if (start == null) {
            finish()
            return
        }

        // Handy-Fernbedienung: Play/Pause und Spulen
        TvCastManager.activePlayerControl = { action, arg ->
            when (action.lowercase()) {
                "play" -> exoPlayer?.play()
                "pause" -> exoPlayer?.pause()
                "toggle" -> togglePause()
                "seek" -> if (arg >= 0) exoPlayer?.seekTo(arg)
                "seek_by" -> seekBy(arg)
            }
            showControls()
        }

        createPlayer()
        loadVideo(start, YtLibrary.positionOf(start.id))

        setContent { AniWorldTvTheme { PlayerScreen() } }
        startTicker()
    }

    private fun createPlayer() {
        val player = ExoPlayer.Builder(this)
            .setRenderersFactory(DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .build()
        player.setAudioAttributes(AudioAttributes.DEFAULT, true)
        player.setHandleAudioBecomingNoisy(true)
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    loading = false
                    retriedAfterError = false
                }
                if (state == Player.STATE_ENDED) onEnded()
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                // Nur bei echter Pause (nicht bei jedem kurzen Puffern) die Leisten zeigen
                if (!playing && exoPlayer?.playWhenReady == false) showControls()
            }

            override fun onPlayerError(e: PlaybackException) {
                // Stream-Adressen von YouTube laufen nach einigen Stunden ab: einmal frisch holen
                val v = video
                if (!retriedAfterError && v != null) {
                    retriedAfterError = true
                    loadVideo(v, exoPlayer?.currentPosition ?: 0L, keepHistory = true)
                } else {
                    loading = false
                    error = "Wiedergabe fehlgeschlagen (${e.errorCodeName})."
                    showControls()
                }
            }
        })
        exoPlayer = player
    }

    private fun loadVideo(v: YtVideo, startMs: Long, keepHistory: Boolean = false) {
        if (!keepHistory) persistProgress()
        loadJob?.cancel()
        if (!keepHistory) {
            // Das alte Video sofort anhalten: sonst läuft es weiter, bis das neue geladen ist,
            // und der Verlauf könnte dem neuen Video die Position des alten zuschreiben
            exoPlayer?.stop()
            isLive = v.isLive
            related = emptyList()
            segments = emptyList()
            skippedSegments.clear()
            positionMs = 0
            durationMs = if (v.durationSec > 0) v.durationSec * 1000 else 0
            sponsorJob?.cancel()
            if (YtLibrary.sponsorBlock && !v.isLive) {
                sponsorJob = lifecycleScope.launch {
                    val found = SponsorBlock.segments(v.id, YtLibrary.sponsorCategories)
                    if (video?.id == v.id) segments = found
                }
            }
        }
        video = v
        loading = true
        error = null
        qualityPanel = false
        // Fokus immer auf "Pause": die Karte unter "Als Nächstes" verschwindet beim Wechsel
        showControls(forceFocus = true)
        loadJob = lifecycleScope.launch {
            try {
                val streamInfo = YouTubeRepo.stream(v.url)
                info = streamInfo
                val live = streamInfo.streamType == StreamType.LIVE_STREAM || streamInfo.streamType == StreamType.AUDIO_LIVE_STREAM
                isLive = live
                video = v.copy(
                    title = streamInfo.name ?: v.title,
                    channelName = streamInfo.uploaderName ?: v.channelName,
                    channelUrl = streamInfo.uploaderUrl ?: v.channelUrl,
                    channelAvatar = streamInfo.uploaderAvatars.bestUrl(240) ?: v.channelAvatar,
                    durationSec = if (streamInfo.duration > 0) streamInfo.duration else v.durationSec,
                    viewCount = if (streamInfo.viewCount >= 0) streamInfo.viewCount else v.viewCount,
                    isLive = live,
                )
                if (!keepHistory) {
                    related = YouTubeRepo.relatedOf(streamInfo)
                    YtLibrary.addRecommendations(related)
                }
                if (live) segments = emptyList()
                startStream(streamInfo, if (live) 0L else startMs)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                loading = false
                error = YouTubeRepo.errorText(e)
                showControls()
            }
        }
    }

    private suspend fun startStream(streamInfo: StreamInfo, startMs: Long) {
        val player = exoPlayer ?: return
        val app = applicationContext
        val item = MediaItem.Builder().setMediaId(streamInfo.id).build()
        val resolved = withContext(Dispatchers.IO) {
            YtStreamResolver.resolve(app, streamInfo, selectedHeight, item)
        }
        options = resolved.options
        currentHeight = resolved.height
        if (resolved.isLive) player.setMediaSource(resolved.source, true)
        else player.setMediaSource(resolved.source, startMs)
        player.prepare()
        player.playWhenReady = true
    }

    private fun changeQuality(height: Int) {
        closeQualityPanel()
        selectedHeight = height
        val streamInfo = info ?: return
        val pos = exoPlayer?.currentPosition ?: 0L
        loading = true
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            runCatching { startStream(streamInfo, pos) }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                loading = false
                error = YouTubeRepo.errorText(it)
            }
        }
    }

    private fun onEnded() {
        val v = video ?: return
        persistProgress(ended = true)
        val next = related.firstOrNull { it.id != v.id && !it.isLive }
        if (YtLibrary.autoplay && next != null) {
            loadVideo(next, 0L)
        } else {
            showControls()
        }
    }

    // ------------------------------------------------------------ Laufende Aktualisierung

    private fun startTicker() {
        lifecycleScope.launch {
            while (true) {
                delay(400)
                val p = exoPlayer ?: continue
                positionMs = p.currentPosition
                if (p.duration != C.TIME_UNSET && p.duration > 0) durationMs = p.duration

                // SponsorBlock: markierte Abschnitte überspringen
                if (p.isPlaying && segments.isNotEmpty()) {
                    val pos = p.currentPosition
                    segments.firstOrNull { pos >= it.startMs && pos < it.endMs - 400 && (it.uuid ?: "${it.startMs}") !in skippedSegments }
                        ?.let { seg ->
                            skippedSegments += seg.uuid ?: "${seg.startMs}"
                            p.seekTo(seg.endMs)
                            showToast(when (seg.category) {
                                "sponsor" -> "Sponsor übersprungen"
                                "selfpromo" -> "Eigenwerbung übersprungen"
                                "interaction" -> "Abo-Erinnerung übersprungen"
                                else -> "Abschnitt übersprungen"
                            })
                        }
                }

                val now = System.currentTimeMillis()
                if (controlsVisible && p.isPlaying && !qualityPanel && error == null && now - lastInput > 5_000) {
                    controlsVisible = false
                }
                if (toast != null && now > toastUntil) toast = null
                if (p.isPlaying && now - lastSavedAt > 15_000) persistProgress()
            }
        }
    }

    private fun showToast(text: String) {
        toast = text
        toastUntil = System.currentTimeMillis() + 3_000
    }

    private fun persistProgress(ended: Boolean = false) {
        val v = video ?: return
        val p = exoPlayer ?: return
        lastSavedAt = System.currentTimeMillis()
        val dur = if (p.duration != C.TIME_UNSET && p.duration > 0) p.duration else durationMs
        val pos = if (ended) dur else p.currentPosition
        // Erst ab ein paar Sekunden in den Verlauf (nicht beim bloßen Reinklicken)
        if (!ended && pos < 5_000 && !isLive) return
        YtLibrary.saveProgress(v, pos, dur)
    }

    // ------------------------------------------------------------ Steuerung

    private fun togglePause() {
        val p = exoPlayer ?: return
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0)
            p.play()
        } else if (p.isPlaying) p.pause() else p.play()
    }

    private fun seekBy(deltaMs: Long) {
        if (isLive) return
        val p = exoPlayer ?: return
        val dur = p.duration
        val target = (p.currentPosition + deltaMs).coerceAtLeast(0L)
        p.seekTo(if (dur != C.TIME_UNSET && dur > 0) target.coerceAtMost(dur - 1000) else target)
        positionMs = p.currentPosition
    }

    private fun showControls(forceFocus: Boolean = false) {
        lastInput = System.currentTimeMillis()
        if (!controlsVisible || forceFocus) {
            controlsVisible = true
            lifecycleScope.launch {
                delay(60)
                runCatching { playFocus.requestFocus() }
            }
        }
    }

    /** Qualitätsliste schließen und den Fokus zurück auf "Pause" (sonst hätte nichts mehr den Fokus). */
    private fun closeQualityPanel() {
        qualityPanel = false
        showControls(forceFocus = true)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            lastInput = System.currentTimeMillis()
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> { togglePause(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { exoPlayer?.play(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { exoPlayer?.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(30_000); seekBarUntil = System.currentTimeMillis() + 2500; return true }
                KeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-15_000); seekBarUntil = System.currentTimeMillis() + 2500; return true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    related.firstOrNull()?.let { loadVideo(it, 0L) }
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    when {
                        qualityPanel -> closeQualityPanel()
                        controlsVisible && isPlaying && error == null -> controlsVisible = false
                        else -> {
                            persistProgress()
                            finish()
                        }
                    }
                    return true
                }
            }
            // Leisten ausgeblendet: Steuerkreuz steuert direkt Play/Pause und Spulen
            if (!controlsVisible && error == null) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        togglePause()
                        showControls()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        seekBy(-10_000)
                        seekBarUntil = System.currentTimeMillis() + 2500
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        seekBy(10_000)
                        seekBarUntil = System.currentTimeMillis() + 2500
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        showControls()
                        return true
                    }
                }
            }
        } else if (event.action == KeyEvent.ACTION_UP && !controlsVisible &&
            event.keyCode in setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
        ) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        super.onStop()
        persistProgress()
        // Im Hintergrund den Decoder freigeben; beim Zurückkommen geht es an derselben Stelle weiter
        if (!isFinishing) {
            releasedInBackground = true
            loadJob?.cancel()
            exoPlayer?.release()
            exoPlayer = null
        }
    }

    override fun onStart() {
        super.onStart()
        if (releasedInBackground) {
            releasedInBackground = false
            createPlayer()
            val v = video
            val streamInfo = info
            if (v != null && streamInfo != null) {
                val pos = YtLibrary.positionOf(v.id).takeIf { it > 0 } ?: positionMs
                loading = true
                loadJob?.cancel()
                loadJob = lifecycleScope.launch {
                    runCatching { startStream(streamInfo, pos) }.onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        loadVideo(v, pos, keepHistory = true)
                    }
                }
            } else if (v != null) {
                loadVideo(v, positionMs)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        TvCastManager.activePlayerControl = null
        loadJob?.cancel()
        sponsorJob?.cancel()
        exoPlayer?.release()
        exoPlayer = null
    }

    // ------------------------------------------------------------ Oberfläche

    @Composable
    private fun PlayerScreen() {
        val v = video
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            val playerInstance = exoPlayer
            if (playerInstance != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            isFocusable = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            player = playerInstance
                        }
                    },
                    update = { view -> if (view.player !== playerInstance) view.player = playerInstance },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if ((loading || isBuffering) && error == null) {
                CircularProgressIndicator(color = YtRed, modifier = Modifier.align(Alignment.Center))
            }

            // Nach Spulen bei ausgeblendeten Leisten: nur die Zeitleiste unten
            val now = System.currentTimeMillis()
            if (!controlsVisible && seekBarUntil > now && positionMs >= 0) {
                LaunchedEffect(seekBarUntil) {
                    delay(seekBarUntil - System.currentTimeMillis())
                    seekBarUntil = 0
                }
                Box(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                        .padding(horizontal = 48.dp, vertical = 28.dp)
                ) { ProgressLine() }
            }

            AnimatedVisibility(visible = controlsVisible && v != null, enter = fadeIn(), exit = fadeOut()) {
                if (v != null) ControlsOverlay(v)
            }

            if (qualityPanel) QualityPanel()

            toast?.let { text ->
                Box(
                    modifier = Modifier.align(Alignment.TopEnd).padding(28.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) { Text("⏭ $text", color = Color.White, fontSize = 15.sp) }
            }
        }
    }

    @Composable
    private fun ProgressLine() {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isLive) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(YtRed).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text("LIVE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                return
            }
            val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f))) {
                // SponsorBlock-Abschnitte grün markieren (wie in GX Tube)
                if (durationMs > 0) segments.forEach { seg ->
                    val start = (seg.startMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    val end = (seg.endMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    Row(Modifier.fillMaxSize()) {
                        if (start > 0f) Spacer(Modifier.fillMaxHeight().weight(start))
                        if (end > start) Box(Modifier.fillMaxHeight().weight(end - start).background(Color(0xFF00D400)))
                        if (end < 1f) Spacer(Modifier.fillMaxHeight().weight(1f - end))
                    }
                }
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(YtRed))
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text(formatTime(positionMs), color = TextPrimary, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text(formatTime(durationMs), color = TextSecondary, fontSize = 13.sp)
            }
        }
    }

    @Composable
    private fun ControlsOverlay(v: YtVideo) {
        LaunchedEffect(Unit) {
            delay(60)
            runCatching { playFocus.requestFocus() }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // Wenig Höhe (kleine Bildschirme): kleinere Karten, damit alles unten in eine Spalte passt
            val compact = maxHeight < 500.dp
            // Alles in einer Spalte am unteren Rand: Titel, Zeitleiste, Knöpfe, Als Nächstes
            Column(
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f), Color.Black.copy(alpha = 0.95f))))
                    .padding(top = if (compact) 24.dp else 60.dp, bottom = if (compact) 10.dp else 22.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 48.dp)) {
                    if (!compact) {
                        YtLogo()
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(v.title, color = TextPrimary, fontSize = if (compact) 18.sp else 24.sp, fontWeight = FontWeight.Bold, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                    val meta = listOf(v.channelName, v.metaLine()).filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotBlank()) Text(meta, color = TextSecondary, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                }
                error?.let { msg ->
                    Text(msg, color = Color(0xFFFCA5A5), fontSize = 15.sp, modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp))
                }
                Box(Modifier.padding(horizontal = 48.dp)) { ProgressLine() }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.padding(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (error != null) {
                        TvFocusableButton(
                            text = "↻ Erneut versuchen",
                            isPrimary = true,
                            modifier = Modifier.focusRequester(playFocus),
                            onClick = {
                                retriedAfterError = false
                                loadVideo(v, positionMs, keepHistory = true)
                            }
                        )
                    } else {
                        TvFocusableButton(
                            text = if (isPlaying) "⏸ Pause" else "▶ Abspielen",
                            isPrimary = true,
                            modifier = Modifier.focusRequester(playFocus),
                            onClick = { togglePause(); lastInput = System.currentTimeMillis() }
                        )
                    }
                    if (!isLive) {
                        TvFocusableButton(text = "⏪ 10 s", onClick = { seekBy(-10_000) })
                        TvFocusableButton(text = "10 s ⏩", onClick = { seekBy(10_000) })
                    }
                    if (options.isNotEmpty()) {
                        TvFocusableButton(
                            text = "⚙ " + (if (currentHeight > 0) "${currentHeight}p" else "Qualität"),
                            onClick = { qualityPanel = true }
                        )
                    }
                    v.channelUrl?.let { url ->
                        var subscribed by remember(url) { mutableStateOf(YtLibrary.isSubscribed(url)) }
                        TvFocusableButton(
                            text = if (subscribed) "✓ Abonniert" else "Abonnieren",
                            isSelected = subscribed,
                            onClick = {
                                YtLibrary.toggleSubscription(url, v.channelName, v.channelAvatar)
                                subscribed = YtLibrary.isSubscribed(url)
                            }
                        )
                    }
                }
                if (related.isNotEmpty()) {
                    Text(
                        "Als Nächstes",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 48.dp, top = if (compact) 8.dp else 16.dp, bottom = 4.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(related.take(20), key = { it.id }) { r ->
                            YtVideoCard(
                                video = r,
                                width = if (compact) 150.dp else 220.dp,
                                showChannel = !compact,
                                onClick = { loadVideo(r, YtLibrary.positionOf(r.id)) }
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun QualityPanel() {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(60)
            runCatching { first.requestFocus() }
        }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.CenterEnd) {
            Column(
                modifier = Modifier.fillMaxHeight().width(280.dp).background(BgSurface).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Qualität", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                options.forEachIndexed { i, opt ->
                    TvFocusableButton(
                        text = opt.label + if (opt.height == currentHeight) "  ✓" else "",
                        isSelected = opt.height == currentHeight,
                        modifier = Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                        onClick = { changeQuality(opt.height) }
                    )
                }
            }
        }
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    companion object {
        private const val EXTRA_VIDEO = "yt_video"

        fun intent(context: Context, video: YtVideo): Intent =
            Intent(context, YouTubePlayerActivity::class.java).putExtra(EXTRA_VIDEO, Gson().toJson(video))
    }
}
