package de.aniworld.tv.data.remote

import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.AnimeDetail
import de.aniworld.tv.data.model.CatalogSection
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.HosterLink
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.SeasonLink
import de.aniworld.tv.data.model.SerienStreamRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException

/**
 * Vollständiger Scraper für https://serienstream.to (S.to)
 * Liefert alle bekannten westlichen Serien (Netflix, HBO, Disney+, Prime etc.)
 * auf Deutsch & Englisch mit VOE-, Streamtape- und Vidoza-Hostern.
 */
object SerienStreamScraper {

    const val BASE_URL = "https://serienstream.to"
    const val PREFIX = SerienStreamRef.PREFIX

    private val detailCache = TtlCache<AnimeDetail>()

    // A–Z-Liste für die Suche: nur eine Abfrage gleichzeitig, leere/fehlgeschlagene Ergebnisse nicht dauerhaft merken
    private val atoZMutex = Mutex()
    @Volatile
    private var cachedAtoZSeries: List<AnimeCard>? = null
    @Volatile
    private var atoZFailedAt = 0L
    @Volatile
    private var atoZError: Throwable? = null
    private const val ATOZ_RETRY_DELAY_MS = 10_000L

    val CATEGORIES: List<Pair<String, String>> = listOf(
        "/beliebte-serien" to "🔥 Beliebte Serien",
        "/neu" to "✨ Neue Serien",
        "/genre/action" to "💥 Action",
        "/genre/drama" to "🎭 Drama",
        "/genre/krimi" to "🕵️ Krimi",
        "/genre/science-fiction" to "🚀 Sci-Fi",
        "/genre/comedy" to "😂 Comedy",
        "/genre/fantasy" to "🪄 Fantasy",
        "/genre/thriller" to "🔪 Thriller",
        "/genre/horror" to "👻 Horror",
        "/genre/abenteuer" to "🗺️ Abenteuer",
        "/genre/mystery" to "🔍 Mystery",
        "/genre/animation" to "🎨 Animation",
        "/genre/dokumentation" to "📚 Doku"
    )

    fun isStoSlug(slugOrPath: String): Boolean = SerienStreamRef.matches(slugOrPath)

    fun toCleanSlug(slugOrPath: String): String = SerienStreamRef.bareSlug(slugOrPath)

    suspend fun fetchHomeSections(): List<CatalogSection> = withContext(Dispatchers.IO) {
        val sections = mutableListOf<CatalogSection>()

        // Reihen parallel laden, sonst wartet die Übersicht auf fünf Seitenaufrufe hintereinander
        val (popular, action, scifi, drama, krimi) = listOf(
            "/beliebte-serien", "/genre/action", "/genre/science-fiction", "/genre/drama", "/genre/krimi"
        ).map { path -> async { catchingUnlessCancelled { fetchStoOnlyCategory(path) } } }
            .awaitAll()
            .orThrowIfNothingLoaded()

        if (popular.isNotEmpty()) {
            sections.add(CatalogSection("sto_popular", "🔥 Beliebte Serien (S.to)", popular.take(24)))
        }
        if (action.isNotEmpty()) {
            sections.add(CatalogSection("sto_action", "💥 Action & Spannung", action.take(24)))
        }
        if (scifi.isNotEmpty()) {
            sections.add(CatalogSection("sto_scifi", "🚀 Sci-Fi & Fantasy", scifi.take(24)))
        }
        if (drama.isNotEmpty()) {
            sections.add(CatalogSection("sto_drama", "🎭 Drama & Emotionen", drama.take(24)))
        }
        if (krimi.isNotEmpty()) {
            sections.add(CatalogSection("sto_krimi", "🕵️ Krimi & Thriller", krimi.take(24)))
        }

        sections
    }

