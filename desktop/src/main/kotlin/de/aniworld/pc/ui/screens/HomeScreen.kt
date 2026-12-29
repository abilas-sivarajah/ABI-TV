package de.aniworld.pc.ui.screens

import de.aniworld.pc.ui.compat.ScrollLazyRow
import de.aniworld.pc.ui.compat.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.pc.ui.theme.AccentAmber
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import de.aniworld.tv.data.remote.TitleSearch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.aniworld.pc.ui.compat.AsyncImage
import de.aniworld.pc.ui.compat.loadCachedImage
import de.aniworld.tv.data.remote.TmdbArtwork
import de.aniworld.tv.data.remote.KeylessArtwork
import de.aniworld.tv.data.remote.LetterboxdRatings
import de.aniworld.pc.platform.LetterboxdAccount
import de.aniworld.pc.platform.LetterboxdUsers
import de.aniworld.tv.data.remote.LetterboxdLists
import de.aniworld.tv.data.remote.withoutStoAnime
import de.aniworld.tv.data.remote.TitlePreview
import de.aniworld.tv.data.remote.TtlCache
import de.aniworld.tv.data.remote.StoAnimeFilter
import de.aniworld.tv.cast.CastPairing
import de.aniworld.pc.cast.PcCastManager
import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.AnimeDetail
import de.aniworld.tv.data.model.CatalogSection
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.LiveTvChannel
import de.aniworld.tv.data.model.SearchScope
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.data.model.hasPlayableEpisodes
import de.aniworld.tv.data.remote.AniWorldScraper
import de.aniworld.tv.data.remote.FilmpalastScraper
import de.aniworld.tv.data.remote.HdFilmeScraper
import de.aniworld.tv.data.remote.KissAsianScraper
import de.aniworld.tv.data.remote.SerienStreamScraper
import de.aniworld.tv.data.remote.catchingUnlessCancelled
import de.aniworld.tv.data.remote.loadErrorMessage
import de.aniworld.tv.data.remote.orThrowIfNothingLoaded
import de.aniworld.tv.data.update.AppRelease
import de.aniworld.tv.data.update.UpdateCheckResult
import de.aniworld.pc.update.UpdateManager
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import de.aniworld.pc.ui.components.TvAnimeCard
import de.aniworld.pc.ui.components.realGenreOrEmpty
import de.aniworld.pc.ui.components.TvContinueWatchingCard
import de.aniworld.pc.ui.components.TvFocusableButton
import de.aniworld.pc.ui.theme.AccentBlue
import de.aniworld.pc.ui.theme.AccentCyan
import de.aniworld.pc.ui.theme.BgElevated
import de.aniworld.pc.ui.theme.BgPrimary
import de.aniworld.pc.ui.theme.BgSurface
import de.aniworld.pc.ui.theme.FocusBorder
import de.aniworld.pc.ui.theme.TextMuted
import de.aniworld.pc.ui.theme.TextPrimary
import de.aniworld.pc.ui.theme.TextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class MainNavTab(val label: String) {
    START("Startseite"),
    HOME("Anime"),
    MOVIES("Filme"),
    SERIES("Serien"),
    LIVETV("Live TV"),
    SEARCH("Suche"),
    GENRES("Genres"),
    WATCHLIST("Merkliste"),
    SETTINGS("Einstellungen")
}

/**
 * Reiter der oberen Leiste in dieser Reihenfolge; Suche und Einstellungen sitzen als Symbole rechts.
 * Genres ist vorerst ausgeblendet (gilt nur für Anime).
 */
private val NavBarTabs = listOf(
    MainNavTab.START,
    MainNavTab.MOVIES,
    MainNavTab.SERIES,
    MainNavTab.HOME,
    MainNavTab.LIVETV,
    MainNavTab.WATCHLIST
)

/** Startet einen Titel direkt im Player (Details, Folge, Folgen der Staffel, Sprache). */
typealias PlayTitle = (AnimeDetail, EpisodeItem, List<EpisodeItem>, LanguageOption) -> Unit

private val LocalPlayTitle = staticCompositionLocalOf<PlayTitle> { { _, _, _, _ -> } }

/** Welcher Titel gerade unter welcher Reihe aufgeklappt ist ("Reihentitel|slug"); immer nur einer. */
private class ExpandedTitleState {
    var key by mutableStateOf<String?>(null)
}

private val LocalExpandedTitle = staticCompositionLocalOf { ExpandedTitleState() }

class HomeUiState {
    var activeTab by mutableStateOf(MainNavTab.START)
    var tabHistory by mutableStateOf<List<MainNavTab>>(emptyList())
    var moviesCategoryPath by mutableStateOf("OVERVIEW")
    var moviesOverviewSections by mutableStateOf<List<CatalogSection>>(emptyList())
    var moviesCategoryItems by mutableStateOf<List<AnimeCard>>(emptyList())
    // Welche Kategorie in moviesCategoryItems steckt und bis zu welcher Seite sie geladen ist ("Mehr Filme laden")
    var moviesLoadedPath by mutableStateOf<String?>(null)
    var moviesPage by mutableStateOf(1)
    var moviesCanLoadMore by mutableStateOf(true)
    var seriesCategoryPath by mutableStateOf("OVERVIEW")
    var seriesOverviewSections by mutableStateOf<List<CatalogSection>>(emptyList())
    var seriesCategoryItems by mutableStateOf<List<AnimeCard>>(emptyList())
    var seriesLoadedPath by mutableStateOf<String?>(null)
    var seriesPage by mutableStateOf(1)
    var seriesCanLoadMore by mutableStateOf(true)
    var searchScope by mutableStateOf(SearchScope.ANIMES)
    var searchQuery by mutableStateOf("")
    var searchResults by mutableStateOf<List<AnimeCard>>(emptyList())
    var selectedGenreKey by mutableStateOf(AniWorldScraper.GENRE_CATEGORIES.first().first)
    var genreItems by mutableStateOf<List<AnimeCard>>(emptyList())
    // Anime-Reiter: "OVERVIEW" oder ein AniWorld-Genre ("action", ...)
    var animeCategoryPath by mutableStateOf("OVERVIEW")
    var animeGenreItems by mutableStateOf<List<AnimeCard>>(emptyList())
    var animeLoadedPath by mutableStateOf<String?>(null)
    var animePage by mutableStateOf(1)
    var animeCanLoadMore by mutableStateOf(true)
    // Startseite: beliebteste Titel aller Anbieter (einmal laden, beim Tab-Wechsel behalten)
    var startTopMovies by mutableStateOf<List<AnimeCard>>(emptyList())
    var startPopularSeries by mutableStateOf<List<AnimeCard>>(emptyList())
    var startLoaded by mutableStateOf(false)
    val liveTv = LiveTvUiState()

    fun selectTab(newTab: MainNavTab) {
        if (newTab != activeTab) {
            if (newTab == MainNavTab.SEARCH) {
                if (activeTab == MainNavTab.MOVIES) {
                    searchScope = SearchScope.MOVIES
                } else if (activeTab == MainNavTab.SERIES) {
                    searchScope = SearchScope.SERIES
                } else if (activeTab == MainNavTab.HOME || activeTab == MainNavTab.GENRES) {
                    searchScope = SearchScope.ANIMES
                } else if (activeTab == MainNavTab.START) {
                    searchScope = SearchScope.ALL
                }
            }
            tabHistory = (tabHistory + activeTab).takeLast(10)
            activeTab = newTab
        }
    }
}

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    sections: List<CatalogSection>,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onOpenAnime: (AnimeCard) -> Unit,
    onResumeWatch: (WatchProgressEntry) -> Unit,
    onPlayLiveChannel: (LiveTvChannel) -> Unit = {},
    onUpdateFound: (AppRelease) -> Unit = {},
    onPlayTitle: PlayTitle = { _, _, _, _ -> }
) {
    val expandedTitle = remember { ExpandedTitleState() }
    // Beim Reiterwechsel aufgeklappte Banner schließen
    LaunchedEffect(uiState.activeTab) { expandedTitle.key = null }
    val preferredLang by LocalStorage.preferredLanguageFlow.collectAsState()
    val activeTabFocusRequester = remember { FocusRequester() }

    val watchlist by LocalStorage.watchlistFlow.collectAsState()
    val allProgress by LocalStorage.progressFlow.collectAsState()
    // Zu Ende geschaute Filme und Serien ohne weitere Folge gehören nicht in "Weiterschauen"
    val progressList = remember(allProgress) { allProgress.filter { it.canContinue } }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { activeTabFocusRequester.requestFocus() }
    }

    // Schrittweise Zurück-Navigation innerhalb des Hauptbildschirms
    val canGoBackInHome =
        (uiState.activeTab == MainNavTab.MOVIES && uiState.moviesCategoryPath != "OVERVIEW") ||
            (uiState.activeTab == MainNavTab.HOME && uiState.animeCategoryPath != "OVERVIEW") ||
            (uiState.activeTab == MainNavTab.SERIES && uiState.seriesCategoryPath != "OVERVIEW") ||
            (uiState.activeTab == MainNavTab.SEARCH && uiState.searchQuery.isNotEmpty()) ||
            uiState.tabHistory.isNotEmpty() ||
            uiState.activeTab != MainNavTab.START

    BackHandler(enabled = canGoBackInHome) {
        when {
            uiState.activeTab == MainNavTab.MOVIES && uiState.moviesCategoryPath != "OVERVIEW" -> {
                uiState.moviesCategoryPath = "OVERVIEW"
            }
            uiState.activeTab == MainNavTab.HOME && uiState.animeCategoryPath != "OVERVIEW" -> {
                uiState.animeCategoryPath = "OVERVIEW"
            }
            uiState.activeTab == MainNavTab.SERIES && uiState.seriesCategoryPath != "OVERVIEW" -> {
                uiState.seriesCategoryPath = "OVERVIEW"
            }
            uiState.activeTab == MainNavTab.SEARCH && uiState.searchQuery.isNotEmpty() -> {
                uiState.searchQuery = ""
            }
            uiState.tabHistory.isNotEmpty() -> {
                val prev = uiState.tabHistory.last()
                uiState.tabHistory = uiState.tabHistory.dropLast(1)
                uiState.activeTab = prev
            }
            uiState.activeTab != MainNavTab.START -> {
                uiState.activeTab = MainNavTab.START
            }
        }
    }

    CompositionLocalProvider(LocalPlayTitle provides onPlayTitle, LocalExpandedTitle provides expandedTitle) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgPrimary)
    ) {
        // ------------------- Obere TV-Navigationsleiste -------------------
        TopTvNavigationBar(
            activeTab = uiState.activeTab,
            activeTabFocusRequester = activeTabFocusRequester,
            onSelectTab = { uiState.selectTab(it) },
            preferredLanguage = preferredLang,
            onCycleLanguage = {
                val next = when (preferredLang) {
                    LanguageOption.GER_DUB -> LanguageOption.GER_SUB
                    LanguageOption.GER_SUB -> LanguageOption.ENG_SUB
                    LanguageOption.ENG_SUB -> LanguageOption.GER_DUB
                }
                LocalStorage.preferredLanguage = next
            }
        )

        // ------------------- Hauptinhalt je nach Tab -------------------
        Box(modifier = Modifier.fillMaxSize()) {
            when (uiState.activeTab) {
                MainNavTab.START -> StartTabContent(
                    uiState = uiState,
                    animeSections = sections,
                    continueWatching = progressList,
                    watchlist = watchlist,
                    onOpenAnime = onOpenAnime,
                    onResumeWatch = onResumeWatch
                )

                MainNavTab.HOME -> AnimeTabContent(
                    uiState = uiState,
                    sections = sections,
                    continueWatching = progressList,
                    watchlist = watchlist,
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    onRetry = onRetry,
                    onOpenAnime = onOpenAnime,
                    onResumeWatch = onResumeWatch
                )

                MainNavTab.MOVIES -> MoviesTabContent(
                    uiState = uiState,
                    watchlist = watchlist,
                    onOpenAnime = onOpenAnime
                )

                MainNavTab.SERIES -> SeriesTabContent(
                    uiState = uiState,
                    watchlist = watchlist,
                    onOpenAnime = onOpenAnime
                )

                MainNavTab.LIVETV -> LiveTvScreen(
                    state = uiState.liveTv,
                    onPlayChannel = onPlayLiveChannel
                )

                MainNavTab.SEARCH -> SearchTabContent(
                    uiState = uiState,
                    watchlist = watchlist,
                    animeSections = sections,
                    onOpenAnime = onOpenAnime
                )

                MainNavTab.GENRES -> GenresTabContent(
                    uiState = uiState,
                    watchlist = watchlist,
                    onOpenAnime = onOpenAnime
                )

                MainNavTab.WATCHLIST -> WatchlistTabContent(
                    watchlist = watchlist,
                    continueWatching = progressList,
                    onOpenAnime = onOpenAnime,
                    onResumeWatch = onResumeWatch
                )

                MainNavTab.SETTINGS -> SettingsTabContent(
                    preferredLanguage = preferredLang,
                    onCycleLanguage = {
                        val next = when (preferredLang) {
                            LanguageOption.GER_DUB -> LanguageOption.GER_SUB
                            LanguageOption.GER_SUB -> LanguageOption.ENG_SUB
                            LanguageOption.ENG_SUB -> LanguageOption.GER_DUB
                        }
                        LocalStorage.preferredLanguage = next
                    },
                    onUpdateFound = onUpdateFound
                )
            }
        }
    }
    }
}

