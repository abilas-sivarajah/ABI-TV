package de.aniworld.tv

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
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
import de.aniworld.tv.ui.components.IntroAnimation
import de.aniworld.tv.ui.components.TvPairingOverlay
import de.aniworld.tv.ui.components.TvUpdateOverlay
import de.aniworld.tv.ui.player.PlayerActivity
import de.aniworld.tv.ui.screens.DetailScreen
import de.aniworld.tv.ui.screens.HomeScreen
import de.aniworld.tv.ui.screens.HomeUiState
import de.aniworld.tv.ui.theme.AniWorldTvTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val homeUiState = HomeUiState()
    private var detailStack by mutableStateOf<List<AnimeCard>>(emptyList())
    private var homeSections by mutableStateOf<List<CatalogSection>>(emptyList())
    private var isLoadingHome by mutableStateOf(true)
    private var homeError by mutableStateOf<String?>(null)
    private var resumeJob: Job? = null
    private var availableRelease by mutableStateOf<AppRelease?>(null)
    private var showIntro by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Nur beim echten Start, nicht wenn Android die Activity neu aufbaut
        showIntro = savedInstanceState == null
        loadHomeCatalog()

        // Prüfe im Hintergrund automatisch auf GitHub-Updates (nicht in der Test-Version "ABI TV Dev":
        // deren Kennung passt nicht zur Release-APK, das Update würde nur scheitern)
        if (!packageName.endsWith(".dev")) {
            lifecycleScope.launch {
                val result = UpdateManager.checkForUpdate(this@MainActivity, isTvApp = true)
                if (result is UpdateCheckResult.Available) availableRelease = result.release
            }
        }

        setContent {
            AniWorldTvTheme {
                val activeDetail = detailStack.lastOrNull()

                if (activeDetail == null) {
                    HomeScreen(
                        uiState = homeUiState,
                        sections = homeSections,
                        isLoading = isLoadingHome,
                        errorMessage = homeError,
                        onRetry = { loadHomeCatalog() },
                        onOpenAnime = { card ->
                            detailStack = detailStack + card
                        },
                        onResumeWatch = { entry ->
                            resumeFromProgress(entry)
                        },
                        onPlayLiveChannel = { channel ->
                            val liveIntent = PlayerActivity.liveIntent(
                                context = this@MainActivity,
                                channelName = channel.name,
                                streamUrl = channel.streamUrl,
                                logoUrl = channel.logoUrl,
                                headers = HashMap(channel.headers),
                                // Ordner des Senders: OK im Player öffnet dessen Senderwahl
                                folderId = de.aniworld.tv.data.remote.LiveTvRepository.playFolderId
                            )
                            startActivity(liveIntent)
                        },
                        onUpdateFound = { release ->
                            availableRelease = release
                        },
                        onPlayTitle = { detail, episode, episodeList, lang ->
                            launchPlayer(detail, episode, episodeList, lang)
                        }
                    )
                } else {
                    BackHandler(enabled = true) {
                        detailStack = detailStack.dropLast(1)
                    }
                    key(activeDetail.cleanSlug) {
                        DetailScreen(
                            animeSlug = activeDetail.cleanSlug,
                            initialTitle = activeDetail.title,
                            initialCover = activeDetail.coverUrl,
                            onBack = {
                                detailStack = detailStack.dropLast(1)
                            },
                            onPlayEpisode = { detail, episode, episodeList, lang ->
                                launchPlayer(detail, episode, episodeList, lang)
                            }
                        )
                    }
                }

                // Update-Dialog als Overlay auf dem TV
                availableRelease?.let { release ->
                    TvUpdateOverlay(
                        release = release,
                        onDismiss = { availableRelease = null }
                    )
                }

                // Kopplungscode für die Handy-Fernbedienung
                TvPairingOverlay()

                // Start-Animation; die Startseite lädt dahinter schon
                if (showIntro) {
                    IntroAnimation(onFinished = { showIntro = false })
                }
            }
        }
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

    private fun launchPlayer(
        detail: AnimeDetail,
        episode: EpisodeItem,
        episodeList: List<EpisodeItem>,
        preferredLanguage: LanguageOption
    ) {
        startActivity(
            PlayerActivity.intent(
                context = this,
                animeSlug = detail.slug,
                animeTitle = detail.title,
                coverUrl = detail.coverUrl,
                episode = episode,
                seasonEpisodes = ArrayList(episodeList),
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
            PlayerActivity.intent(
                context = this,
                animeSlug = entry.animeSlug,
                animeTitle = entry.animeTitle,
                coverUrl = entry.coverUrl,
                episode = ep,
                seasonEpisodes = arrayListOf(ep),
                preferredLangKey = entry.preferredLangKey
            )
        )
    }
}
