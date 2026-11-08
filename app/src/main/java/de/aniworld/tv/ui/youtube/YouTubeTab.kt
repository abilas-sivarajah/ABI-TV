package de.aniworld.tv.ui.youtube

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.aniworld.tv.ui.components.TvFocusableButton
import de.aniworld.tv.ui.screens.NavTextTab
import de.aniworld.tv.ui.theme.AccentCyan
import de.aniworld.tv.ui.theme.BgElevated
import de.aniworld.tv.ui.theme.BgPrimary
import de.aniworld.tv.ui.theme.BgSurface
import de.aniworld.tv.ui.theme.FocusBorder
import de.aniworld.tv.ui.theme.TextMuted
import de.aniworld.tv.ui.theme.TextPrimary
import de.aniworld.tv.ui.theme.TextSecondary
import de.aniworld.tv.youtube.Paged
import de.aniworld.tv.youtube.YouTubeRepo
import de.aniworld.tv.youtube.YtChannelPage
import de.aniworld.tv.youtube.YtChannelRef
import de.aniworld.tv.youtube.YtEntry
import de.aniworld.tv.youtube.YtKiosk
import de.aniworld.tv.youtube.YtLibrary
import de.aniworld.tv.youtube.YtVideo
import de.aniworld.tv.youtube.ytCount
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class YtSection(val label: String) {
    START("Start"),
    SUBSCRIPTIONS("Abos"),
    SEARCH("Suche"),
    HISTORY("Verlauf"),
    OPTIONS("Optionen"),
}

/** Zustand des YouTube-Reiters – bleibt beim Wechsel der Hauptreiter erhalten. */
private object YtTabState {
    val scope = MainScope()
    /** Fester Zufallswert pro App-Start für "Für dich". */
    val shuffleSeed = System.currentTimeMillis()

    var section by mutableStateOf(YtSection.START)
    var channelStack by mutableStateOf<List<String>>(emptyList())

    // Startseite
    var kioskRows by mutableStateOf<Map<YtKiosk, List<YtVideo>>>(emptyMap())
    var homeLoading by mutableStateOf(false)
    var homeLoaded by mutableStateOf(false)
    var homeError by mutableStateOf<String?>(null)

    // Abo-Feed
    var subFeed by mutableStateOf<List<YtVideo>>(emptyList())
    var subFeedFor = emptySet<String>()
    var subFeedLoading by mutableStateOf(false)
    var subFeedUpdatedAt = 0L

    // Suche
    var query by mutableStateOf("")
    var searchedQuery by mutableStateOf("")
    var searchResults by mutableStateOf<List<YtEntry>>(emptyList())
    var searchMore: (suspend () -> Paged<YtEntry>)? = null
    var searchCanLoadMore by mutableStateOf(false)
    var searchSuggestion by mutableStateOf<String?>(null)
    var searching by mutableStateOf(false)
    var searchError by mutableStateOf<String?>(null)

    fun loadHome(force: Boolean = false) {
        if (homeLoading || (homeLoaded && !force)) return
        homeLoading = true
        homeError = null
        scope.launch {
            var firstError: Throwable? = null
            val rows = coroutineScope {
                YtKiosk.entries.map { k ->
                    async {
                        k to runCatching { YouTubeRepo.kiosk(k).items }
                            .onFailure { if (firstError == null) firstError = it }
                            .getOrDefault(emptyList())
                    }
                }.awaitAll()
            }.filter { it.second.isNotEmpty() }.toMap()
            kioskRows = rows
            homeLoaded = rows.isNotEmpty()
            if (rows.isEmpty()) homeError = firstError?.let { YouTubeRepo.errorText(it) } ?: "YouTube ist gerade nicht erreichbar."
            homeLoading = false
        }
    }