@Composable
private fun TopTvNavigationBar(
    activeTab: MainNavTab,
    activeTabFocusRequester: FocusRequester,
    onSelectTab: (MainNavTab) -> Unit,
    preferredLanguage: LanguageOption,
    onCycleLanguage: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF05070B), BgPrimary)
                )
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // App Logo links
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.horizontalGradient(listOf(AccentBlue, AccentCyan))
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "ABI",
                        color = Color.White,
                        fontSize = 15.sp,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "TV",
                    color = AccentCyan,
                    fontSize = 15.sp,
                    maxLines = 1,
                    softWrap = false,
                    fontWeight = FontWeight.Bold
                )
            }

            fun focusIfActive(tab: MainNavTab): Modifier =
                if (activeTab == tab) Modifier.focusRequester(activeTabFocusRequester) else Modifier

            // Reiter direkt neben dem Logo (wie bei Streaming-Apps)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavBarTabs.forEach { tab ->
                    NavTextTab(
                        label = tab.label,
                        selected = activeTab == tab,
                        modifier = focusIfActive(tab),
                        onClick = { onSelectTab(tab) }
                    )
                }
            }

            // Rechts: Suche (Lupe) und Einstellungen (Zahnrad). Die Sprache wählt man im Player.
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavIconButton(
                    icon = Icons.Outlined.Search,
                    description = "Suche",
                    selected = activeTab == MainNavTab.SEARCH,
                    modifier = focusIfActive(MainNavTab.SEARCH),
                    onClick = { onSelectTab(MainNavTab.SEARCH) }
                )
                NavIconButton(
                    icon = Icons.Outlined.Settings,
                    description = "Einstellungen",
                    selected = activeTab == MainNavTab.SETTINGS,
                    modifier = focusIfActive(MainNavTab.SETTINGS),
                    onClick = { onSelectTab(MainNavTab.SETTINGS) }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.06f))
        )
    }
}

/** Reiter als schlichter Text; der aktive bekommt eine helle Pille, Fokus (Tastatur) einen cyanfarbenen Rand. */
@Composable
private fun NavTextTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeColor: Color? = null
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                when {
                    selected -> Color.White.copy(alpha = 0.16f)
                    hovered || focused -> Color.White.copy(alpha = 0.07f)
                    else -> Color.Transparent
                }
            )
            .border(2.dp, if (focused) FocusBorder else Color.Transparent, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (badgeColor != null) {
            Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(badgeColor))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = label,
            color = if (selected || hovered || focused) TextPrimary else TextSecondary,
            fontSize = 15.sp,
            maxLines = 1,
            softWrap = false,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

/** Rundes Symbol oben rechts (Lupe, Zahnrad). */
@Composable
private fun NavIconButton(
    icon: ImageVector,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                when {
                    selected -> Color.White.copy(alpha = 0.16f)
                    hovered || focused -> Color.White.copy(alpha = 0.07f)
                    else -> Color.Transparent
                }
            )
            .border(2.dp, if (focused) FocusBorder else Color.Transparent, CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (selected || hovered || focused) TextPrimary else TextSecondary,
            modifier = Modifier.size(24.dp)
        )
    }
}

/**
 * Startseite über alle Anbieter: Titelbild, Weiterschauen und je eine Reihe mit den beliebtesten
 * Filmen (Filmpalast), Serien (S.to) und Animes (AniWorld).
 */
@Composable
private fun StartTabContent(
    uiState: HomeUiState,
    animeSections: List<CatalogSection>,
    continueWatching: List<WatchProgressEntry>,
    watchlist: List<AnimeCard>,
    onOpenAnime: (AnimeCard) -> Unit,
    onResumeWatch: (WatchProgressEntry) -> Unit
) {
    var isLoading by remember { mutableStateOf(!uiState.startLoaded) }
    LaunchedEffect(Unit) {
        if (uiState.startLoaded) return@LaunchedEffect
        isLoading = true
        // Fällt eine der beiden Quellen aus, erscheint die andere Reihe trotzdem; die fehlende wird nach
        // kurzer Zeit (und beim nächsten Öffnen der Startseite) nochmal geladen
        for (waitMs in TitlePreview.START_RETRY_DELAYS_MS) {
            delay(waitMs)
            coroutineScope {
                val movies = async {
                    uiState.startTopMovies.ifEmpty {
                        catchingUnlessCancelled { FilmpalastScraper.fetchCategory("/movies/top") }.getOrDefault(emptyList())
                    }
                }
                val series = async {
                    uiState.startPopularSeries.ifEmpty {
                        catchingUnlessCancelled { SerienStreamScraper.fetchCategory("/beliebte-serien") }.getOrDefault(emptyList())
                    }
                }
                uiState.startTopMovies = movies.await().distinctBy { it.cleanSlug }.take(24)
                uiState.startPopularSeries = series.await().distinctBy { it.cleanSlug }
            }
            uiState.startLoaded = uiState.startTopMovies.isNotEmpty() && uiState.startPopularSeries.isNotEmpty()
            isLoading = false
            if (uiState.startLoaded) break
        }
    }

    // Beliebte Animes: die Reihe "Beliebt bei AniWorld" der AniWorld-Startseite
    val popularAnime = remember(animeSections) {
        (animeSections.firstOrNull { it.title.contains("beliebt", ignoreCase = true) } ?: animeSections.firstOrNull())
            ?.items.orEmpty()
    }
    val watchlistSlugs = remember(watchlist) { watchlist.map { it.cleanSlug }.toSet() }

    // Titelbild: je 2 zufällige Filme, Serien und Animes, immer abwechselnd
    // Serien ohne Anime (die stehen unter "Beliebte Anime")
    val stoAnimeSlugs by StoAnimeFilter.slugs.collectAsState()
    val popularSeries = remember(uiState.startPopularSeries, stoAnimeSlugs) {
        uiState.startPopularSeries.withoutStoAnime(stoAnimeSlugs).take(24)
    }
    val heroItems = remember(uiState.startTopMovies, popularSeries, popularAnime) {
        interleaveHeroPicks(listOf(uiState.startTopMovies, popularSeries, popularAnime), perSource = 2)
    }

    // Erst die Liste aufbauen, wenn es etwas zu zeigen gibt. Sonst bliebe sie an der Lade-Zeile hängen,
    // während die Inhalte darüber einsortiert werden, und öffnete ganz unten.
    if (isLoading && heroItems.isEmpty() && continueWatching.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccentCyan)
        }
        return
    }

    // Kommt das Titelbild erst nach "Weiterschauen" dazu, trotzdem oben beginnen
    val listState = rememberLazyListState()
    LaunchedEffect(heroItems.isNotEmpty()) {
        if (heroItems.isNotEmpty() && listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        if (heroItems.isNotEmpty()) {
            item(key = "start_hero") {
                HeroCarousel(items = heroItems, watchlistSlugs = watchlistSlugs, onOpenAnime = onOpenAnime)
            }
        }

        if (continueWatching.isNotEmpty()) {
            item(key = "start_continue_watching") {
                Column {
                    SectionHeader(
                        title = "🕒 Weiterschauen",
                        subtitle = "${continueWatching.size} Titel im Verlauf"
                    )
                    ScrollLazyRow(
                        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(continueWatching, key = { it.animeSlug }) { entry ->
                            TvContinueWatchingCard(
                                entry = entry,
                                onClick = { onResumeWatch(entry) },
                                onDetailClick = {
                                    onOpenAnime(AnimeCard(slug = entry.animeSlug, title = entry.animeTitle, coverUrl = entry.coverUrl))
                                }
                            )
                        }
                    }
                }
            }
        }

        val rows = listOf(
            Triple("start_movies", "🔥 Beliebte Top-Filme auf Filmpalast", uiState.startTopMovies),
            Triple("start_series", "🍿 Beliebte Serien auf S.to", popularSeries),
            Triple("start_anime", "⭐ Beliebte Anime auf AniWorld", popularAnime)
        )
        rows.filter { it.third.isNotEmpty() }.forEach { (key, title, items) ->
            item(key = key) {
                CatalogRowSection(
                    title = title,
                    items = items,
                    watchlistSlugs = watchlistSlugs,
                    onOpenAnime = onOpenAnime,
                    onFocusAnime = {}
                )
            }
        }

        if (isLoading) {
            item(key = "start_loading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(color = AccentCyan, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(text = "Lade beliebte Filme und Serien...", color = TextSecondary, fontSize = 14.sp)
                }
            }
        }
    }
}

/** AniWorld-Genres für die Genre-Seite (ohne "Beliebt"/"Neu", die in der Übersicht stehen, und ohne Isekai = Fantasy). */
private val AnimeGenres = AniWorldScraper.GENRE_CATEGORIES.filter { it.first !in setOf("beliebt", "neu", "isekai") }

/**
 * Anime-Reiter: Übersicht (Titelbild, Weiterschauen, Reihen) oder Genre-Seite – wie bei Filmen
 * und Serien über den Umschalter unter dem Titelbild.
 */