    /** Titel einer Kategorie/eines Genres (S.to + KissAsian); unterstützt Seitennummern. */
    suspend fun fetchCategory(categoryPath: String, page: Int = 1): List<AnimeCard> = withContext(Dispatchers.IO) {
        if (categoryPath.startsWith(KissAsianScraper.PREFIX)) {
            val kissPath = mapKissAsianCategoryPath(categoryPath.removePrefix(KissAsianScraper.PREFIX))
            return@withContext KissAsianScraper.fetchCategory(kissPath, page)
        }
        // Der S.to-Anime-Filter fragt "/genre/anime" ab – dort nur S.to laden
        if (categoryPath == "/genre/anime") {
            return@withContext fetchStoOnlyCategory(categoryPath, page)
        }

        val matchingKissPath = mapStoToKissAsianPath(categoryPath)
        if (matchingKissPath == null) {
            return@withContext fetchStoOnlyCategory(categoryPath, page)
        }

        val stoJob = async { catchingUnlessCancelled { fetchStoOnlyCategory(categoryPath, page) } }
        val kissJob = async { catchingUnlessCancelled { KissAsianScraper.fetchCategory(matchingKissPath, page) } }
        val (sto, kiss) = listOf(stoJob.await(), kissJob.await()).orThrowIfNothingLoaded()
        interleaveCards(sto, kiss)
    }

    private suspend fun fetchStoOnlyCategory(categoryPath: String, page: Int = 1): List<AnimeCard> {
        val baseUrl = if (categoryPath.startsWith("http")) categoryPath else "$BASE_URL$categoryPath"
        val fullUrl = if (page > 1) {
            baseUrl + (if ('?' in baseUrl) "&" else "?") + "page=$page"
        } else {
            baseUrl
        }
        val html = try {
            HttpClient.getHtml(fullUrl, "$BASE_URL/", requireSuccess = true).second
        } catch (e: HttpStatusException) {
            // Hinter der letzten Seite kommt nichts mehr; jeder andere Fehler ist ein Ausfall und keine leere Seite
            if (page > 1 && e.code == 404) return emptyList()
            throw e
        }
        return parseSeriesCards(Jsoup.parse(html, BASE_URL))
    }

    private fun mapKissAsianCategoryPath(raw: String): String = when (raw) {
        "/genre/popular" -> "/series/?status=&type=Drama&order=popular"
        "/genre/update" -> "/series/?status=&type=Drama&order=update"
        else -> if (raw.startsWith("/genre/")) {
            val slug = raw.removePrefix("/genre/").trim('/')
            "/genres/$slug/"
        } else {
            raw
        }
    }

    private fun mapStoToKissAsianPath(stoPath: String): String? = when (stoPath) {
        "/beliebte-serien" -> "/series/?status=&type=Drama&order=popular"
        "/neu" -> "/series/?status=&type=Drama&order=update"
        "/genre/action" -> "/genres/action/"
        "/genre/drama" -> "/genres/drama/"
        "/genre/krimi" -> "/genres/crime/"
        "/genre/science-fiction" -> "/genres/sci-fi/"
        "/genre/comedy" -> "/genres/comedy/"
        "/genre/fantasy" -> "/genres/fantasy/"
        "/genre/thriller" -> "/genres/thriller/"
        "/genre/horror" -> "/genres/horror/"
        "/genre/abenteuer" -> "/genres/adventure/"
        "/genre/mystery" -> "/genres/mystery/"
        else -> null
    }

    private fun interleaveCards(primary: List<AnimeCard>, secondary: List<AnimeCard>): List<AnimeCard> {
        if (primary.isEmpty()) return secondary
        if (secondary.isEmpty()) return primary
        val result = ArrayList<AnimeCard>(primary.size + secondary.size)
        val max = maxOf(primary.size, secondary.size)
        for (i in 0 until max) {
            primary.getOrNull(i)?.let { result.add(it) }
            secondary.getOrNull(i)?.let { result.add(it) }
        }
        return result.distinctBy { it.cleanSlug }
    }

