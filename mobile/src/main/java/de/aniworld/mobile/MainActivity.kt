package de.aniworld.mobile

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import de.aniworld.mobile.cast.MobileCastManager
import de.aniworld.mobile.cast.MobileSyncManager
import de.aniworld.mobile.ui.components.CastBottomSheet
import de.aniworld.mobile.ui.components.IntroAnimation
import de.aniworld.mobile.ui.screens.MobileDetailScreen
import de.aniworld.mobile.ui.screens.MobileHomeScreen
import de.aniworld.mobile.ui.screens.MobileHomeState
import de.aniworld.mobile.ui.theme.AniWorldMobileTheme
import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.AnimeDetail
import de.aniworld.tv.data.model.CatalogSection
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.data.remote.AniWorldScraper
import de.aniworld.tv.data.remote.TitlePreview
import de.aniworld.tv.data.remote.catchingUnlessCancelled
import de.aniworld.tv.data.remote.loadErrorMessage
import de.aniworld.tv.data.update.AppRelease
import de.aniworld.tv.data.update.UpdateCheckResult
import de.aniworld.tv.data.update.UpdateManager
import de.aniworld.mobile.ui.components.MobileUpdateDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var homeSections by mutableStateOf<List<CatalogSection>>(emptyList())
    private var isLoadingHome by mutableStateOf(true)
    private var homeError by mutableStateOf<String?>(null)
    private var resumeJob: Job? = null

    // Überlebt das Öffnen einer Detailseite (Tab, Kategorie, Suche bleiben erhalten)
    private val homeState = MobileHomeState()

    private var detailStack by mutableStateOf<List<AnimeCard>>(emptyList())
    private var showCastSheet by mutableStateOf(false)
    private var availableRelease by mutableStateOf<AppRelease?>(null)
    private var showIntro by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Die App ist immer dunkel: helle Symbole in der Statusleiste, auch wenn das Handy im hellen Modus läuft
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        // Nur beim echten Start, nicht wenn Android die Activity neu aufbaut
        showIntro = savedInstanceState == null
        MobileCastManager.init(this)
        MobileSyncManager.init(this)
        loadHomeCatalog()

        // Prüfe im Hintergrund automatisch auf GitHub-Updates
        lifecycleScope.launch {
            val result = UpdateManager.checkForUpdate(this@MainActivity, isTvApp = false)
            if (result is UpdateCheckResult.Available) availableRelease = result.release
        }

        setContent {
            AniWorldMobileTheme {
                val activeDetail = detailStack.lastOrNull()

                Box(modifier = Modifier.fillMaxSize()) {
                    if (activeDetail == null) {
                        MobileHomeScreen(
                            sections = homeSections,
                            isLoading = isLoadingHome,
                            errorMessage = homeError,
                            onRetry = { loadHomeCatalog() },
                            onOpenAnime = { card -> detailStack = detailStack + card },
                            onOpenCastSheet = {
                                MobileCastManager.startDiscovery(this@MainActivity)
                                showCastSheet = true
                            },
                            onResumeWatch = { entry -> resumeFromProgress(entry) },
                            onPlayLiveChannel = { channel ->
                                startActivity(
                                    MobilePlayerActivity.liveIntent(
                                        context = this@MainActivity,
                                        channelName = channel.name,
                                        streamUrl = channel.streamUrl,
                                        logoUrl = channel.logoUrl,
                                        headers = HashMap(channel.headers),
                                        // Ordner des Senders: Im Player lässt sich darin umschalten
                                        folderId = de.aniworld.tv.data.remote.LiveTvRepository.playFolderId
                                    )
                                )
                            },
                            onUpdateFound = { release -> availableRelease = release },
                            onPlayTitle = { detail, episode, lang -> launchPhonePlayer(detail, episode, lang) },
                            state = homeState
                        )
                    } else {
                        BackHandler(enabled = true) {
                            detailStack = detailStack.dropLast(1)
                        }
                        key(activeDetail.cleanSlug) {
                            MobileDetailScreen(
                                animeSlug = activeDetail.cleanSlug,
                                initialTitle = activeDetail.title,
                                initialCover = activeDetail.coverUrl,
                                onBack = { detailStack = detailStack.dropLast(1) },
                                onOpenCastSheet = {
                                    MobileCastManager.startDiscovery(this@MainActivity)
                                    showCastSheet = true
                                },
                                onPlayOnPhone = { detail, episode, lang ->
                                    launchPhonePlayer(detail, episode, lang)
                                }
                            )
                        }
                    }

                    if (showCastSheet) {
                        CastBottomSheet(onDismiss = { showCastSheet = false })
                    }

                    // Mobile Update Dialog
                    availableRelease?.let { release ->
                        MobileUpdateDialog(
                            release = release,
                            onDismiss = { availableRelease = null }
                        )
                    }

                    // Start-Animation; die Startseite lädt dahinter schon
                    if (showIntro) {
                        IntroAnimation(onFinished = { showIntro = false })
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Beim Öffnen und nach dem Player: Verlauf und Merkliste mit dem Sync-Gerät abgleichen
        MobileSyncManager.onAppVisible()
    }

    override fun onStop() {
        MobileSyncManager.onAppHidden()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Nach "Unbekannte Apps installieren" erlaubt: Update-Installation fortsetzen
        UpdateManager.resumePendingInstall(this)
    }

    private fun loadHomeCatalog() {
        isLoadingHome = true
        homeError = null
        lifecycleScope.launch {
            catchingUnlessCancelled {
                AniWorldScraper.fetchHomeCatalog()
            }.onSuccess { sections ->
                homeSections = sections
                isLoadingHome = false
            }.onFailure { err ->
                homeError = loadErrorMessage(err)
                isLoadingHome = false
            }
        }
    }

    private fun launchPhonePlayer(
        detail: AnimeDetail,
        episode: EpisodeItem,
        preferredLanguage: LanguageOption
    ) {
        startActivity(
            MobilePlayerActivity.intent(
                context = this,
                animeSlug = detail.slug,
                animeTitle = detail.title,
                coverUrl = detail.coverUrl,
                episode = episode,
                preferredLangKey = preferredLanguage.langKey
            )
        )
    }

    /**
     * "Weiterschauen": Ist die gespeicherte Folge zu Ende geschaut, startet die nächste. Gibt es keine mehr,
     * öffnet sich die Detailseite.
     */
    private fun resumeFromProgress(entry: WatchProgressEntry) {
        if (!entry.isFinished) {
            playEntry(entry)
            return
        }
        if (resumeJob?.isActive == true) return
        val openDetails = detailStack
        resumeJob = lifecycleScope.launch {
            val target = TitlePreview.continueEntry(entry)
            // Inzwischen die App verlassen oder einen anderen Titel geöffnet: nichts mehr starten
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || detailStack != openDetails) return@launch
            if (target.completed) {
                LocalStorage.markCompleted(entry)
                Toast.makeText(this@MainActivity, "Noch keine weitere Folge verfügbar", Toast.LENGTH_SHORT).show()
                detailStack = detailStack + AnimeCard(slug = entry.animeSlug, title = entry.animeTitle, coverUrl = entry.coverUrl)
            } else {
                playEntry(target)
            }
        }
    }

    private fun playEntry(entry: WatchProgressEntry) {
        val ep = EpisodeItem(
            number = entry.episodeNumber,
            seasonLabel = entry.seasonLabel,
            path = entry.episodePath,
            titleDe = entry.episodeTitle,
            titleEn = "",
            languages = listOfNotNull(LanguageOption.fromKey(entry.preferredLangKey))
        )
        startActivity(
            MobilePlayerActivity.intent(
                context = this,
                animeSlug = entry.animeSlug,
                animeTitle = entry.animeTitle,
                coverUrl = entry.coverUrl,
                episode = ep,
                preferredLangKey = entry.preferredLangKey
            )
        )
    }
}