@Composable
private fun AnimeTabContent(
    uiState: HomeUiState,
    sections: List<CatalogSection>,
    continueWatching: List<WatchProgressEntry>,
    watchlist: List<AnimeCard>,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onOpenAnime: (AnimeCard) -> Unit,
    onResumeWatch: (WatchProgressEntry) -> Unit
) {
    val selectedPath = uiState.animeCategoryPath
    val scope = rememberCoroutineScope()
    var lastGenre by remember { mutableStateOf(uiState.animeLoadedPath ?: AnimeGenres.first().first) }
    var genreLoading by remember { mutableStateOf(false) }
    var genreError by remember { mutableStateOf<String?>(null) }
    var genreReloadKey by remember { mutableStateOf(0) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreFailed by remember { mutableStateOf(false) }

    LaunchedEffect(selectedPath, genreReloadKey) {
        if (selectedPath == "OVERVIEW") return@LaunchedEffect
        lastGenre = selectedPath
        if (uiState.animeLoadedPath == selectedPath && uiState.animeGenreItems.isNotEmpty()) {
            // Ein anderes Genre war vielleicht noch am Laden und wurde abgebrochen
            genreLoading = false
            return@LaunchedEffect
        }
        genreLoading = true
        val loaded = catchingUnlessCancelled { AniWorldScraper.fetchCategoryOrGenre(selectedPath) }
        genreError = loaded.exceptionOrNull()?.let(::loadErrorMessage)
        val firstPage = loaded.getOrDefault(emptyList())
        uiState.animeGenreItems = firstPage.distinctBy { it.cleanSlug }
        uiState.animeLoadedPath = selectedPath
        uiState.animePage = 1
        uiState.animeCanLoadMore = firstPage.isNotEmpty()
        loadMoreFailed = false
        genreLoading = false
    }

    // Nächste Seite des Genres anhängen ("Mehr Anime laden")
    fun loadMoreAnime() {
        if (isLoadingMore || !uiState.animeCanLoadMore) return
        val path = uiState.animeLoadedPath ?: return
        val nextPage = uiState.animePage + 1
        isLoadingMore = true
        loadMoreFailed = false
        scope.launch {
            val result = catchingUnlessCancelled { AniWorldScraper.fetchCategoryOrGenre(path, nextPage) }
            if (uiState.animeLoadedPath == path) {
                result.onSuccess { more ->
                    val known = uiState.animeGenreItems.mapTo(HashSet()) { it.cleanSlug }
                    val fresh = more.filter { known.add(it.cleanSlug) }
                    uiState.animeGenreItems = uiState.animeGenreItems + fresh
                    uiState.animePage = nextPage
                    uiState.animeCanLoadMore = fresh.isNotEmpty()
                }.onFailure {
                    // Hinter der letzten Seite antwortet AniWorld mit 404: dann ist Schluss
                    if (it.message?.contains("404") == true) uiState.animeCanLoadMore = false else loadMoreFailed = true
                }
            }
            isLoadingMore = false
        }
    }

    val switcher: @Composable () -> Unit = {
        CatalogModeSwitcher(
            isOverview = selectedPath == "OVERVIEW",
            onOverview = { uiState.animeCategoryPath = "OVERVIEW" },
            onGenre = { uiState.animeCategoryPath = lastGenre }
        )
    }

    if (selectedPath == "OVERVIEW") {
        HomeTabContent(
            switcher = switcher,
            sections = sections,
            continueWatching = continueWatching,
            watchlist = watchlist,
            isLoading = isLoading,
            errorMessage = errorMessage,
            onRetry = onRetry,
            onOpenAnime = onOpenAnime,
            onResumeWatch = onResumeWatch
        )
        return
    }

    val watchlistSlugs = remember(watchlist) { watchlist.map { it.cleanSlug }.toSet() }
    GenreBrowsePage(
        genres = AnimeGenres,
        selectedPath = selectedPath,
        onSelectGenre = { uiState.animeCategoryPath = it },
        items = uiState.animeGenreItems,
        isLoading = genreLoading || uiState.animeLoadedPath != selectedPath,
        loadingText = "Lade Animes von AniWorld...",
        emptyText = genreError ?: "Keine Animes gefunden.",
        onRetry = { genreReloadKey++ },
        watchlistSlugs = watchlistSlugs,
        onOpenAnime = onOpenAnime,
        switcher = switcher,
        gridFooter = {
            if (uiState.animeCanLoadMore) {
                item(key = "load_more_anime", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TvFocusableButton(
                            text = when {
                                isLoadingMore -> "⏳ Lade weitere Animes..."
                                loadMoreFailed -> "⚠️ Laden fehlgeschlagen – erneut versuchen"
                                else -> "⬇️ Mehr Anime laden"
                            },
                            isPrimary = true,
                            onClick = { loadMoreAnime() }
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun HomeTabContent(
    switcher: @Composable () -> Unit,
    sections: List<CatalogSection>,
    continueWatching: List<WatchProgressEntry>,
    watchlist: List<AnimeCard>,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onOpenAnime: (AnimeCard) -> Unit,
    onResumeWatch: (WatchProgressEntry) -> Unit
) {
    if (isLoading && sections.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = AccentCyan)
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Lade AniWorld-Katalog...",
                    color = TextSecondary,
                    fontSize = 15.sp
                )
            }
        }
        return
    }

    if (errorMessage != null && sections.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Verbindungsfehler: $errorMessage",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(14.dp))
                TvFocusableButton(
                    text = "Erneut versuchen",
                    isPrimary = true,
                    onClick = onRetry
                )
            }
        }
        return
    }

    // Titelbild: 6 zufällige Animes zum Durchblättern
    val heroItems = remember(sections) { randomHeroPicks(sections.flatMap { it.items }) }
    val watchlistSlugs = remember(watchlist) { watchlist.map { it.cleanSlug }.toSet() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        // 1. Titelbild mit zufälligen Vorschlägen
        if (heroItems.isNotEmpty()) {
            item(key = "hero_banner") {
                HeroCarousel(items = heroItems, watchlistSlugs = watchlistSlugs, onOpenAnime = onOpenAnime)
            }
        }
        // Umschalter "Übersicht & Highlights" / "Genre"
        item(key = "anime_switcher") { switcher() }

        // 2. Weiterschauen-Zeile (falls vorhanden)
        if (continueWatching.isNotEmpty()) {
            item(key = "row_continue_watching") {
                Column {
                    SectionHeader(
                        title = "🕒 Weiterschauen",
                        subtitle = "${continueWatching.size} Animes im Verlauf"
                    )
                    ScrollLazyRow(
                        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(continueWatching, key = { it.animeSlug }) { entry ->
                            TvContinueWatchingCard(
                                entry = entry,
                                onClick = { onResumeWatch(entry) },
                                onDetailClick = {
                                    onOpenAnime(
                                        AnimeCard(
                                            slug = entry.animeSlug,
                                            title = entry.animeTitle,
                                            coverUrl = entry.coverUrl
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // 3. Merkliste-Schnellzugriff auf der Startseite (falls befüllt)
        if (watchlist.isNotEmpty()) {
            item(key = "row_watchlist_home") {
                CatalogRowSection(
                    title = "🔖 Deine Merkliste",
                    items = watchlist,
                    watchlistSlugs = watchlistSlugs,
                    onOpenAnime = onOpenAnime,
                    onFocusAnime = {}
                )
            }
        }

        // 4. Alle AniWorld-Katalog-Reihen (Beliebt, Neue Animes, Derzeit beliebt, etc.)
        items(sections, key = { it.id }) { section ->
            CatalogRowSection(
                title = section.title,
                items = section.items,
                watchlistSlugs = watchlistSlugs,
                onOpenAnime = onOpenAnime,
                onFocusAnime = {}
            )
        }
    }
}

/**
 * Bereits geladene Details für das Titelbild (Hintergrundbild, Beschreibung …), damit nichts doppelt geladen
 * wird. Sie verfallen nach einer Weile, sonst fehlten neue Folgen bis zum Neustart.
 */
private val heroDetailCache = TtlCache<AnimeDetail>()

/** TMDB-Bilder je Titel (zusätzlich speichert [TmdbArtwork] sie auf der Platte). */
private val heroArtworkCache = TtlCache<TmdbArtwork.Artwork>()

/** TMDB-Treffer zu einem Titel (aus dem Zwischenspeicher oder neu gesucht). */
private suspend fun loadTitleArtwork(anime: AnimeCard, detail: AnimeDetail?): TmdbArtwork.Artwork? {
    heroArtworkCache[anime.cleanSlug]?.let { return it }
    val title = detail?.title?.takeIf { it.isNotBlank() } ?: anime.title
    val year = detail?.years?.let { Regex("""(19|20)\d{2}""").find(it)?.value?.toInt() }
    val found = if (TmdbArtwork.isConfigured) {
        TmdbArtwork.find(title, year, guessTmdbKind(anime, detail))
    } else {
        // Ohne TMDB-Schlüssel: TVmaze (Serien), Kitsu/AniList (Anime), Wikidata + Letterboxd (Filme)
        val kind = when {
            titleKindLabel(anime, detail) == "Anime" -> KeylessArtwork.Kind.ANIME
            guessTmdbKind(anime, detail) == TmdbArtwork.Kind.MOVIE -> KeylessArtwork.Kind.MOVIE
            else -> KeylessArtwork.Kind.TV
        }
        KeylessArtwork.find(title, year, kind)
    }
    return found?.also { heroArtworkCache[anime.cleanSlug] = it }
}

/** Letterboxd-Bewertung eines Films (über TMDB- oder IMDb-Nummer); Serien/Anime: keine. */
@Composable
private fun rememberLetterboxdRating(artwork: TmdbArtwork.Artwork?): LetterboxdRatings.Rating? {
    val isMovie = artwork?.kind == TmdbArtwork.Kind.MOVIE
    val movieId = artwork?.tmdbId?.takeIf { isMovie }
    val imdbId = artwork?.imdbId?.takeIf { isMovie }
    var rating by remember(movieId, imdbId) { mutableStateOf<LetterboxdRatings.Rating?>(null) }
    LaunchedEffect(movieId, imdbId) {
        rating = when {
            movieId != null -> LetterboxdRatings.rating(movieId)
            imdbId != null -> LetterboxdRatings.byImdb(imdbId)
            else -> null
        }
    }
    return rating
}

private val LetterboxdGreen = Color(0xFF00E054)

/** Graues Kästchen für Eckdaten in der Info-Kachel. */
@Composable
private fun TileChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(BgElevated)
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = text, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Bewertung der Seite einheitlich als "★ 7,2" (ohne doppelte Sterne/Emojis); null wenn keine Zahl drinsteht. */
private fun formatSiteRating(raw: String?): String? {
    val number = raw?.let { Regex("""\d+(?:[.,]\d+)?""").find(it)?.value } ?: return null
    return "★ " + number.replace('.', ',')
}

/** Kleines Kästchen "LB ★ 3,9" (Letterboxd-Bewertung) – nur Anzeige. */
@Composable
private fun LetterboxdChip(rating: LetterboxdRatings.Rating, large: Boolean = false) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(BgElevated)
            .border(1.dp, LetterboxdGreen.copy(alpha = 0.45f), shape)
            .padding(horizontal = if (large) 12.dp else 10.dp, vertical = if (large) 5.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(LetterboxdGreen))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "LB" + (rating.shortLabel?.let { " ★ $it" } ?: ""),
            color = TextPrimary,
            fontSize = if (large) 13.sp else 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** Wahrscheinlicher Typ für die TMDB-Suche; der andere wird notfalls auch probiert. */
private fun guessTmdbKind(anime: AnimeCard, detail: AnimeDetail?): TmdbArtwork.Kind = when {
    anime.isSto || anime.isKissAsian -> TmdbArtwork.Kind.TV
    anime.isFilmpalast -> TmdbArtwork.Kind.MOVIE
    anime.isHdFilme -> if (detail?.seasons?.isNotEmpty() == true) TmdbArtwork.Kind.TV else TmdbArtwork.Kind.MOVIE
    else -> TmdbArtwork.Kind.TV // AniWorld: meist Serien
}

/** Dieselbe Quelle wie die Detailseite, je nach Anbieter des Titels. */
/**
 * Details aus dem Zwischenspeicher oder von der Seite; null, wenn sie nicht laden. Ohne abspielbare Folgen (Störung
 * beim Anbieter, noch nicht erschienen) wird nichts gemerkt, sonst bliebe der Titel bis zum Neustart ohne Folgen.
 */
private suspend fun loadHeroDetail(slug: String): AnimeDetail? = heroDetailCache[slug]
    ?: catchingUnlessCancelled { fetchHeroDetail(slug) }.getOrNull()
        ?.also { if (it.hasPlayableEpisodes) heroDetailCache[slug] = it }

private suspend fun fetchHeroDetail(slug: String): AnimeDetail = when {
    FilmpalastScraper.isFilmpalastSlug(slug) -> FilmpalastScraper.fetchDetail(slug)
    HdFilmeScraper.isHdFilmeSlug(slug) -> HdFilmeScraper.fetchDetail(slug)
    SerienStreamScraper.isStoSlug(slug) -> SerienStreamScraper.fetchDetail(slug)
    KissAsianScraper.isKissAsianSlug(slug) -> KissAsianScraper.fetchDetail(slug)
    else -> AniWorldScraper.fetchAnimeDetail(slug)
}

/** Art des Titels für Kacheln und Titelbild: "Film", "Serie" oder "Anime". */
private fun titleKindLabel(anime: AnimeCard, detail: AnimeDetail?): String = when {
    anime.isSto || anime.isKissAsian -> "Serie"
    anime.isFilmpalast -> "Film"
    anime.isHdFilme -> if (detail?.seasons?.isNotEmpty() == true) "Serie" else "Film"
    else -> "Anime"
}

/** Anzahl der Vorschläge im Titelbild. */
private const val HERO_COUNT = 6

/** Zufällige Titel fürs Titelbild (nur mit Cover, ohne Doppelte). */
private fun randomHeroPicks(pool: List<AnimeCard>, count: Int = HERO_COUNT): List<AnimeCard> =
    pool.filter { it.coverUrl.isNotBlank() }.distinctBy { it.cleanSlug }.shuffled().take(count)

/** Je [perSource] zufällige Titel aus jeder Quelle, abwechselnd angeordnet (Film, Serie, Anime, Film, …). */
private fun interleaveHeroPicks(sources: List<List<AnimeCard>>, perSource: Int): List<AnimeCard> {
    val picks = sources.map { randomHeroPicks(it, perSource) }
    return (0 until perSource)
        .flatMap { round -> picks.mapNotNull { it.getOrNull(round) } }
        .distinctBy { it.cleanSlug }
}

/**
 * Titelbild als Karussell: zeigt die Vorschläge nacheinander (alle 9 s, Pause solange die Maus
 * darauf ist), mit Pfeilen links/rechts und Punkten zum direkten Springen.
 */
@Composable
private fun HeroCarousel(
    items: List<AnimeCard>,
    watchlistSlugs: Set<String>,
    onOpenAnime: (AnimeCard) -> Unit
) {
    var index by remember(items) { mutableStateOf(0) }
    val safeIndex = index.coerceIn(0, items.lastIndex)
    val hoverSource = remember { MutableInteractionSource() }
    val isHovered by hoverSource.collectIsHoveredAsState()

    fun previous() { index = (safeIndex - 1 + items.size) % items.size }
    fun next() { index = (safeIndex + 1) % items.size }

    LaunchedEffect(items, safeIndex, isHovered) {
        if (items.size < 2 || isHovered) return@LaunchedEffect
        delay(9_000)
        next()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(hoverSource)
    ) {
        Crossfade(targetState = items[safeIndex], animationSpec = tween(450), label = "heroCarousel") { anime ->
            HeroBanner(
                anime = anime,
                isBookmarked = anime.cleanSlug in watchlistSlugs,
                onOpenDetail = { onOpenAnime(anime) },
                onToggleWatchlist = { LocalStorage.toggleWatchlist(anime) },
                loadDelayMs = 0
            )
        }

        if (items.size > 1) {
            HeroArrow(
                icon = Icons.Filled.ChevronLeft,
                description = "Vorheriger Vorschlag",
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 14.dp),
                onClick = { previous() }
            )
            HeroArrow(
                icon = Icons.Filled.ChevronRight,
                description = "Nächster Vorschlag",
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp),
                onClick = { next() }
            )
            // Punkte: welcher Vorschlag gerade läuft, anklickbar
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 64.dp, bottom = 26.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.indices.forEach { i ->
                    val active = i == safeIndex
                    Box(
                        modifier = Modifier
                            .width(if (active) 22.dp else 8.dp)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (active) Color.White else Color.White.copy(alpha = 0.35f))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { index = i }
                    )
                }
            }
        }
    }
}

/** Runder Pfeil am Rand des Titelbilds. */
@Composable
private fun HeroArrow(icon: ImageVector, description: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = if (hovered || focused) 0.75f else 0.45f))
            .border(2.dp, if (focused) FocusBorder else Color.White.copy(alpha = 0.15f), CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(30.dp))
    }
}

/**
 * Großes Titelbild im Stil von Streaming-Apps: breites Hintergrundbild, darüber unten links
 * Titel, Eckdaten, Beschreibung und die Knöpfe. Fehlen die Details noch, wird das Cover gezeigt.
 */
@Composable
private fun HeroBanner(
    anime: AnimeCard,
    isBookmarked: Boolean,
    onOpenDetail: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier,
    /** Gesetzt = aufgeklappter Banner unter einer Reihe, mit X zum Schließen. */
    onClose: (() -> Unit)? = null,
    loadDelayMs: Long = 350
) {
    val slug = anime.cleanSlug
    var detail by remember(slug) { mutableStateOf(heroDetailCache[slug]) }
    var artwork by remember(slug) { mutableStateOf(heroArtworkCache[slug]) }
    LaunchedEffect(slug) {
        if (detail == null) {
            // Kurz warten: beim Überfahren vieler Karten nur den Titel laden, auf dem man stehen bleibt
            delay(loadDelayMs)
            detail = loadHeroDetail(slug)
        }
        if (artwork == null) artwork = loadTitleArtwork(anime, detail)
    }

    // Hintergrund: TMDB, sonst das Bild der Seite – aber nur, wenn es wirklich querformatig ist.
    // Ein gestrecktes Hochformat-Poster wäre unscharf.
    val candidate = artwork?.backdropUrl
        ?: detail?.backdropUrl?.takeIf { it.isNotBlank() && it != anime.coverUrl }
    var backdropBitmap by remember(candidate) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(candidate) {
        val url = candidate ?: return@LaunchedEffect
        val bitmap = catchingUnlessCancelled { loadCachedImage(url) }.getOrNull() ?: return@LaunchedEffect
        if (bitmap.width >= bitmap.height * 1.4f) backdropBitmap = bitmap
    }
    val logoUrl = artwork?.logoUrl
    var logoBitmap by remember(logoUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(logoUrl) {
        val url = logoUrl ?: return@LaunchedEffect
        logoBitmap = catchingUnlessCancelled { loadCachedImage(url) }.getOrNull()
    }

    // "Abspielen": Film bzw. zuletzt geschaute Folge (sonst Folge 1) direkt im Vollbild starten
    val playTitle = LocalPlayTitle.current
    val scope = rememberCoroutineScope()
    val progressList by LocalStorage.progressFlow.collectAsState()
    val savedProgress = remember(progressList, slug) { LocalStorage.getProgressForAnime(slug)?.takeIf { it.canContinue } }
    var isStarting by remember(slug) { mutableStateOf(false) }
    var playError by remember(slug) { mutableStateOf<String?>(null) }
    fun play() {
        if (isStarting) return
        scope.launch {
            isStarting = true
            playError = null
            val loaded = detail?.takeIf { it.hasPlayableEpisodes } ?: loadHeroDetail(slug)?.also { detail = it }
            val language = LocalStorage.preferredLanguage
            val episode = loaded?.let { TitlePreview.pickEpisode(slug, it, language) }
            isStarting = false
            if (loaded == null) {
                playError = "Titel konnte nicht geladen werden."
                return@launch
            }
            if (episode == null) {
                playError = "Keine Folge gefunden – bitte über „Details“ auswählen."
                return@launch
            }
            playTitle(loaded, episode, loaded.episodes, language)
        }
    }

    val shape = RoundedCornerShape(18.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp, vertical = 6.dp)
    ) {
        val heroHeight = (maxWidth * 0.40f).coerceIn(340.dp, 560.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .clip(shape)
                .background(BgSurface)
                .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
        ) {
            val wideBackdrop = backdropBitmap
            if (wideBackdrop != null) {
                Image(
                    bitmap = wideBackdrop,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (anime.coverUrl.isNotBlank()) {
                // Nur ein kleines Hochformat-Cover: weichgezeichnet als Stimmung, rechts scharf als Poster
                AsyncImage(
                    model = anime.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.75f,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(48.dp)
                )
            }

            // Abdunkeln links (Text) und unten (Übergang zur Seite)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to BgPrimary.copy(alpha = 0.92f),
                            0.35f to BgPrimary.copy(alpha = 0.70f),
                            0.65f to Color.Transparent
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to BgPrimary.copy(alpha = 0.85f)
                        )
                    )
            )

            if (wideBackdrop == null && anime.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = anime.coverUrl,
                    contentDescription = anime.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 56.dp)
                        .fillMaxHeight(0.78f)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .widthIn(max = 680.dp)
                    .padding(start = 40.dp, end = 24.dp, bottom = 36.dp)
            ) {
                Text(
                    text = titleKindLabel(anime, detail).uppercase() + "  ·  " + when {
                        anime.cleanSlug.startsWith("filmpalast:") -> "FILMPALAST HIGHLIGHT"
                        anime.cleanSlug.startsWith("sto:") || anime.cleanSlug.startsWith("/serie/") -> "SERIENSTREAM HIGHLIGHT"
                        anime.isKissAsian -> "KISSASIAN HIGHLIGHT"
                        anime.cleanSlug.startsWith("hdfilme:") -> "HD-FILME HIGHLIGHT"
                        else -> "ANIWORLD EMPFEHLUNG"
                    },
                    color = AccentCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                val heroTitle = detail?.title?.takeIf { it.isNotBlank() } ?: anime.title
                val logo = logoBitmap
                if (logo != null) {
                    // Titel-Logo von TMDB statt Schrift (wie bei Streaming-Apps)
                    Image(
                        bitmap = logo,
                        contentDescription = heroTitle,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .heightIn(max = 130.dp)
                            .aspectRatio(logo.width.toFloat() / logo.height.coerceAtLeast(1))
                    )
                } else {
                    Text(
                        text = heroTitle,
                        color = TextPrimary,
                        fontSize = 44.sp,
                        lineHeight = 48.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Eckdaten wie "Action • Fantasy • 2023 • FSK 12"
                val meta = buildList {
                    val genres = detail?.genres.orEmpty().filter { it.isNotBlank() }.take(2)
                    if (genres.isNotEmpty()) addAll(genres) else anime.realGenreOrEmpty().takeIf { it.isNotBlank() }?.let { add(it) }
                    detail?.years?.takeIf { it.isNotBlank() }?.let { add(it) }
                    detail?.ageRating?.takeIf { it.isNotBlank() }?.let { add(if (it.all(Char::isDigit)) "FSK $it" else it) }
                }
                val letterboxd = rememberLetterboxdRating(artwork)
                if (meta.isNotEmpty() || letterboxd != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta.joinToString("  •  "),
                                color = TextPrimary.copy(alpha = 0.9f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                        letterboxd?.takeIf { it.average != null }?.let { LetterboxdChip(it, large = true) }
                    }
                }

                detail?.description?.takeIf { it.isNotBlank() }?.let { description ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = description,
                        color = TextPrimary.copy(alpha = 0.85f),
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HeroButton(
                        text = when {
                            isStarting -> "Lädt …"
                            savedProgress != null -> "▶  Weiterschauen"
                            else -> "▶  Abspielen"
                        },
                        primary = true,
                        onClick = { play() }
                    )
                    HeroButton(
                        text = "ⓘ  Details",
                        primary = false,
                        onClick = onOpenDetail
                    )
                    HeroButton(
                        text = if (isBookmarked) "✓  Auf der Merkliste" else "+  Merkliste",
                        primary = false,
                        onClick = onToggleWatchlist
                    )
                }
                playError?.let {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(text = it, color = AccentAmber, fontSize = 13.sp)
                }
            }

            if (onClose != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    NavIconButton(
                        icon = Icons.Filled.Close,
                        description = "Schließen",
                        selected = false,
                        onClick = onClose
                    )
                }
            }
        }
    }
}

/** Knöpfe im Titelbild: weiß gefüllt (Hauptaktion) bzw. halbtransparent. */
@Composable
private fun HeroButton(text: String, primary: Boolean, onClick: () -> Unit, compact: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val active = focused || hovered
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                when {
                    primary && active -> Color.White.copy(alpha = 0.80f)
                    primary -> Color.White
                    active -> Color.White.copy(alpha = 0.30f)
                    else -> Color.White.copy(alpha = 0.18f)
                }
            )
            .border(2.dp, if (focused) FocusBorder else Color.Transparent, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = if (compact) 16.dp else 26.dp, vertical = if (compact) 8.dp else 12.dp)
    ) {
        Text(
            text = text,
            color = if (primary) Color(0xFF0B0E14) else TextPrimary,
            fontSize = if (compact) 14.sp else 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun CatalogRowSection(
    title: String,
    items: List<AnimeCard>,
    watchlistSlugs: Set<String>,
    onOpenAnime: (AnimeCard) -> Unit,
    onFocusAnime: (AnimeCard) -> Unit,
    subtitle: String = "${items.size} Titel"
) {
    // Klick auf eine Karte: an ihrer Stelle in der Reihe erscheint ein breites Info-Feld,
    // die übrigen Titel reihen sich dahinter an und bleiben auswählbar
    val expandedState = LocalExpandedTitle.current
    val expandedSlug = expandedState.key?.takeIf { it.startsWith("$title|") }?.removePrefix("$title|")
    val rowState = rememberLazyListState()

    // Info-Feld ins Bild holen, falls es am Rand steht
    LaunchedEffect(expandedSlug) {
        val index = items.indexOfFirst { it.cleanSlug == expandedSlug }
        if (index < 0) return@LaunchedEffect
        delay(60)
        val visible = rowState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        val viewportEnd = rowState.layoutInfo.viewportEndOffset
        if (visible == null || visible.offset < 0 || visible.offset + visible.size > viewportEnd) {
            rowState.animateScrollToItem(index)
        }
    }

    Column {
        SectionHeader(title = title, subtitle = subtitle)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // Ein Viertel der Reihenbreite, aber nie so schmal, dass Text und Knöpfe nicht mehr passen
            val panelWidth = ((maxWidth - 72.dp) / 4).coerceAtLeast(520.dp)
            ScrollLazyRow(
                state = rowState,
                contentPadding = PaddingValues(horizontal = 36.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(items, key = { "${title}_${it.cleanSlug}" }) { anime ->
                    if (anime.cleanSlug == expandedSlug) {
                        TitleInfoPanel(
                            anime = anime,
                            isBookmarked = anime.cleanSlug in watchlistSlugs,
                            onOpenDetail = { onOpenAnime(anime) },
                            onToggleWatchlist = { LocalStorage.toggleWatchlist(anime) },
                            onClose = { expandedState.key = null },
                            modifier = Modifier
                                .width(panelWidth)
                                .height(TitleTileHeight)
                        )
                    } else {
                        TvAnimeCard(
                            anime = anime,
                            isBookmarked = anime.cleanSlug in watchlistSlugs,
                            onClick = { expandedState.key = "$title|${anime.cleanSlug}" },
                            onFocused = { onFocusAnime(anime) }
                        )
                    }
                }
            }
        }
    }
}

/** Höhe des Info-Felds in der Reihe = Höhe eines Karten-Covers (152 dp breit, 2:3). */
private val TitleTileHeight = 228.dp

/**
 * Kompaktes Info-Feld an der Stelle einer Kartenreihe (gleiche Höhe): Poster links, rechts
 * Jahr/Bewertung, Titel, Genres, Beschreibung und Knöpfe – "Abspielen" startet direkt im Vollbild.
 */
@Composable
private fun TitleInfoPanel(
    anime: AnimeCard,
    isBookmarked: Boolean,
    onOpenDetail: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val slug = anime.cleanSlug
    var detail by remember(slug) { mutableStateOf(heroDetailCache[slug]) }
    var artwork by remember(slug) { mutableStateOf(heroArtworkCache[slug]) }
    LaunchedEffect(slug) {
        if (detail == null) {
            detail = loadHeroDetail(slug)
        }
        // TMDB-Treffer (für die Letterboxd-Bewertung von Filmen)
        if (artwork == null) artwork = loadTitleArtwork(anime, detail)
    }
    val letterboxd = rememberLetterboxdRating(artwork)

    val playTitle = LocalPlayTitle.current
    val scope = rememberCoroutineScope()
    val progressList by LocalStorage.progressFlow.collectAsState()
    val savedProgress = remember(progressList, slug) { LocalStorage.getProgressForAnime(slug)?.takeIf { it.canContinue } }
    var isStarting by remember(slug) { mutableStateOf(false) }
    var playError by remember(slug) { mutableStateOf<String?>(null) }
    fun play() {
        if (isStarting) return
        scope.launch {
            isStarting = true
            playError = null
            val loaded = detail?.takeIf { it.hasPlayableEpisodes } ?: loadHeroDetail(slug)?.also { detail = it }
            val language = LocalStorage.preferredLanguage
            val episode = loaded?.let { TitlePreview.pickEpisode(slug, it, language) }
            isStarting = false
            if (loaded == null) {
                playError = "Titel konnte nicht geladen werden."
                return@launch
            }
            if (episode == null) {
                playError = "Keine Folge gefunden – bitte über „Details“ auswählen."
                return@launch
            }
            playTitle(loaded, episode, loaded.episodes, language)
        }
    }

    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(BgSurface)
            .border(1.dp, AccentCyan.copy(alpha = 0.35f), shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = detail?.coverUrl?.takeIf { it.isNotBlank() } ?: anime.coverUrl,
                contentDescription = anime.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
            )

            Spacer(modifier = Modifier.width(18.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(end = 36.dp),
                verticalArrangement = Arrangement.Center
            ) {
                // Eckdaten als kleine Kästchen: Art (Film/Serie/Anime), Jahr, Bewertung, FSK
                // Eckdaten: Art · Jahr · Bewertung · FSK. Bei Filmen die Letterboxd-Bewertung ("LB ★ 3,9")
                // statt der Bewertung der Streaming-Seite.
                val kind = titleKindLabel(anime, detail)
                val year = detail?.years?.takeIf { it.isNotBlank() }
                val siteRating = if (kind == "Film") null else formatSiteRating(detail?.rating)
                val fsk = detail?.ageRating?.takeIf { it.isNotBlank() }?.let { if (it.all(Char::isDigit)) "FSK $it" else it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TileChip(kind)
                    year?.let { TileChip(it) }
                    if (kind == "Film") letterboxd?.takeIf { it.average != null }?.let { LetterboxdChip(it) }
                    siteRating?.let { TileChip(it) }
                    fsk?.let { TileChip(it) }
                }
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = detail?.title?.takeIf { it.isNotBlank() } ?: anime.title,
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val genres = detail?.genres.orEmpty().filter { it.isNotBlank() }.take(3)
                val genreLine = if (genres.isNotEmpty()) genres.joinToString(", ") else anime.realGenreOrEmpty()
                if (genreLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    // "Genre:" ausdrücklich davor, die Genres selbst in Cyan
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = TextSecondary, fontWeight = FontWeight.Medium)) { append("Genre: ") }
                            withStyle(SpanStyle(color = AccentCyan, fontWeight = FontWeight.SemiBold)) { append(genreLine) }
                        },
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                detail?.description?.takeIf { it.isNotBlank() }?.let { description ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = description,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    HeroButton(
                        text = when {
                            isStarting -> "Lädt …"
                            savedProgress != null -> "▶  Weiterschauen"
                            else -> "▶  Abspielen"
                        },
                        primary = true,
                        compact = true,
                        onClick = { play() }
                    )
                    // In der schmalen Kachel nur als runde Symbole
                    TileIconButton(
                        icon = if (isBookmarked) Icons.Filled.Check else Icons.Filled.Add,
                        description = if (isBookmarked) "Auf der Merkliste" else "Zur Merkliste",
                        onClick = onToggleWatchlist
                    )
                    TileIconButton(icon = Icons.Outlined.Info, description = "Details", onClick = onOpenDetail)
                }
                playError?.let {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = it, color = AccentAmber, fontSize = 12.sp, maxLines = 1)
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
        ) {
            NavIconButton(icon = Icons.Filled.Close, description = "Schließen", selected = false, onClick = onClose)
        }
    }
}

/** Rundes Symbol in der Info-Kachel (Watchlist, Details). */
@Composable
private fun TileIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        NavIconButton(icon = icon, description = description, selected = false, onClick = onClick, modifier = Modifier.size(36.dp))
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String = "") {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp, vertical = 4.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = TextMuted,
                fontSize = 12.sp
            )
        }
    }
}