    private fun parseSeriesCards(doc: Document): List<AnimeCard> {
        val cards = mutableListOf<AnimeCard>()
        val seen = HashSet<String>()

        // 1. Suche nach Elementen mit Bild und /serie/ Link
        val links = doc.select("a[href^=\"/serie/\"]")
        for (a in links) {
            val href = a.attr("href").trim()
            if (href.isBlank() || href.contains("/staffel-")) continue

            val slug = href.removePrefix("/serie/").substringBefore("/").trim()
            if (slug.isBlank() || !seen.add(slug)) continue

            val img = a.selectFirst("img") ?: a.parent()?.selectFirst("img")
            val rawCover = img?.attr("src")?.takeIf { !it.startsWith("data:") && it.isNotBlank() }
                ?: img?.attr("data-src")?.takeIf { it.isNotBlank() }
                ?: ""

            val title = a.selectFirst("h3")?.text()?.trim()
                ?: img?.attr("alt")?.trim()
                ?: a.text().trim()

            val coverUrl = if (rawCover.isNotBlank()) {
                if (rawCover.startsWith("http")) rawCover else "$BASE_URL$rawCover"
            } else ""

            if (title.isNotBlank()) {
                cards.add(
                    AnimeCard(
                        slug = "$PREFIX$slug",
                        title = title,
                        coverUrl = coverUrl,
                        genreOrSubtitle = "Serie • S.to"
                    )
                )
            }
        }
        return cards
    }