    fun refreshSubFeed(force: Boolean = false) {
        val subs = YtLibrary.subscriptions.value
        val keys = subs.map { it.url }.toSet()
        if (subs.isEmpty()) {
            subFeed = emptyList()
            subFeedFor = emptySet()
            return
        }
        val fresh = keys == subFeedFor && System.currentTimeMillis() - subFeedUpdatedAt < 15 * 60_000L
        if (subFeedLoading || (fresh && !force)) return
        subFeedLoading = true
        scope.launch {
            val items = runCatching { YouTubeRepo.subscriptionFeed(subs) }.getOrDefault(emptyList())
            if (items.isNotEmpty() || subFeed.isEmpty()) subFeed = items
            subFeedFor = keys
            subFeedUpdatedAt = System.currentTimeMillis()
            subFeedLoading = false
            // Während des Ladens abonniert/abbestellt: gleich mit den neuen Abos nachladen
            if (YtLibrary.subscriptions.value.map { it.url }.toSet() != keys) refreshSubFeed()
            // Fehlende Kanalbilder nachladen
            subs.filter { it.avatar == null }.take(20).forEach { sub ->
                runCatching { YouTubeRepo.channelAvatar(sub.url) }.getOrNull()
                    ?.let { YtLibrary.setSubscriptionAvatar(sub.url, it) }
            }
        }
    }

    fun search(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        query = trimmed
        searchedQuery = trimmed
        searching = true
        searchError = null
        searchResults = emptyList()
        searchCanLoadMore = false
        scope.launch {
            runCatching { YouTubeRepo.search(trimmed) }
                .onSuccess { (suggestion, page) ->
                    if (searchedQuery != trimmed) return@onSuccess
                    searchSuggestion = suggestion
                    searchResults = page.items.distinctBy { it.key }
                    searchMore = page.loadMore
                    searchCanLoadMore = page.loadMore != null
                }
                .onFailure { if (searchedQuery == trimmed) searchError = YouTubeRepo.errorText(it) }
            if (searchedQuery == trimmed) searching = false
        }
    }

    private var loadingMore = false
    fun loadMoreSearch() {
        val more = searchMore ?: return
        if (loadingMore) return
        loadingMore = true
        val forQuery = searchedQuery
        scope.launch {
            runCatching { more() }.onSuccess { page ->
                if (searchedQuery == forQuery) {
                    val known = searchResults.map { it.key }.toHashSet()
                    searchResults = searchResults + page.items.filter { known.add(it.key) }
                    searchMore = page.loadMore
                    searchCanLoadMore = page.loadMore != null
                }
            }
            loadingMore = false
        }
    }
}

/**
 * Eigene YouTube-Suche öffnen (statt der allgemeinen Suche für Filme/Serien/Anime):
 * die Lupe oben rechts führt im YouTube-Reiter hierhin.
 */
fun openYouTubeSearch() {
    YtTabState.channelStack = emptyList()
    YtTabState.section = YtSection.SEARCH
}

private fun openVideo(context: Context, video: YtVideo) {
    context.startActivity(YouTubePlayerActivity.intent(context, video))
}

/**
 * YouTube-Reiter der TV-App: wie GX Tube (Videos über NewPipe Extractor, ohne Werbung),
 * aber für die Fernbedienung gebaut.
 */