// =========================================================================
// TAB: FILME (HD-FILME.ONE)
// =========================================================================

@Composable
private fun MoviesTabContent(
    uiState: HomeUiState,
    watchlist: List<AnimeCard>,
    onOpenAnime: (AnimeCard) -> Unit
) {
    val selectedCategoryPath = uiState.moviesCategoryPath
    val scope = rememberCoroutineScope()

    // Bereits geladene Kategorien (inkl. nachgeladener Seiten) nach Detailseite/Tab-Wechsel nicht neu laden
    fun needsLoad(path: String): Boolean = if (path == "OVERVIEW") {
        uiState.moviesOverviewSections.isEmpty()
    } else {
        uiState.moviesLoadedPath != path || uiState.moviesCategoryItems.isEmpty()
    }

    var isLoading by remember { mutableStateOf(needsLoad(selectedCategoryPath)) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreFailed by remember { mutableStateOf(false) }

    LaunchedEffect(selectedCategoryPath, reloadKey) {
        val path = selectedCategoryPath
        if (!needsLoad(path)) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        if (path == "OVERVIEW") {
            val loaded = catchingUnlessCancelled { FilmpalastScraper.fetchHomeSections() }
            loadError = loaded.exceptionOrNull()?.let(::loadErrorMessage)
            uiState.moviesOverviewSections = loaded.getOrDefault(emptyList())
        } else {
            val loaded = catchingUnlessCancelled { FilmpalastScraper.fetchCategory(path) }
            loadError = loaded.exceptionOrNull()?.let(::loadErrorMessage)
            val firstPage = loaded.getOrDefault(emptyList())
            uiState.moviesCategoryItems = firstPage.distinctBy { it.cleanSlug }
            uiState.moviesLoadedPath = path
            uiState.moviesPage = 1
            uiState.moviesCanLoadMore = firstPage.isNotEmpty()
            loadMoreFailed = false
        }
        isLoading = false
    }

    fun loadMoreMovies() {
        if (isLoadingMore || !uiState.moviesCanLoadMore) return
        val path = uiState.moviesLoadedPath ?: return
        val nextPage = uiState.moviesPage + 1
        isLoadingMore = true
        loadMoreFailed = false
        scope.launch {
            val result = catchingUnlessCancelled { FilmpalastScraper.fetchCategory(path, nextPage) }
            // Inzwischen andere Kategorie gewählt: Ergebnis verwerfen
            if (uiState.moviesLoadedPath == path) {
                result.onSuccess { more ->
                    // Doppelte Titel würden die Schlüssel im Raster sprengen; keine neuen Titel = letzte Seite
                    val known = uiState.moviesCategoryItems.mapTo(HashSet()) { it.cleanSlug }
                    val fresh = more.filter { known.add(it.cleanSlug) }
                    uiState.moviesCategoryItems = uiState.moviesCategoryItems + fresh
                    uiState.moviesPage = nextPage
                    uiState.moviesCanLoadMore = fresh.isNotEmpty()
                }.onFailure {
                    loadMoreFailed = true
                }
            }
            isLoadingMore = false
        }
    }

    CatalogBrowser(
        // Nur echte Genres; "Top"/"Neu" stecken schon in der Übersicht
        genres = FilmpalastScraper.CATEGORIES.filter { "/genre/" in it.first },
        selectedCategoryPath = selectedCategoryPath,
        onSelectCategory = { uiState.moviesCategoryPath = it },
        overviewSections = uiState.moviesOverviewSections,
        categoryItems = uiState.moviesCategoryItems,
        isLoading = isLoading ||
            (selectedCategoryPath != "OVERVIEW" && uiState.moviesLoadedPath != selectedCategoryPath),
        loadingText = "Lade Filme von Filmpalast...",
        emptyText = loadError ?: "Keine Filme gefunden.",
        onRetry = { reloadKey++ },
        watchlist = watchlist,
        onOpenAnime = onOpenAnime,
        gridFooter = {
            if (uiState.moviesCanLoadMore) {
                item(key = "load_more_movies", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TvFocusableButton(
                            text = when {
                                isLoadingMore -> "⏳ Lade weitere Filme..."
                                loadMoreFailed -> "⚠️ Laden fehlgeschlagen – erneut versuchen"
                                else -> "⬇️ Mehr Filme laden"
                            },
                            isPrimary = true,
                            onClick = { loadMoreMovies() }
                        )
                    }
                }
            }
        }
    )
}