    suspend fun fetchDetail(slugOrPath: String, requestedSeasonPath: String? = null): AnimeDetail =
        withContext(Dispatchers.IO) {
            val cleanSlug = toCleanSlug(slugOrPath)
            val cacheKey = "$cleanSlug:${requestedSeasonPath.orEmpty()}"
            detailCache[cacheKey]?.let { return@withContext it }

            val targetPath = if (!requestedSeasonPath.isNullOrBlank()) {
                if (requestedSeasonPath.startsWith("http")) requestedSeasonPath else "$BASE_URL$requestedSeasonPath"
            } else {
                "$BASE_URL/serie/$cleanSlug/staffel-1"
            }

            val firstPage = try {
                HttpClient.getHtml(targetPath, "$BASE_URL/", requireSuccess = true)
            } catch (e: HttpStatusException) {
                if (e.code != 404 || !requestedSeasonPath.isNullOrBlank()) throw e
                null
            }
            var currentUrl = firstPage?.first ?: targetPath
            var doc = Jsoup.parse(firstPage?.second.orEmpty(), BASE_URL)

            // Falls staffel-1 nicht existiert (z.B. nur Filme / staffel-0), Basis-URL laden
            if (doc.select(".episode-row").isEmpty() && requestedSeasonPath.isNullOrBlank()) {
                val fallback = HttpClient.getHtml("$BASE_URL/serie/$cleanSlug", "$BASE_URL/", requireSuccess = true)
                currentUrl = fallback.first
                doc = Jsoup.parse(fallback.second, BASE_URL)
            }

            // Titel
            val title = doc.selectFirst("h1")?.text()?.trim()
                ?: doc.selectFirst(".series-title")?.text()?.trim()
                ?: cleanSlug.replace("-", " ").replaceFirstChar { it.uppercase() }

            // Beschreibung
            val description = doc.selectFirst(".series-description, [itemprop=\"description\"], p.text-white-50")
                ?.text()?.trim().orEmpty()
                // Beschriftung des Aufklapp-Knopfs der Webseite
                .removeSuffix("Mehr anzeigen").trim()

            // Cover & Backdrop
            val coverImg = doc.selectFirst("img.img-fluid[data-src*=\"/media/images/channel/\"], img[src*=\"/media/images/channel/\"]")
            val rawCover = coverImg?.attr("data-src")?.ifBlank { coverImg.attr("src") }.orEmpty()
            val coverUrl = if (rawCover.isNotBlank()) {
                if (rawCover.startsWith("http")) rawCover else "$BASE_URL$rawCover"
            } else ""

            val backdropImg = doc.selectFirst("img[data-src*=\"/media/images/backdrop/\"], img[src*=\"/media/images/backdrop/\"]")
            val rawBackdrop = backdropImg?.attr("data-src")?.ifBlank { backdropImg.attr("src") }.orEmpty()
            val backdropUrl = if (rawBackdrop.isNotBlank()) {
                if (rawBackdrop.startsWith("http")) rawBackdrop else "$BASE_URL$rawBackdrop"
            } else coverUrl

            // Staffeln (Seasons)
            val seasons = mutableListOf<SeasonLink>()
            val seasonLinks = doc.select("a[href*=\"/serie/$cleanSlug/staffel-\"]")
            val seenSeasons = HashSet<String>()
            for (sl in seasonLinks) {
                val href = sl.attr("href").trim()
                if (href.isBlank() || href.contains("/episode-")) continue
                val seasonPart = href.substringAfterLast("/")
                if (!seenSeasons.add(seasonPart)) continue

                val label = sl.text().trim().ifBlank {
                    if (seasonPart == "staffel-0") "Filme" else seasonPart.removePrefix("staffel-")
                }
                seasons.add(SeasonLink(label = label, path = href))
            }

            // Standard: falls keine Staffeln gefunden, Staffel 1 anlegen
            if (seasons.isEmpty()) {
                seasons.add(SeasonLink(label = "1", path = "/serie/$cleanSlug/staffel-1"))
            }

            // Episoden der ausgewählten Staffel
            val episodes = mutableListOf<EpisodeItem>()
            val episodeRows = doc.select(".episode-row")

            // Staffel aus der geladenen Adresse, damit auch der Ersatzpfad in der richtigen Staffel landet
            val seasonNumber = Regex("""staffel-([0-9]+)""").find(currentUrl)?.groupValues?.getOrNull(1) ?: "1"
            val seasonLabel = if (seasonNumber == "0") "Filme" else seasonNumber

            for (row in episodeRows) {
                val numText = row.selectFirst(".episode-number-cell")?.text()?.trim().orEmpty()
                val number = numText.toIntOrNull() ?: (episodes.size + 1)

                val titleDe = row.selectFirst(".episode-title-ger")?.text()?.trim().orEmpty()
                val titleEn = row.selectFirst(".episode-title-eng")?.text()?.trim().orEmpty()

                val onclick = row.attr("onclick").orEmpty()
                val pathMatch = Regex("""['"](/serie/[^'"]+/episode-[0-9]+)['"]""").find(onclick)
                val epPath = pathMatch?.groupValues?.getOrNull(1)
                    ?: row.selectFirst("a[href*=\"/episode-\"]")?.attr("href")
                    ?: "/serie/$cleanSlug/staffel-$seasonNumber/episode-$number"

                // Generiere eindeutigen Episodenpfad für Hosterauflösung
                val finalPath = "sto_${cleanSlug}_s${seasonLabel}_e${number}_$epPath"

                episodes.add(
                    EpisodeItem(
                        number = number,
                        seasonLabel = seasonLabel,
                        path = finalPath,
                        titleDe = titleDe,
                        titleEn = titleEn,
                        // Welche Sprachen es gibt, steht erst auf der Folgenseite (Hoster-Liste) fest
                        languages = emptyList()
                    )
                )
            }

            // Echte Angaben der Serienseite statt fester Platzhalter (früher immer "16+", "⭐ 8.5", "Serie, S.to")
            val genres = doc.select("a.link-light[href^=\"/genre/\"]")
                .map { it.text().trim() }
                .filter { it.isNotBlank() }
                .distinct()
            val startYear = doc.selectFirst("a[href^=\"/jahr/\"]")?.text()?.trim().orEmpty()
            val fsk = Regex("""\bFSK\s?(\d{1,2})\b""").find(doc.body()?.text().orEmpty())?.groupValues?.get(1)

            val detail = AnimeDetail(
                slug = "$PREFIX$cleanSlug",
                title = title,
                description = description,
                coverUrl = coverUrl,
                backdropUrl = backdropUrl,
                years = startYear,
                ageRating = fsk.orEmpty(),
                rating = "",
                genres = genres,
                seasons = seasons,
                currentSeasonPath = currentUrl.removePrefix(BASE_URL),
                episodes = episodes
            )

            // Leere Ergebnisse (z. B. Schutzseite statt Serie) nicht festhalten
            if (episodes.isNotEmpty()) detailCache[cacheKey] = detail
            detail
        }