@Composable
fun YouTubeTab() {
    val context = LocalContext.current
    // Normalerweise schon beim App-Start geladen (TvApp); schadet nicht doppelt
    remember { YtLibrary.init(context) }
    val state = YtTabState
    val tabFocus = remember { FocusRequester() }
    val uiScope = rememberCoroutineScope()

    // Nach Zurück verschwindet das fokussierte Element. Ohne neuen Fokus reagiert das Steuerkreuz
    // nicht mehr, darum den gewählten Unterreiter fokussieren, sobald er neu aufgebaut ist
    fun focusTabsSoon() {
        uiScope.launch {
            delay(80)
            runCatching { tabFocus.requestFocus() }
        }
    }

    BackHandler(enabled = state.channelStack.isNotEmpty()) {
        state.channelStack = state.channelStack.dropLast(1)
        if (state.channelStack.isEmpty()) focusTabsSoon()
    }
    BackHandler(enabled = state.channelStack.isEmpty() && state.section != YtSection.START) {
        state.section = YtSection.START
        focusTabsSoon()
    }

    val channelUrl = state.channelStack.lastOrNull()
    if (channelUrl != null) {
        androidx.compose.runtime.key(channelUrl) {
            ChannelPageContent(
                url = channelUrl,
                onOpenVideo = { openVideo(context, it) },
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(BgPrimary)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 36.dp, end = 36.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            YtLogo(modifier = Modifier.padding(end = 14.dp))
            YtSection.entries.forEach { s ->
                NavTextTab(
                    label = s.label,
                    selected = state.section == s,
                    modifier = if (state.section == s) Modifier.focusRequester(tabFocus) else Modifier,
                    onClick = { state.section = s }
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val open: (YtVideo) -> Unit = { openVideo(context, it) }
            val openChannel: (String) -> Unit = { url -> state.channelStack = state.channelStack + url }
            when (state.section) {
                YtSection.START -> StartContent(open)
                YtSection.SUBSCRIPTIONS -> SubscriptionsContent(open, openChannel)
                YtSection.SEARCH -> SearchContent(open, openChannel)
                YtSection.HISTORY -> HistoryContent(open)
                YtSection.OPTIONS -> OptionsContent()
            }
        }
    }
}

// ------------------------------------------------------------------ Start

@Composable
private fun StartContent(onOpen: (YtVideo) -> Unit) {
    val state = YtTabState
    val history by YtLibrary.history.collectAsState()
    val recommendations by YtLibrary.recommendations.collectAsState()
    val subs by YtLibrary.subscriptions.collectAsState()

    LaunchedEffect(Unit) { state.loadHome() }
    LaunchedEffect(subs) { state.refreshSubFeed() }

    val continueWatching = remember(history) { history.filter { it.unfinished }.take(20) }
    val progressById = remember(history) { history.associate { it.video.id to it.progress } }
    val forYou = remember(recommendations, history) {
        val watched = history.map { it.video.id }.toSet()
        recommendations.filter { it.id !in watched }.take(40).shuffled(kotlin.random.Random(YtTabState.shuffleSeed)).take(24)
    }
    val weekAgo = System.currentTimeMillis() - 7L * 86_400_000
    val newFromSubs = remember(state.subFeed) {
        state.subFeed.filter { (it.uploadedAt ?: 0L) > weekAgo }.take(30)
            .ifEmpty { state.subFeed.take(20) }
    }

    val nothingYet = continueWatching.isEmpty() && forYou.isEmpty() && newFromSubs.isEmpty() && state.kioskRows.isEmpty()
    when {
        nothingYet && state.homeLoading -> YtLoading("Lade YouTube…")
        nothingYet && state.homeError != null -> YtMessage(state.homeError!!, "Erneut versuchen") { state.loadHome(force = true) }
        else -> LazyColumn(
            contentPadding = PaddingValues(top = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (continueWatching.isNotEmpty()) item("continue") {
                YtVideoRow("Weiter ansehen", continueWatching.map { it.video }, onOpen) { progressById[it.id] ?: 0f }
            }
            if (newFromSubs.isNotEmpty()) item("subs") {
                YtVideoRow("Neu von deinen Abos", newFromSubs, onOpen) { progressById[it.id] ?: 0f }
            }
            if (forYou.isNotEmpty()) item("foryou") {
                YtVideoRow("Für dich", forYou, onOpen)
            }
            YtKiosk.entries.forEach { k ->
                val videos = state.kioskRows[k].orEmpty()
                if (videos.isNotEmpty()) item("kiosk_" + k.name) {
                    YtVideoRow("Trends: " + k.label, videos, onOpen) { progressById[it.id] ?: 0f }
                }
            }
            if (state.homeLoading) item("loading") {
                Box(Modifier.fillMaxWidth().height(80.dp)) { YtLoading("Lade Trends…") }
            }
        }
    }
}

// ------------------------------------------------------------------ Abos

@Composable
private fun SubscriptionsContent(onOpen: (YtVideo) -> Unit, onOpenChannel: (String) -> Unit) {
    val state = YtTabState
    val subs by YtLibrary.subscriptions.collectAsState()
    val history by YtLibrary.history.collectAsState()
    val progressById = remember(history) { history.associate { it.video.id to it.progress } }
    LaunchedEffect(subs) { state.refreshSubFeed() }

    if (subs.isEmpty()) {
        YtMessage("Noch keine Abos.\nSuche einen Kanal und wähle „Abonnieren“ – oder abonniere direkt im Player.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 8.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                items(subs, key = { it.url }) { sub ->
                    YtChannelCard(
                        channel = YtChannelRef(sub.url, sub.name, sub.avatar),
                        onClick = { onOpenChannel(sub.url) },
                        size = 84.dp
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Neueste Videos", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                TvFocusableButton(
                    text = if (state.subFeedLoading) "⏳ Aktualisiere…" else "↻ Aktualisieren",
                    onClick = { state.refreshSubFeed(force = true) }
                )
            }
        }
        if (state.subFeed.isEmpty() && state.subFeedLoading) {
            item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(160.dp)) { YtLoading("Lade Videos deiner Abos…") } }
        }
        items(state.subFeed, key = { it.id }) { v ->
            YtVideoCard(video = v, onClick = { onOpen(v) }, width = Dp.Unspecified, progress = progressById[v.id] ?: 0f)
        }
    }
}

// ------------------------------------------------------------------ Suche

@Composable
private fun SearchContent(onOpen: (YtVideo) -> Unit, onOpenChannel: (String) -> Unit) {
    val state = YtTabState
    val keyboard = LocalSoftwareKeyboardController.current
    val boxFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    var boxFocused by remember { mutableStateOf(false) }
    var fieldValue by remember { mutableStateOf(TextFieldValue(state.query, TextRange(state.query.length))) }
    var fieldHadFocus by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    fun startEditing() {
        if (editing) return
        fieldValue = TextFieldValue(state.query, TextRange(state.query.length))
        fieldHadFocus = false
        editing = true
    }

    fun stopEditing(keepFocusOnBox: Boolean) {
        if (!editing) return
        editing = false
        keyboard?.hide()
        // Fokus zurück aufs Suchfeld, solange das Textfeld noch da ist (sonst bleibt ein leerer Fokusknoten zurück)
        if (keepFocusOnBox) runCatching { boxFocus.requestFocus() }
    }

    fun runSearch(q: String) {
        stopEditing(keepFocusOnBox = true)
        suggestions = emptyList()
        state.search(q)
    }

    BackHandler(enabled = editing) { stopEditing(keepFocusOnBox = true) }

    LaunchedEffect(editing) {
        if (editing) {
            delay(50)
            runCatching { fieldFocus.requestFocus() }
            keyboard?.show()
        }
    }
    // Vorschläge beim Tippen (kurz verzögert)
    LaunchedEffect(state.query, editing) {
        val q = state.query.trim()
        if (!editing || q.length < 2 || q == state.searchedQuery) {
            if (!editing) suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        suggestions = YouTubeRepo.suggestions(q).take(8)
    }

    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, state.searchResults.size) {
        if (nearEnd && state.searchCanLoadMore) state.loadMoreSearch()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 36.dp, end = 36.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(560.dp)
                    .height(46.dp)
                    .focusRequester(boxFocus)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgSurface)
                    .border(
                        if (boxFocused || editing) 2.dp else 1.dp,
                        if (boxFocused || editing) FocusBorder else Color.White.copy(alpha = 0.15f),
                        RoundedCornerShape(10.dp)
                    )
                    .onFocusChanged { boxFocused = it.isFocused }
                    .clickable { startEditing() }
                    .onKeyEvent { e ->
                        if (e.type == KeyEventType.KeyUp &&
                            (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)
                        ) {
                            startEditing(); true
                        } else false
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (!editing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("🔍", fontSize = 13.sp)
                        Text(
                            text = state.query.ifEmpty { "Auf YouTube suchen…" },
                            color = if (state.query.isEmpty()) TextMuted else TextPrimary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "OK zum Tippen",
                            color = if (boxFocused) AccentCyan else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = {
                            fieldValue = it
                            state.query = it.text
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(AccentCyan),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runSearch(fieldValue.text) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(fieldFocus)
                            .onFocusChanged { s ->
                                if (s.isFocused) fieldHadFocus = true
                                else if (fieldHadFocus) stopEditing(keepFocusOnBox = false)
                            }
                    )
                }
            }
            if (state.query.isNotBlank() && state.query.trim() != state.searchedQuery) {
                TvFocusableButton(text = "Suchen", isPrimary = true, onClick = { runSearch(state.query) })
            }
        }

        // Vorschläge (auch mit der Fernbedienung wählbar)
        if (suggestions.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 36.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(suggestions) { s -> TvFocusableButton(text = "🔍 $s", onClick = { runSearch(s) }) }
            }
        }
        state.searchSuggestion?.let { sug ->
            if (state.searchedQuery.isNotEmpty() && !state.searching) {
                Row(
                    modifier = Modifier.padding(horizontal = 36.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Meintest du:", color = TextSecondary, fontSize = 14.sp)
                    TvFocusableButton(text = sug, onClick = { runSearch(sug) })
                }
            }
        }

        when {
            state.searching -> YtLoading("Suche „${state.searchedQuery}“…")
            state.searchError != null -> YtMessage(state.searchError!!, "Erneut versuchen") { state.search(state.searchedQuery) }
            state.searchedQuery.isEmpty() -> YtMessage("Suche nach Videos und Kanälen – OK drücken und tippen.")
            state.searchResults.isEmpty() -> YtMessage("Keine Treffer für „${state.searchedQuery}“.")
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 8.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(state.searchResults, key = { it.key }) { entry ->
                    when (entry) {
                        is YtEntry.Video -> YtVideoCard(entry.video, onClick = { onOpen(entry.video) }, width = Dp.Unspecified)
                        is YtEntry.Channel -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            YtChannelCard(entry.channel, onClick = { onOpenChannel(entry.channel.url) })
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Verlauf

@Composable
private fun HistoryContent(onOpen: (YtVideo) -> Unit) {
    val history by YtLibrary.history.collectAsState()
    if (history.isEmpty()) {
        YtMessage("Noch nichts angesehen.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 8.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${history.size} Videos angesehen", color = TextSecondary, fontSize = 14.sp)
                TvFocusableButton(text = "🗑 Verlauf löschen", onClick = { YtLibrary.clearHistory() })
            }
        }
        items(history, key = { it.video.id }) { h ->
            YtVideoCard(h.video, onClick = { onOpen(h.video) }, width = Dp.Unspecified, progress = h.progress)
        }
    }
}

// ------------------------------------------------------------------ Optionen

private val QualitySteps = listOf(2160, 1440, 1080, 720, 480, 360)

@Composable
private fun OptionsContent() {
    var maxHeight by remember { mutableStateOf(YtLibrary.maxHeight) }
    var sponsor by remember { mutableStateOf(YtLibrary.sponsorBlock) }
    var autoplay by remember { mutableStateOf(YtLibrary.autoplay) }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OptionRow(
            title = "Höchste Qualität",
            description = "Der Player nimmt höchstens diese Auflösung (weniger = schneller bei langsamem WLAN).",
            value = "${maxHeight}p"
        ) {
            val next = QualitySteps[(QualitySteps.indexOf(maxHeight).coerceAtLeast(0) + 1) % QualitySteps.size]
            maxHeight = next
            YtLibrary.maxHeight = next
        }
        OptionRow(
            title = "SponsorBlock",
            description = "Gesponserte Abschnitte, Eigenwerbung und „Abonnieren nicht vergessen“ automatisch überspringen.",
            value = if (sponsor) "An" else "Aus"
        ) {
            sponsor = !sponsor
            YtLibrary.sponsorBlock = sponsor
        }
        OptionRow(
            title = "Autoplay",
            description = "Nach dem Video automatisch ein ähnliches Video abspielen.",
            value = if (autoplay) "An" else "Aus"
        ) {
            autoplay = !autoplay
            YtLibrary.autoplay = autoplay
        }
        Text(
            "Videos kommen direkt von YouTube (NewPipe Extractor, wie in GX Tube) – ohne Werbung. " +
                "Abos und Verlauf liegen nur auf diesem Fernseher.",
            color = TextMuted,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun OptionRow(title: String, description: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurface)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = TextSecondary, fontSize = 13.sp)
        }
        Spacer(Modifier.width(16.dp))
        TvFocusableButton(text = value, isSelected = true, onClick = onClick)
    }
}

// ------------------------------------------------------------------ Kanal

@Composable
private fun ChannelPageContent(url: String, onOpenVideo: (YtVideo) -> Unit) {
    var page by remember { mutableStateOf<YtChannelPage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var videos by remember { mutableStateOf<List<YtVideo>>(emptyList()) }
    var more by remember { mutableStateOf<(suspend () -> Paged<YtVideo>)?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val subs by YtLibrary.subscriptions.collectAsState()
    val history by YtLibrary.history.collectAsState()
    val progressById = remember(history) { history.associate { it.video.id to it.progress } }
    val scope = rememberCoroutineScope()
    val subscribeFocus = remember { FocusRequester() }

    LaunchedEffect(url, reload) {
        error = null
        runCatching { YouTubeRepo.channel(url) }
            .onSuccess {
                page = it
                videos = it.videos.items
                more = it.videos.loadMore
            }
            .onFailure { error = YouTubeRepo.errorText(it) }
    }
    LaunchedEffect(page) {
        if (page != null) {
            delay(80)
            runCatching { subscribeFocus.requestFocus() }
        }
    }

    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, videos.size) {
        val loader = more
        if (nearEnd && loader != null && !loadingMore) {
            loadingMore = true
            scope.launch {
                runCatching { loader() }.onSuccess { p ->
                    val known = videos.map { it.id }.toHashSet()
                    videos = videos + p.items.filter { known.add(it.id) }
                    more = p.loadMore
                }.onFailure { more = null }
                loadingMore = false
            }
        }
    }

    val p = page
    when {
        error != null && p == null -> YtMessage(error!!, "Erneut versuchen") { reload++ }
        p == null -> YtLoading("Lade Kanal…")
        else -> {
            val subscribed = remember(subs, p.ref.url) { YtLibrary.isSubscribed(p.ref.url) }
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(start = 36.dp, end = 36.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize().background(BgPrimary)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        if (p.banner != null) {
                            Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))) {
                                AsyncImage(
                                    model = p.banner,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, BgPrimary.copy(alpha = 0.7f)))))
                            }
                        }
                        Row(
                            modifier = Modifier.padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(84.dp).clip(CircleShape).background(BgElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                if (p.ref.avatar != null) {
                                    AsyncImage(model = p.ref.avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    Text(p.ref.name.take(1), color = AccentCyan, fontSize = 30.sp)
                                }
                            }
                            Spacer(Modifier.width(18.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.ref.name, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (p.ref.subscriberCount >= 0) {
                                    Text(ytCount(p.ref.subscriberCount) + " Abonnenten", color = TextSecondary, fontSize = 14.sp)
                                }
                                p.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, color = TextMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                            Spacer(Modifier.width(18.dp))
                            TvFocusableButton(
                                text = if (subscribed) "✓ Abonniert" else "Abonnieren",
                                isPrimary = !subscribed,
                                isSelected = subscribed,
                                modifier = Modifier.focusRequester(subscribeFocus),
                                onClick = { YtLibrary.toggleSubscription(p.ref.url, p.ref.name, p.ref.avatar) }
                            )
                        }
                    }
                }
                if (videos.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("Dieser Kanal hat keine Videos.", color = TextSecondary, fontSize = 14.sp)
                    }
                }
                items(videos, key = { it.id }) { v ->
                    YtVideoCard(v, onClick = { onOpenVideo(v) }, width = Dp.Unspecified, progress = progressById[v.id] ?: 0f, showChannel = false)
                }
            }
        }
    }
}