// =========================================================================
// TAB: SERIEN (SERIENSTREAM / S.TO)
// =========================================================================

@Composable
private fun SeriesTabContent(
    uiState: HomeUiState,
    watchlist: List<AnimeCard>,
    onOpenAnime: (AnimeCard) -> Unit
) {
    val selectedCategoryPath = uiState.seriesCategoryPath

    fun needsLoad(path: String): Boolean = if (path == "OVERVIEW") {
        uiState.seriesOverviewSections.isEmpty()
    } else {
        uiState.seriesLoadedPath != path || uiState.seriesCategoryItems.isEmpty()
    }

    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(needsLoad(selectedCategoryPath)) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreFailed by remember { mutableStateOf(false) }

    LaunchedEffect(selectedCategoryPath, reloadKey) {
        val path = selectedCategoryPath
        if (!needsLoad(path)) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        if (path == "OVERVIEW") {
            val loaded = catchingUnlessCancelled { SerienStreamScraper.fetchHomeSections() }
            loadError = loaded.exceptionOrNull()?.let(::loadErrorMessage)
            uiState.seriesOverviewSections = loaded.getOrDefault(emptyList())
        } else {
            val loaded = catchingUnlessCancelled { SerienStreamScraper.fetchCategory(path) }
            loadError = loaded.exceptionOrNull()?.let(::loadErrorMessage)
            val firstPage = loaded.getOrDefault(emptyList())
            uiState.seriesCategoryItems = firstPage.distinctBy { it.cleanSlug }
            uiState.seriesLoadedPath = path
            uiState.seriesPage = 1
            uiState.seriesCanLoadMore = firstPage.isNotEmpty()
            loadMoreFailed = false
        }
        isLoading = false
    }

    // Nächste Seite des Genres anhängen ("Mehr Serien laden")
    fun loadMoreSeries() {
        if (isLoadingMore || !uiState.seriesCanLoadMore) return
        val path = uiState.seriesLoadedPath ?: return
        val nextPage = uiState.seriesPage + 1
        isLoadingMore = true
        loadMoreFailed = false
        scope.launch {
            val result = catchingUnlessCancelled { SerienStreamScraper.fetchCategory(path, nextPage) }
            // Inzwischen anderes Genre gewählt: Ergebnis verwerfen
            if (uiState.seriesLoadedPath == path) {
                result.onSuccess { more ->
                    // Keine neuen Titel = letzte Seite
                    val known = uiState.seriesCategoryItems.mapTo(HashSet()) { it.cleanSlug }
                    val fresh = more.filter { known.add(it.cleanSlug) }
                    uiState.seriesCategoryItems = uiState.seriesCategoryItems + fresh
                    uiState.seriesPage = nextPage
                    uiState.seriesCanLoadMore = fresh.isNotEmpty()
                }.onFailure {
                    loadMoreFailed = true
                }
            }
            isLoadingMore = false
        }
    }

    // Anime gehören in den Anime-Reiter: hier herausfiltern
    val stoAnimeSlugs by StoAnimeFilter.slugs.collectAsState()
    val seriesSections = remember(uiState.seriesOverviewSections, stoAnimeSlugs) {
        uiState.seriesOverviewSections
            .map { it.copy(items = it.items.withoutStoAnime(stoAnimeSlugs)) }
            .filter { it.items.isNotEmpty() }
    }
    val seriesItems = remember(uiState.seriesCategoryItems, stoAnimeSlugs) {
        uiState.seriesCategoryItems.withoutStoAnime(stoAnimeSlugs)
    }

    CatalogBrowser(
        // Nur echte Genres; "Beliebt"/"Neu" stecken schon in der Übersicht
        genres = SerienStreamScraper.CATEGORIES.filter { "/genre/" in it.first },
        selectedCategoryPath = selectedCategoryPath,
        onSelectCategory = { uiState.seriesCategoryPath = it },
        overviewSections = seriesSections,
        categoryItems = seriesItems,
        isLoading = isLoading ||
            (selectedCategoryPath != "OVERVIEW" && uiState.seriesLoadedPath != selectedCategoryPath),
        loadingText = "Lade Serien von S.to...",
        emptyText = loadError ?: "Keine Serien gefunden.",
        onRetry = { reloadKey++ },
        watchlist = watchlist,
        onOpenAnime = onOpenAnime,
        gridFooter = {
            if (uiState.seriesCanLoadMore) {
                item(key = "load_more_series", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TvFocusableButton(
                            text = when {
                                isLoadingMore -> "⏳ Lade weitere Serien..."
                                loadMoreFailed -> "⚠️ Laden fehlgeschlagen – erneut versuchen"
                                else -> "⬇️ Mehr Serien laden"
                            },
                            isPrimary = true,
                            onClick = { loadMoreSeries() }
                        )
                    }
                }
            }
        }
    )
}

/**
 * Gemeinsamer Aufbau von Filme- und Serien-Tab. Unter dem Titelbild wählt ein Umschalter zwischen
 * "Übersicht & Highlights" (Reihen) und "Genre" (eigene Seite: links die Genres, rechts die Titel).
 * [gridFooter] hängt z. B. "Mehr Filme laden" ans Raster an.
 */
