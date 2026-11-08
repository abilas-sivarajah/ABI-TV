package de.aniworld.tv.youtube

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException

/** Eine Liste, die beim Scrollen weitere Seiten nachlädt. */
class Paged<T>(val items: List<T>, val loadMore: (suspend () -> Paged<T>)?)

data class YtChannelPage(
    val ref: YtChannelRef,
    val banner: String?,
    val description: String?,
    val videos: Paged<YtVideo>,
)

/** Startseiten-Kategorien (YouTube-"Trends" pro Bereich), wie in GX Tube. */
enum class YtKiosk(val id: String, val label: String) {
    MUSIC("trending_music", "Musik"),
    GAMING("trending_gaming", "Gaming"),
    LIVE("live", "Live"),
    MOVIES("trending_movies_and_shows", "Filme & Trailer"),
    PODCASTS("trending_podcasts_episodes", "Podcasts"),
}

/** Alle Abfragen an YouTube – direkt über NewPipe Extractor (wie GX Tube), ohne Werbedaten. */
object YouTubeRepo {
    private const val TAG = "YouTubeRepo"
    private val service: StreamingService get() = ServiceList.YouTube

    @Volatile private var initialized = false

    /** NewPipe mit deutscher Sprache/Region starten (einmalig, beim ersten Öffnen des Reiters). */
    fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            NewPipe.init(NewPipeDownloader.instance, Localization("de", "DE"), ContentCountry("DE"))
            initialized = true
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        ensureInit()
        block()
    }

    private fun <I : InfoItem, T : Any> paged(
        items: List<I>,
        next: Page?,
        map: (I) -> T?,
        fetch: (Page) -> ListExtractor.InfoItemsPage<out I>,
    ): Paged<T> {
        val loader: (suspend () -> Paged<T>)? =
            if (next != null && Page.isValid(next)) {
                suspend {
                    io {
                        val p = fetch(next)
                        paged(p.items, p.nextPage, map, fetch)
                    }
                }
            } else null
        return Paged(items.mapNotNull(map), loader)
    }

    private fun InfoItem.videoOrNull(): YtVideo? =
        (this as? StreamInfoItem)?.toYtVideo()?.takeUnless { it.looksLikeShort }

    // ---------------------------------------------------------------- Video

    suspend fun stream(url: String): StreamInfo = io { StreamInfo.getInfo(service, url) }

    fun relatedOf(info: StreamInfo): List<YtVideo> = info.relatedItems.mapNotNull { it.videoOrNull() }

    // ---------------------------------------------------------------- Startseite

    suspend fun kiosk(kiosk: YtKiosk): Paged<YtVideo> = io {
        val extractor = service.kioskList.getExtractorById(kiosk.id, null)
        extractor.fetchPage()
        val info = KioskInfo.getInfo(extractor)
        val url = info.url
        paged(info.relatedItems, info.nextPage, { it.videoOrNull() }) { page ->
            KioskInfo.getMoreItems(service, url, page)
        }
    }

    // ---------------------------------------------------------------- Suche

    suspend fun search(query: String): Pair<String?, Paged<YtEntry>> = io {
        val handler = service.searchQHFactory.fromQuery(query, listOf("all"), "")
        val info = SearchInfo.getInfo(service, handler)
        val suggestion = info.searchSuggestion?.takeIf { it.isNotBlank() && it != query }
        suggestion to paged(info.relatedItems, info.nextPage, { it.toYtEntry() }) { page ->
            SearchInfo.getMoreItems(service, handler, page)
        }
    }

    suspend fun suggestions(query: String): List<String> = io {
        runCatching { service.suggestionExtractor.suggestionList(query) }.getOrDefault(emptyList())
    }

    // ---------------------------------------------------------------- Kanal

    suspend fun channel(url: String): YtChannelPage = io {
        val info = ChannelInfo.getInfo(service, url)
        val ref = YtChannelRef(
            url = info.url,
            name = info.name.orEmpty(),
            avatar = info.avatars.bestUrl(400),
            subscriberCount = info.subscriberCount,
        )
        val videosTab = info.tabs.firstOrNull { it.contentFilters.contains(ChannelTabs.VIDEOS) }
            ?: info.tabs.firstOrNull { it.contentFilters.contains(ChannelTabs.LIVESTREAMS) }
        val videos = if (videosTab != null) {
            val tab = ChannelTabInfo.getInfo(service, videosTab)
            paged(tab.relatedItems, tab.nextPage, { it.videoOrNull() }) { page ->
                ChannelTabInfo.getMoreItems(service, videosTab, page)
            }
        } else Paged(emptyList(), null)
        YtChannelPage(ref, info.banners.bestUrl(1280), info.description, videos)
    }

    suspend fun channelAvatar(url: String): String? = io {
        ChannelInfo.getInfo(service, url).avatars.bestUrl(400)
    }

    /** Neueste Videos eines Kanals über den RSS-Feed – schnell, ideal für den Abo-Feed. */
    suspend fun feed(channelUrl: String): List<YtVideo> = io {
        FeedInfo.getInfo(service, channelUrl).relatedItems.mapNotNull { it.videoOrNull() }
    }

    /** Neue Videos aller Abos, neueste zuerst (parallel geladen, wie in GX Tube). */
    suspend fun subscriptionFeed(subs: List<YtSubscription>): List<YtVideo> = coroutineScope {
        val semaphore = Semaphore(6)
        subs.map { sub ->
            async {
                semaphore.withPermit {
                    runCatching { feed(sub.url) }
                        .onFailure { Log.w(TAG, "Feed von ${sub.name} fehlgeschlagen: $it") }
                        .getOrNull()
                        ?.map { v ->
                            v.copy(
                                channelName = v.channelName.ifBlank { sub.name },
                                channelUrl = v.channelUrl ?: sub.url,
                                channelAvatar = v.channelAvatar ?: sub.avatar,
                            )
                        }
                }
            }
        }.awaitAll()
            .filterNotNull()
            .flatten()
            .distinctBy { it.id }
            .sortedByDescending { it.uploadedAt ?: 0L }
            .take(400)
    }

    // ---------------------------------------------------------------- Fehlertexte

    fun errorText(t: Throwable): String = when (t) {
        is ReCaptchaException -> "YouTube möchte eine Bestätigung (zu viele Anfragen). Bitte später erneut versuchen."
        is SignInConfirmNotBotException -> "YouTube blockiert gerade anonyme Zugriffe von deinem Netz. Bitte später erneut versuchen."
        is AgeRestrictedContentException -> "Altersbeschränktes Video – ohne Anmeldung nicht abspielbar."
        is GeographicRestrictionException -> "Dieses Video ist in deinem Land nicht verfügbar."
        is YoutubeMusicPremiumContentException -> "Nur mit YouTube Music Premium verfügbar."
        is PaidContentException -> "Dieses Video ist kostenpflichtig oder nur für Kanalmitglieder."
        is PrivateContentException -> "Dieses Video ist privat."
        is ContentNotAvailableException -> "Video nicht verfügbar." + (t.message?.let { "\n$it" } ?: "")
        is IOException -> "Keine Verbindung zu YouTube. Bitte Internet prüfen."
        else -> t.cause?.takeIf { it !== t }?.let { errorText(it) }
            ?: ("Fehler: " + (t.message ?: t.javaClass.simpleName))
    }
}