    suspend fun fetchEpisodeHosters(episodePath: String): List<HosterLink> = withContext(Dispatchers.IO) {
        val hosters = mutableListOf<HosterLink>()

        // Extrahiere den echten URL-Pfad (/serie/<slug>/staffel-<x>/episode-<y>)
        val realPath = if (episodePath.startsWith("sto_")) {
            val idx = episodePath.indexOf("/serie/")
            if (idx != -1) episodePath.substring(idx) else episodePath.removePrefix("sto_")
        } else {
            episodePath
        }

        val fullUrl = if (realPath.startsWith("http")) realPath else "$BASE_URL$realPath"
        val (_, html) = HttpClient.getHtml(fullUrl, "$BASE_URL/", requireSuccess = true)
        val doc = Jsoup.parse(html, BASE_URL)

        val buttons = doc.select(".link-wrapper button.link-box")
        for (btn in buttons) {
            val playUrl = btn.attr("data-play-url").trim()
            if (playUrl.isBlank()) continue

            val providerName = btn.attr("data-provider-name").trim().ifBlank { "Stream" }
            val langId = btn.attr("data-language-id").toIntOrNull() ?: 1
            val lang = when (langId) {
                1 -> LanguageOption.GER_DUB
                2 -> LanguageOption.ENG_SUB
                3 -> LanguageOption.GER_SUB
                else -> LanguageOption.GER_DUB
            }

            val fullRedirectUrl = if (playUrl.startsWith("http")) playUrl else "$BASE_URL$playUrl"

            hosters.add(
                HosterLink(
                    hosterName = providerName,
                    langKey = lang.langKey,
                    language = lang,
                    redirectPath = fullRedirectUrl
                )
            )
        }

        hosters
    }

    suspend fun searchSeries(query: String): List<AnimeCard> = withContext(Dispatchers.IO) {
        val trimmed = query.trim().lowercase()
        if (trimmed.length < 2) return@withContext emptyList()

        val stoDeferred = async {
            catchingUnlessCancelled { TitleSearch.filterAndRank(loadAtoZSeries(), query).take(40) }
        }
        val kissDeferred = async {
            catchingUnlessCancelled { KissAsianScraper.searchSeries(query) }
        }
        val (stoResults, kissResults) = listOf(stoDeferred.await(), kissDeferred.await()).orThrowIfNothingLoaded()
        val combined = interleaveCards(stoResults, kissResults)
        TitleSearch.filterAndRank(combined, query)
            .ifEmpty { combined }
            .distinctBy { it.cleanSlug }
            .take(50)
    }

    private suspend fun loadAtoZSeries(): List<AnimeCard> = atoZMutex.withLock {
        cachedAtoZSeries?.let { return@withLock it }
        // Nach einem Fehlschlag nicht bei jedem Tastendruck die komplette Liste neu anfragen
        atoZError?.let { if (System.currentTimeMillis() - atoZFailedAt < ATOZ_RETRY_DELAY_MS) throw it }

        val loaded = catchingUnlessCancelled {
            val (_, html) = HttpClient.getHtml("$BASE_URL/serien", "$BASE_URL/", requireSuccess = true)
            val doc = Jsoup.parse(html, BASE_URL)
            val seen = HashSet<String>()
            doc.select("li.series-item").mapNotNull { li ->
                val a = li.selectFirst("a") ?: return@mapNotNull null
                val slug = toCleanSlug(a.attr("href"))
                val title = a.text().trim()
                if (slug.isBlank() || title.isBlank() || !seen.add(slug)) return@mapNotNull null
                AnimeCard(
                    slug = "$PREFIX$slug",
                    title = title,
                    coverUrl = "",
                    genreOrSubtitle = "Serie • S.to"
                )
            }.ifEmpty { throw IOException("Serienliste von S.to ist leer") }
        }.onFailure {
            atoZError = it
            atoZFailedAt = System.currentTimeMillis()
        }
        loaded.getOrThrow().also {
            cachedAtoZSeries = it
            atoZError = null
        }
    }
}