@Composable
private fun CatalogBrowser(
    genres: List<Pair<String, String>>,
    selectedCategoryPath: String,
    onSelectCategory: (String) -> Unit,
    overviewSections: List<CatalogSection>,
    categoryItems: List<AnimeCard>,
    isLoading: Boolean,
    loadingText: String,
    emptyText: String,
    onRetry: () -> Unit,
    watchlist: List<AnimeCard>,
    onOpenAnime: (AnimeCard) -> Unit,
    gridFooter: LazyGridScope.() -> Unit = {}
) {
    val isOverview = selectedCategoryPath == "OVERVIEW"
    val watchlistSlugs = remember(watchlist) { watchlist.map { it.cleanSlug }.toSet() }

    // Titelbild: 6 zufällige Titel dieses Bereichs (Filme bzw. Serien)
    val heroItems = remember(overviewSections) { randomHeroPicks(overviewSections.flatMap { it.items }) }

    // Zuletzt gewähltes Genre merken, damit "Genre" dort weitermacht
    var lastGenre by remember { mutableStateOf(genres.firstOrNull()?.first) }
    LaunchedEffect(selectedCategoryPath) {
        if (genres.any { it.first == selectedCategoryPath }) lastGenre = selectedCategoryPath
    }
    val switcher: @Composable () -> Unit = {
        CatalogModeSwitcher(
            isOverview = isOverview,
            onOverview = { onSelectCategory("OVERVIEW") },
            onGenre = { (lastGenre ?: genres.firstOrNull()?.first)?.let(onSelectCategory) }
        )
    }

    if (isOverview) {
        when {
            isLoading -> CatalogLoading(loadingText)
            overviewSections.isEmpty() -> CatalogEmpty(emptyText, onRetry)
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                if (heroItems.isNotEmpty()) {
                    item(key = "catalog_hero") {
                        HeroCarousel(items = heroItems, watchlistSlugs = watchlistSlugs, onOpenAnime = onOpenAnime)
                    }
                }
                item(key = "catalog_switcher") { switcher() }
                items(overviewSections, key = { it.id }) { section ->
                    CatalogRowSection(
                        title = section.title,
                        items = section.items,
                        watchlistSlugs = watchlistSlugs,
                        onOpenAnime = onOpenAnime,
                        onFocusAnime = {}
                    )
                }
            }
        }
        return
    }

    GenreBrowsePage(
        genres = genres,
        selectedPath = selectedCategoryPath,
        onSelectGenre = onSelectCategory,
        items = categoryItems,
        isLoading = isLoading,
        loadingText = loadingText,
        emptyText = emptyText,
        onRetry = onRetry,
        watchlistSlugs = watchlistSlugs,
        onOpenAnime = onOpenAnime,
        switcher = switcher,
        gridFooter = gridFooter
    )
}

/** Genre-Seite (Filme, Serien, Anime): oben der Umschalter, links die Genres, rechts die Titel. */
@Composable
private fun GenreBrowsePage(
    genres: List<Pair<String, String>>,
    selectedPath: String,
    onSelectGenre: (String) -> Unit,
    items: List<AnimeCard>,
    isLoading: Boolean,
    loadingText: String,
    emptyText: String,
    onRetry: () -> Unit,
    watchlistSlugs: Set<String>,
    onOpenAnime: (AnimeCard) -> Unit,
    switcher: @Composable () -> Unit,
    gridFooter: LazyGridScope.() -> Unit = {}
) {
    // Klick auf einen Titel: an seiner Stelle im Raster erscheint die Info-Kachel (wie in den Reihen)
    val expandedState = LocalExpandedTitle.current
    val expandedSlug = expandedState.key?.takeIf { it.startsWith("genre|") }?.removePrefix("genre|")
    val gridState = rememberLazyGridState()
    // Anderes Genre gewählt: Kachel schließen und oben beginnen
    LaunchedEffect(selectedPath) {
        if (expandedState.key?.startsWith("genre|") == true) expandedState.key = null
        gridState.scrollToItem(0)
    }
    // Kachel ins Bild holen, falls sie unten oder oben abgeschnitten ist
    LaunchedEffect(expandedSlug) {
        val index = items.indexOfFirst { it.cleanSlug == expandedSlug }
        if (index < 0) return@LaunchedEffect
        delay(60)
        val info = gridState.layoutInfo
        val visible = info.visibleItemsInfo.firstOrNull { it.index == index }
        if (visible == null || visible.offset.y < 0 || visible.offset.y + visible.size.height > info.viewportEndOffset) {
            gridState.animateScrollToItem(index)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Spacer(modifier = Modifier.height(12.dp))
        switcher()
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxSize()) {
            // Links: Genres untereinander
            LazyColumn(
                modifier = Modifier
                    .width(240.dp)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(start = 36.dp, end = 12.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(genres, key = { it.first }) { (path, label) ->
                    GenreListItem(
                        label = label.dropWhile { !it.isLetter() }.trim(),
                        selected = path == selectedPath,
                        onClick = { onSelectGenre(path) }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp)
                    .background(Color.White.copy(alpha = 0.06f))
            )

            // Rechts: Titel des gewählten Genres
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when {
                    isLoading -> CatalogLoading(loadingText)
                    items.isEmpty() -> CatalogEmpty(emptyText, onRetry)
                    else -> LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 148.dp),
                        contentPadding = PaddingValues(start = 24.dp, end = 36.dp, top = 4.dp, bottom = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            items,
                            key = { it.cleanSlug },
                            // Die Kachel ist 4 Karten breit (bei schmalem Fenster entsprechend weniger)
                            span = { card -> GridItemSpan(if (card.cleanSlug == expandedSlug) minOf(4, maxLineSpan) else 1) }
                        ) { card ->
                            if (card.cleanSlug == expandedSlug) {
                                TitleInfoPanel(
                                    anime = card,
                                    isBookmarked = card.cleanSlug in watchlistSlugs,
                                    onOpenDetail = { onOpenAnime(card) },
                                    onToggleWatchlist = { LocalStorage.toggleWatchlist(card) },
                                    onClose = { expandedState.key = null },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(TitleTileHeight)
                                )
                            } else {
                                TvAnimeCard(
                                    anime = card,
                                    isBookmarked = card.cleanSlug in watchlistSlugs,
                                    onClick = { expandedState.key = "genre|${card.cleanSlug}" }
                                )
                            }
                        }
                        gridFooter()
                    }
                }
            }
        }
    }
}

/** Umschalter "Übersicht & Highlights" / "Genre" (unter dem Titelbild bzw. oben auf der Genre-Seite). */
@Composable
private fun CatalogModeSwitcher(isOverview: Boolean, onOverview: () -> Unit, onGenre: () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 36.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NavTextTab(label = "Übersicht & Highlights", selected = isOverview, onClick = onOverview)
        NavTextTab(label = "Genre", selected = !isOverview, onClick = onGenre)
    }
}

/** Ein Eintrag in der Genre-Liste links; der gewählte mit heller Fläche und cyanfarbenem Strich. */
@Composable
private fun GenreListItem(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                when {
                    selected -> Color.White.copy(alpha = 0.12f)
                    hovered || focused -> Color.White.copy(alpha = 0.06f)
                    else -> Color.Transparent
                }
            )
            .border(2.dp, if (focused) FocusBorder else Color.Transparent, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) AccentCyan else Color.Transparent)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            color = if (selected || hovered || focused) TextPrimary else TextSecondary,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CatalogLoading(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = AccentCyan)
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = text, color = TextSecondary, fontSize = 14.sp)
        }
    }
}

@Composable
private fun CatalogEmpty(text: String, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = text, color = TextSecondary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(14.dp))
            TvFocusableButton(text = "Erneut versuchen", isPrimary = true, onClick = onRetry)
        }
    }
}

// =========================================================================
// TAB: SUCHE (inkl. On-Screen Schnell-Tastatur + System-Tastatur + Live-AJAX)
// =========================================================================

@Composable
private fun SearchTabContent(
    uiState: HomeUiState,
    watchlist: List<AnimeCard>,
    animeSections: List<CatalogSection>,
    onOpenAnime: (AnimeCard) -> Unit
) {
    val query = uiState.searchQuery
    val results = uiState.searchResults
    val searchScope = uiState.searchScope
    var isSearching by remember { mutableStateOf(false) }
    // Ausfall statt "keine Treffer": Dann ist nicht sicher, dass es den Titel nicht gibt
    var searchError by remember { mutableStateOf<String?>(null) }
    var searchRetry by remember { mutableStateOf(0) }
    val watchlistSlugs = remember(watchlist) { watchlist.map { it.cleanSlug }.toSet() }
    val stoAnimeSlugs by StoAnimeFilter.slugs.collectAsState()

    // ---------- Vorschläge bei leerer Suche: zufällige Titel des Reiters ----------
    var suggestionMovies by remember { mutableStateOf(searchSuggestionMovies) }
    var suggestionSeries by remember { mutableStateOf(searchSuggestionSeries) }
    LaunchedEffect(Unit) {
        coroutineScope {
            if (suggestionMovies.isEmpty()) launch {
                val loaded = uiState.startTopMovies.ifEmpty {
                    catchingUnlessCancelled { FilmpalastScraper.fetchCategory("/movies/top") }.getOrDefault(emptyList())
                } + uiState.moviesOverviewSections.flatMap { it.items }
                suggestionMovies = loaded.distinctBy { it.cleanSlug }
                searchSuggestionMovies = suggestionMovies
            }
            if (suggestionSeries.isEmpty()) launch {
                val loaded = uiState.startPopularSeries.ifEmpty {
                    catchingUnlessCancelled { SerienStreamScraper.fetchCategory("/beliebte-serien") }.getOrDefault(emptyList())
                } + uiState.seriesOverviewSections.flatMap { it.items }
                suggestionSeries = loaded.distinctBy { it.cleanSlug }
                searchSuggestionSeries = suggestionSeries
            }
        }
    }
    val suggestionAnime = remember(animeSections) { animeSections.flatMap { it.items }.distinctBy { it.cleanSlug } }
    val suggestions = remember(searchScope, suggestionMovies, suggestionSeries, suggestionAnime, stoAnimeSlugs) {
        val movies = suggestionMovies.shuffled()
        val series = suggestionSeries.withoutStoAnime(stoAnimeSlugs).shuffled()
        val anime = suggestionAnime.shuffled()
        when (searchScope) {
            SearchScope.MOVIES -> movies.take(36)
            SearchScope.SERIES -> series.take(36)
            SearchScope.ANIMES -> anime.take(36)
            // Abwechselnd Film, Serie, Anime
            SearchScope.ALL -> (0 until 12).flatMap { i -> listOfNotNull(movies.getOrNull(i), series.getOrNull(i), anime.getOrNull(i)) }
        }.filter { it.coverUrl.isNotBlank() }
    }

    LaunchedEffect(query, searchScope, searchRetry) {
        val trimmed = query.trim()
        searchError = null
        if (trimmed.length < 2) {
            uiState.searchResults = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(300)

        // Seiten können nur "Titel enthält" – darum mit Teilbegriffen abfragen und danach selbst
        // nach Wortanfängen filtern (TitleSearch): "sp" → "Marvel's Spider-Man", "spiderman" → "Spider-Man"
        suspend fun siteSearch(search: suspend (String) -> List<AnimeCard>): List<AnimeCard> = coroutineScope {
            TitleSearch.siteQueries(trimmed)
                .map { q -> async { catchingUnlessCancelled { search(q) } } }
                .awaitAll()
                .orThrowIfNothingLoaded()
                .flatten()
        }
        suspend fun animes() = AniWorldScraper.searchCatalog(trimmed)
        suspend fun movies() = TitleSearch.filterAndRank(
            siteSearch { FilmpalastScraper.searchMovies(it) }.filterNot { it.title.contains("*ENGLISH*", ignoreCase = true) || SingleEpisodeTitle.containsMatchIn(it.title) },
            trimmed
        )
        suspend fun series() = SerienStreamScraper.searchSeries(trimmed).withoutStoAnime(stoAnimeSlugs)

        val found = catchingUnlessCancelled {
            coroutineScope {
                when (searchScope) {
                    SearchScope.ANIMES -> animes()
                    SearchScope.SERIES -> series()
                    SearchScope.MOVIES -> movies()
                    SearchScope.ALL -> {
                        val a = async { catchingUnlessCancelled { animes() } }
                        val sr = async { catchingUnlessCancelled { series() } }
                        val m = async { catchingUnlessCancelled { movies() } }
                        val bySource = listOf(m.await(), sr.await(), a.await()).orThrowIfNothingLoaded()
                        TitleSearch.filterAndRank(bySource.flatten(), trimmed)
                    }
                }
            }
        }
        searchError = found.exceptionOrNull()?.let(::loadErrorMessage)
        val combined = found.getOrDefault(emptyList())
        uiState.searchResults = combined.distinctBy { it.cleanSlug }.take(60)
        isSearching = false

        // S.to-Treffer haben keine Cover (sie kommen aus der A–Z-Liste): für die ersten nachladen
        val missing = uiState.searchResults.filter { it.coverUrl.isBlank() }.take(24)
        if (missing.isNotEmpty()) {
            val slots = Semaphore(6)
            coroutineScope {
                missing.forEach { card ->
                    launch {
                        val cover = searchCoverCache[card.cleanSlug] ?: slots.withPermit {
                            loadHeroDetail(card.cleanSlug)?.coverUrl.orEmpty()
                        }.also { if (it.isNotBlank()) searchCoverCache[card.cleanSlug] = it }
                        if (cover.isNotBlank() && uiState.searchQuery.trim() == trimmed) {
                            uiState.searchResults = uiState.searchResults.map {
                                if (it.cleanSlug == card.cleanSlug) it.copy(coverUrl = cover) else it
                            }
                        }
                    }
                }
            }
        }
    }

    fun triggerSearch(newQuery: String) {
        uiState.searchQuery = newQuery
    }

    val placeholderText = when (searchScope) {
        SearchScope.ANIMES -> "Anime suchen..."
        SearchScope.SERIES -> "Serien suchen..."
        SearchScope.MOVIES -> "Filme suchen..."
        SearchScope.ALL -> "Alles durchsuchen..."
    }


    val keyboardController = LocalSoftwareKeyboardController.current
    val textFieldFocusRequester = remember { FocusRequester() }
    val boxFocusRequester = remember { FocusRequester() }
    var isEditing by remember { mutableStateOf(false) }
    var isBoxFocused by remember { mutableStateOf(false) }
    // Text samt Cursor des Eingabefelds. Das Feld wird bei jedem Einstieg neu angelegt und hätte den Cursor
    // sonst am Textanfang, sodass Weitertippen vor dem alten Text landete
    var fieldValue by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    var textFieldHadFocus by remember { mutableStateOf(false) }

    fun startEditing() {
        if (isEditing) return
        fieldValue = TextFieldValue(query, TextRange(query.length))
        textFieldHadFocus = false
        isEditing = true
    }

    fun stopEditing(keepFocusOnBox: Boolean) {
        if (!isEditing) return
        isEditing = false
        keyboardController?.hide()
        // Den Fokus aufs Suchfeld holen, solange das Textfeld noch da ist: Verschwindet es mit Fokus, bleibt im
        // Fokusbaum ein "ActiveParent ohne Kind" zurück, und das nächste OK auf dem Suchfeld ließ die App abstürzen
        if (keepFocusOnBox) runCatching { boxFocusRequester.requestFocus() }
    }

    BackHandler(enabled = isEditing) {
        stopEditing(keepFocusOnBox = true)
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            delay(50L)
            runCatching { textFieldFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp)
    ) {
        // Kopf: Suchfeld (nicht über die ganze Breite), darunter die Filter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Suchfeld
            Box(
                modifier = Modifier
                    .width(560.dp)
                    .height(46.dp)
                    .focusRequester(boxFocusRequester)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgSurface)
                    .border(
                        width = if (isBoxFocused || isEditing) 2.dp else 1.dp,
                        color = if (isBoxFocused || isEditing) FocusBorder else Color.White.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .onFocusChanged { isBoxFocused = it.isFocused }
                    // Nur clickable als Fokusziel: Ein zusätzliches focusable(!isEditing) wäre beim Beenden des
                    // Tippens noch abgeschaltet, und der Fokus käme nicht aufs Suchfeld zurück
                    .clickable { startEditing() }
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                        ) {
                            startEditing()
                            true
                        } else false
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (!isEditing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Text("🔍", fontSize = 13.sp)
                            Text(
                                text = if (query.isEmpty()) placeholderText else query,
                                color = if (query.isEmpty()) TextMuted else TextPrimary,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isBoxFocused) AccentCyan.copy(alpha = 0.2f) else BgElevated)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Klicken zum Tippen",
                                color = if (isBoxFocused) AccentCyan else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    BasicTextField(
                        // Wurde die Suche von außen geändert (z. B. Vorschlag gewählt), gilt der neue Text
                        value = if (fieldValue.text == query) fieldValue else TextFieldValue(query, TextRange(query.length)),
                        onValueChange = {
                            fieldValue = it
                            triggerSearch(it.text)
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(AccentCyan),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { stopEditing(keepFocusOnBox = true) }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(textFieldFocusRequester)
                            .onFocusChanged { state ->
                                // Verlässt der Fokus das Feld (z. B. per Pfeiltaste), ist das Tippen beendet;
                                // beim nächsten OK beginnt es sauber neu statt in einem halb offenen Zustand
                                if (state.isFocused) {
                                    textFieldHadFocus = true
                                } else if (textFieldHadFocus) {
                                    stopEditing(keepFocusOnBox = false)
                                }
                            }
                    )
                }
            }

            if (query.isNotEmpty()) {
                TvFocusableButton(
                    text = "✕ Löschen",
                    onClick = {
                        stopEditing(keepFocusOnBox = false)
                        triggerSearch("")
                        // Der Knopf verschwindet mit dem Text, also den Fokus aufs Suchfeld setzen
                        runCatching { boxFocusRequester.requestFocus() }
                    }
                )
            }

        }

        // Filter unter dem Suchfeld: Filme · Serien · Anime · Alle
        Row(
            modifier = Modifier.padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                SearchScope.MOVIES to "Filme",
                SearchScope.SERIES to "Serien",
                SearchScope.ANIMES to "Anime",
                SearchScope.ALL to "Alle"
            ).forEach { (scopeOption, label) ->
                NavTextTab(
                    label = label,
                    selected = searchScope == scopeOption,
                    onClick = { uiState.searchScope = scopeOption }
                )
            }
        }

        // Ergebnisbereich: Voller Platz für die Cover-Karten
        if (isSearching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentCyan)
            }
        } else if (query.trim().length >= 2 && searchError != null) {
            CatalogEmpty(text = searchError.orEmpty(), onRetry = { searchRetry++ })
        } else if (query.trim().length >= 2 && results.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Keine Treffer für „$query“ in ${searchScope.label} gefunden.",
                    color = TextSecondary,
                    fontSize = 16.sp
                )
            }
        } else if (query.trim().length < 2) {
            // Leere Suche: zufällige Titel des Reiters zum Stöbern
            ExpandableTitleGrid(
                items = suggestions,
                header = when (searchScope) {
                    SearchScope.MOVIES -> "Filme entdecken"
                    SearchScope.SERIES -> "Serien entdecken"
                    SearchScope.ANIMES -> "Anime entdecken"
                    SearchScope.ALL -> "Entdecken"
                },
                keyPrefix = "suggest-${searchScope.name}",
                watchlistSlugs = watchlistSlugs,
                onOpenAnime = onOpenAnime
            )
        } else {
            ExpandableTitleGrid(
                items = results,
                header = "${results.size} Treffer für „${query.trim()}“",
                keyPrefix = "search",
                watchlistSlugs = watchlistSlugs,
                onOpenAnime = onOpenAnime
            )
        }
    }
}

/** Filmpalast führt auch einzelne Serienfolgen als "Film" ("Spider-Noir S01E08") – in der Filmsuche weglassen. */
private val SingleEpisodeTitle = Regex("""\bS\d{1,2}E\d{1,3}\b""", RegexOption.IGNORE_CASE)

/** Vorschläge der Suche pro App-Start merken (Reiterwechsel lädt nicht neu). */
private var searchSuggestionMovies: List<AnimeCard> = emptyList()
private var searchSuggestionSeries: List<AnimeCard> = emptyList()
private val searchCoverCache = java.util.concurrent.ConcurrentHashMap<String, String>()

/**
 * Raster mit Überschrift; ein Klick auf einen Titel macht ihn (wie in den Reihen) zur Info-Kachel,
 * vier Karten breit, die übrigen rücken nach.
 */
@Composable
private fun ExpandableTitleGrid(
    items: List<AnimeCard>,
    header: String,
    keyPrefix: String,
    watchlistSlugs: Set<String>,
    onOpenAnime: (AnimeCard) -> Unit
) {
    val expandedState = LocalExpandedTitle.current
    val expandedSlug = expandedState.key?.takeIf { it.startsWith("$keyPrefix|") }?.removePrefix("$keyPrefix|")
    val gridState = rememberLazyGridState()
    LaunchedEffect(keyPrefix, items.firstOrNull()?.cleanSlug) {
        if (expandedState.key?.startsWith("$keyPrefix|") == true && items.none { it.cleanSlug == expandedSlug }) {
            expandedState.key = null
        }
    }
    LaunchedEffect(expandedSlug) {
        val index = items.indexOfFirst { it.cleanSlug == expandedSlug }
        if (index < 0) return@LaunchedEffect
        delay(60)
        val info = gridState.layoutInfo
        val visible = info.visibleItemsInfo.firstOrNull { it.index == index + 1 }
        if (visible == null || visible.offset.y < 0 || visible.offset.y + visible.size.height > info.viewportEndOffset) {
            gridState.animateScrollToItem(index + 1)
        }
    }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 148.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Text(text = header, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        items(
            items,
            key = { it.cleanSlug },
            span = { card -> GridItemSpan(if (card.cleanSlug == expandedSlug) minOf(4, maxLineSpan) else 1) }
        ) { card ->
            if (card.cleanSlug == expandedSlug) {
                TitleInfoPanel(
                    anime = card,
                    isBookmarked = card.cleanSlug in watchlistSlugs,
                    onOpenDetail = { onOpenAnime(card) },
                    onToggleWatchlist = { LocalStorage.toggleWatchlist(card) },
                    onClose = { expandedState.key = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TitleTileHeight)
                )
            } else {
                TvAnimeCard(
                    anime = card,
                    isBookmarked = card.cleanSlug in watchlistSlugs,
                    onClick = { expandedState.key = "$keyPrefix|${card.cleanSlug}" }
                )
            }
        }
    }
}

// =========================================================================
// TAB 3: GENRES & KATEGORIEN
// =========================================================================

@Composable
private fun GenresTabContent(
    uiState: HomeUiState,
    watchlist: List<AnimeCard>,
    onOpenAnime: (AnimeCard) -> Unit
) {
    val selectedGenreKey = uiState.selectedGenreKey
    val items = uiState.genreItems
    var isLoading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val watchlistSlugs = remember(watchlist) { watchlist.map { it.cleanSlug }.toSet() }

    LaunchedEffect(selectedGenreKey) {
        isLoading = true
        val loaded = catchingUnlessCancelled { AniWorldScraper.fetchCategoryOrGenre(selectedGenreKey) }
        loadError = loaded.exceptionOrNull()?.let(::loadErrorMessage)
        uiState.genreItems = loaded.getOrDefault(emptyList())
        isLoading = false
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Linke Seitenleiste: Genre-Auswahl
        LazyColumn(
            modifier = Modifier.width(230.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            items(AniWorldScraper.GENRE_CATEGORIES, key = { it.first }) { (key, title) ->
                TvFocusableButton(
                    text = title,
                    isSelected = selectedGenreKey == key,
                    onClick = { uiState.selectedGenreKey = key },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Rechtes Poster-Raster
        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentCyan)
                }
            } else if (items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = loadError ?: "Keine Einträge in dieser Kategorie gefunden.",
                        color = TextSecondary,
                        fontSize = 15.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    contentPadding = PaddingValues(bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items, key = { it.cleanSlug }) { anime ->
                        TvAnimeCard(
                            anime = anime,
                            isBookmarked = anime.cleanSlug in watchlistSlugs,
                            onClick = { onOpenAnime(anime) }
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// TAB 4: MERKLISTE & VERLAUF
// =========================================================================

@Composable
private fun WatchlistTabContent(
    watchlist: List<AnimeCard>,
    continueWatching: List<WatchProgressEntry>,
    onOpenAnime: (AnimeCard) -> Unit,
    onResumeWatch: (WatchProgressEntry) -> Unit
) {
    val watchlistSlugs = remember(watchlist) { watchlist.map { it.cleanSlug }.toSet() }
    val letterboxdUsers by LetterboxdUsers.users.collectAsState()
    // Empfehlungsliste bei jedem Öffnen des Reiters frisch laden (sie ändert sich, wenn Ilkem etwas hinzufügt)
    val featuredListVersion by LetterboxdAccount.listVersion.collectAsState()
    val featuredVersion = remember(featuredListVersion) {
        letterboxdFilmsCache.keys.removeIf { it.startsWith("list:${FeaturedLetterboxdList.PATH}#") }
        featuredListVersion
    }

    // Beliebte Letterboxd-Listen (einmal pro App-Start laden)
    var popularLists by remember { mutableStateOf(letterboxdPopularListsCache) }
    var popularError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (popularLists != null) return@LaunchedEffect
        // Eine mehr laden, falls die eigene Empfehlungsliste darunter ist (sie steht ohnehin oben)
        catchingUnlessCancelled { LetterboxdLists.popularLists(limit = 5).filter { it.path != FeaturedLetterboxdList.PATH }.take(4) }
            .onSuccess { popularLists = it; letterboxdPopularListsCache = it }
            .onFailure { popularError = "Letterboxd-Listen nicht erreichbar (${it.message})." }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        if (continueWatching.isNotEmpty()) {
            item(key = "wl_continue") {
                Column {
                    SectionHeader(title = "🕒 Weiterschauen", subtitle = "${continueWatching.size} Titel")
                    ScrollLazyRow(
                        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(continueWatching, key = { it.animeSlug }) { entry ->
                            TvContinueWatchingCard(
                                entry = entry,
                                onClick = { onResumeWatch(entry) },
                                onDetailClick = {
                                    onOpenAnime(AnimeCard(slug = entry.animeSlug, title = entry.animeTitle, coverUrl = entry.coverUrl))
                                }
                            )
                        }
                    }
                }
            }
        }

        item(key = "wl_own") {
            if (watchlist.isNotEmpty()) {
                CatalogRowSection(
                    title = "🔖 Meine Merkliste",
                    items = watchlist,
                    watchlistSlugs = watchlistSlugs,
                    onOpenAnime = onOpenAnime,
                    onFocusAnime = {}
                )
            } else {
                Column {
                    SectionHeader(title = "🔖 Meine Merkliste")
                    Text(
                        text = "Noch leer – füge Titel über „+“ in der Info-Kachel oder „+ Merkliste“ hinzu.",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 36.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // ------------------- Letterboxd -------------------
        item(key = "wl_lb_header") {
            Column(modifier = Modifier.padding(horizontal = 36.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(LetterboxdGreen))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = "Letterboxd-Watchlists", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Gib deinen oder einen anderen Letterboxd-Benutzernamen ein. Angezeigt werden die Filme " +
                        "der Watchlist, die es bei Filmpalast zum Streamen gibt.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                LetterboxdUserInput()
                if (letterboxdUsers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        letterboxdUsers.forEach { user ->
                            NavTextTab(label = "@$user  ✕", selected = false, onClick = { LetterboxdUsers.remove(user) })
                        }
                    }
                }
            }
        }

        letterboxdUsers.forEach { user ->
            item(key = "wl_lb_user_$user") {
                LetterboxdFilmsRow(
                    cacheKey = "user:$user",
                    title = "🎬 Watchlist von @$user",
                    watchlistSlugs = watchlistSlugs,
                    onOpenAnime = onOpenAnime,
                    load = { LetterboxdLists.watchlist(user, maxPages = 3) }
                )
            }
        }

        item(key = "wl_lb_lists_header") {
            Column(modifier = Modifier.padding(horizontal = 36.dp)) {
                Text(text = "Interessante Letterboxd-Listen", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = popularError ?: if (popularLists == null) "Lade beliebte Listen …" else "Beliebte Listen der Letterboxd-Community – nur Filme, die es hier gibt.",
                    color = if (popularError != null) AccentAmber else TextSecondary,
                    fontSize = 13.sp
                )
            }
        }

        // Eigene Empfehlungsliste immer zuerst
        item(key = "wl_lb_featured") {
            LetterboxdFilmsRow(
                // Version + Besuch im Reiter: neu hinzugefügte Filme erscheinen ohne App-Neustart
                cacheKey = "list:${FeaturedLetterboxdList.PATH}#$featuredVersion",
                title = "⭐ ${FeaturedLetterboxdList.NAME}",
                watchlistSlugs = watchlistSlugs,
                onOpenAnime = onOpenAnime,
                load = { LetterboxdLists.listFilms(FeaturedLetterboxdList.PATH, maxPages = 2).take(100) }
            )
        }

        popularLists.orEmpty().forEach { list ->
            item(key = "wl_lb_list_${list.path}") {
                LetterboxdFilmsRow(
                    cacheKey = "list:${list.path}",
                    title = "📋 ${list.name} · von ${list.owner}",
                    watchlistSlugs = watchlistSlugs,
                    onOpenAnime = onOpenAnime,
                    load = { LetterboxdLists.listFilms(list.path, maxPages = 1).take(60) }
                )
            }
        }
    }
}

/** Feste Empfehlungsliste im Watchlist-Reiter (steht vor den beliebten Community-Listen). */
private val FeaturedLetterboxdList = LetterboxdAccount.FeaturedList

/** Beliebte Listen und geladene Letterboxd-Filme pro Sitzung merken (Reiterwechsel lädt nicht neu). */
private var letterboxdPopularListsCache: List<LetterboxdLists.ListInfo>? = null
private val letterboxdFilmsCache = java.util.concurrent.ConcurrentHashMap<String, List<LetterboxdLists.Film>>()

/** Eingabe für einen Letterboxd-Benutzernamen (oder Profil-Link). */
@Composable
private fun LetterboxdUserInput() {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf(false) }
    fun submit() {
        val name = LetterboxdUsers.normalize(text)
        if (name == null) {
            error = "Bitte einen Letterboxd-Benutzernamen eingeben (z. B. dave) oder den Profil-Link."
            return
        }
        LetterboxdUsers.add(name)
        text = ""
        error = null
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .width(420.dp)
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BgSurface)
                .border(if (focused) 2.dp else 1.dp, if (focused) FocusBorder else Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (text.isEmpty()) {
                Text(text = "Letterboxd-Benutzername, z. B. dave", color = TextMuted, fontSize = 14.sp)
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it; error = null },
                singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(AccentCyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp && (event.key == Key.Enter || event.key == Key.NumPadEnter)) {
                            submit(); true
                        } else false
                    }
            )
        }
        TvFocusableButton(text = "+ Hinzufügen", isPrimary = true, onClick = { submit() })
    }
    error?.let {
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = it, color = AccentAmber, fontSize = 13.sp)
    }
}

/**
 * Reihe mit Filmen einer Letterboxd-Liste/-Watchlist. Lädt die Liste, gleicht jeden Film mit
 * Filmpalast ab und zeigt nach und nach die, die sich streamen lassen.
 */
@Composable
private fun LetterboxdFilmsRow(
    cacheKey: String,
    title: String,
    watchlistSlugs: Set<String>,
    onOpenAnime: (AnimeCard) -> Unit,
    load: suspend () -> List<LetterboxdLists.Film>
) {
    var films by remember(cacheKey) { mutableStateOf(letterboxdFilmsCache[cacheKey]) }
    var error by remember(cacheKey) { mutableStateOf<String?>(null) }
    // Abgleich-Ergebnisse in Listen-Reihenfolge (null = noch offen oder nicht vorhanden)
    val matches = remember(cacheKey) { androidx.compose.runtime.mutableStateMapOf<String, AnimeCard?>() }
    var checked by remember(cacheKey) { mutableStateOf(0) }

    LaunchedEffect(cacheKey) {
        val list = films ?: catchingUnlessCancelled { load() }
            .onSuccess { letterboxdFilmsCache[cacheKey] = it }
            .getOrElse {
                error = when (it) {
                    is LetterboxdLists.UserNotFoundException -> "Diesen Letterboxd-Benutzer gibt es nicht."
                    else -> "Letterboxd nicht erreichbar (${it.message})."
                }
                return@LaunchedEffect
            }
        films = list
        coroutineScope {
            list.forEach { film ->
                launch {
                    matches[film.slug] = LetterboxdLists.findOnFilmpalast(film)
                    checked++
                }
            }
        }
    }

    val available = films.orEmpty().mapNotNull { matches[it.slug] }.distinctBy { it.cleanSlug }
    val total = films?.size ?: 0
    val status = when {
        error != null -> error!!
        films == null -> "Lade Liste …"
        total == 0 -> "Die Liste ist leer oder nicht öffentlich."
        checked < total -> "${available.size} von $total bei Filmpalast · prüfe ${total - checked} weitere …"
        else -> "${available.size} von $total bei Filmpalast verfügbar"
    }

    if (available.isNotEmpty()) {
        CatalogRowSection(
            title = title,
            items = available,
            watchlistSlugs = watchlistSlugs,
            onOpenAnime = onOpenAnime,
            onFocusAnime = {},
            subtitle = status
        )
    } else {
        Column {
            SectionHeader(title = title)
            Text(
                text = if (error == null && checked >= total && total > 0) "Keiner dieser Filme ist bei Filmpalast verfügbar." else status,
                color = if (error != null) AccentAmber else TextSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 36.dp, vertical = 8.dp)
            )
        }
    }
}

// =========================================================================
// TAB: EINSTELLUNGEN & MANUELLES UPDATE
// =========================================================================

@Composable
private fun SettingsTabContent(
    preferredLanguage: LanguageOption,
    onCycleLanguage: () -> Unit,
    onUpdateFound: (AppRelease) -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentVersion = remember { UpdateManager.getCurrentVersionName() }
    val currentRepo = remember { UpdateManager.getTargetRepo() }

    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }
    var updateStatusIsSuccess by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 20.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            text = "⚙️ Einstellungen & Updates",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "App-Informationen, Sprache und manuelle Update-Prüfung",
            color = TextSecondary,
            fontSize = 14.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Karte: Letterboxd-Konto
        val lbUser by LetterboxdAccount.username.collectAsState()
        val lbStatus by LetterboxdAccount.status.collectAsState()
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(14.dp))
                .background(BgElevated)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "🎬 Letterboxd", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = lbUser?.let { "Angemeldet als $it" } ?: "Nicht angemeldet",
                        color = if (lbUser != null) AccentCyan else TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = lbStatus ?: if (lbUser != null && LetterboxdAccount.isListOwner) {
                            "Filme, die du auf die Merkliste setzt, kommen auch in „${LetterboxdAccount.FeaturedList.NAME}“."
                        } else {
                            "Die Anmeldung läuft auf der echten Letterboxd-Seite; die App sieht dein Passwort nicht."
                        },
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
                if (lbUser != null) {
                    TvFocusableButton(text = "Abmelden", onClick = { LetterboxdAccount.signOut(scope) })
                } else {
                    TvFocusableButton(
                        text = "Mit Letterboxd anmelden",
                        isPrimary = true,
                        onClick = { LetterboxdAccount.openSignIn(scope) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Karte: Updates
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(14.dp))
                .background(BgElevated)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .padding(20.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "🚀 App-Version & Updates",
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Installierte Version: v$currentVersion",
                            color = AccentCyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "GitHub-Quelle: $currentRepo",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }

                    if (isCheckingUpdate) {
                        CircularProgressIndicator(
                            color = AccentCyan,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp)
                        )
                    } else {
                        TvFocusableButton(
                            text = "🔍 Nach Updates suchen",
                            isPrimary = true,
                            onClick = {
                                isCheckingUpdate = true
                                updateStatusMessage = null
                                scope.launch {
                                    val result = UpdateManager.checkForUpdate(forceCheck = true)
                                    isCheckingUpdate = false
                                    when (result) {
                                        is UpdateCheckResult.Available -> {
                                            updateStatusIsSuccess = true
                                            updateStatusMessage = "Neue Version ${result.release.versionName} gefunden!"
                                            onUpdateFound(result.release)
                                        }
                                        UpdateCheckResult.UpToDate -> {
                                            updateStatusIsSuccess = true
                                            updateStatusMessage = "Du hast bereits die neueste Version (v$currentVersion)! 🎉"
                                        }
                                        is UpdateCheckResult.Failed -> {
                                            updateStatusIsSuccess = false
                                            updateStatusMessage = result.message
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                if (updateStatusMessage != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (updateStatusIsSuccess) AccentCyan.copy(alpha = 0.12f)
                                else Color(0xFFFF5252).copy(alpha = 0.12f)
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = updateStatusMessage ?: "",
                            color = if (updateStatusIsSuccess) AccentCyan else Color(0xFFFF5252),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Karte: Handy-Fernbedienung (Kopplung)
        val pairedCount by CastPairing.pairedCount.collectAsState()
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(14.dp))
                .background(BgElevated)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "📱 Handy-Fernbedienung",
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when (pairedCount) {
                            0 -> "Noch kein Handy gekoppelt"
                            1 -> "1 Handy gekoppelt"
                            else -> "$pairedCount Handys gekoppelt"
                        },
                        color = AccentCyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Zum Koppeln in der Handy-App aufs Cast-Symbol tippen, diesen PC wählen " +
                            "und den Code eingeben, der dann hier erscheint.",
                        color = TextMuted,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                if (pairedCount > 0) {
                    Spacer(modifier = Modifier.width(16.dp))
                    TvFocusableButton(
                        text = "Kopplungen entfernen",
                        onClick = { CastPairing.clearPairedDevices() }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Karte: Geräte- & System-Info
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(14.dp))
                .background(BgElevated)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .padding(20.dp)
        ) {
            Column {
                Text(
                    text = "💻 Geräte-Information",
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "System: ${System.getProperty("os.name")} (${System.getProperty("os.arch")})",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Text(
                    text = "Java: ${System.getProperty("java.runtime.version") ?: System.getProperty("java.version")}",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Text(
                    text = "Fernbedienungs-Dienst: ${if (PcCastManager.isRunning) "Aktiv" else "Aus"} (${PcCastManager.deviceName})",
                    color = AccentCyan,
                    fontSize = 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        // Quellen der Bilder und Bewertungen (TVmaze verlangt die Nennung)
        Text(
            text = "Bilder im Titelbild: TVmaze (Serien, Lizenz CC BY-SA), Kitsu und AniList (Anime), " +
                "Letterboxd (Filme, über Wikidata). Bewertungen: Letterboxd.",
            color = TextMuted,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth(0.92f)
        )
    }
}

