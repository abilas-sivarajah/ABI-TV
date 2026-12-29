package de.aniworld.tv.data.remote

import de.aniworld.tv.data.model.AniWorldPaths
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.AnimeDetail
import de.aniworld.tv.data.model.CatalogSection
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.HosterLink
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.SeasonLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

object AniWorldScraper {

    private val detailCache = TtlCache<AnimeDetail>()
    private val coverCache = ConcurrentHashMap<String, String>()

    val GENRE_CATEGORIES: List<Pair<String, String>> = listOf(
        "beliebt" to "🔥 Beliebte Animes",
        "neu" to "✨ Neue Animes",
        "action" to "⚔️ Action",
        "abenteuer" to "🗺️ Abenteuer",
        "fantasy" to "🪄 Fantasy",
        "romanze" to "❤️ Romanze",
        "komodie" to "😂 Komödie",
        "drama" to "🎭 Drama",
        "mystery" to "🕵️ Mystery",
        "scifi" to "🚀 Sci-Fi",
        "isekai" to "🌌 Isekai / Andere Welt",
        "fighting-shounen" to "🥊 Fighting-Shounen",
        "thriller" to "🔪 Thriller",
        "horror" to "👻 Horror",
        "sport" to "⚽ Sport"
    )

    /** Startseite kurz merken: "Neu" liest dasselbe Regal und soll die Seite nicht ein zweites Mal laden. */
    @Volatile
    private var homeHtmlCache: Pair<Long, String>? = null
    private const val HOME_CACHE_MS = 2 * 60_000L

    private fun fetchHomeHtml(allowCached: Boolean): String {
        if (allowCached) {
            homeHtmlCache?.let { (at, html) ->
                if (System.currentTimeMillis() - at < HOME_CACHE_MS) return html
            }
        }
        val (_, html) = HttpClient.getHtml(HttpClient.BASE_URL, requireSuccess = true)
        homeHtmlCache = System.currentTimeMillis() to html
        return html
    }

    suspend fun fetchHomeCatalog(): List<CatalogSection> = withContext(Dispatchers.IO) {
        val html = fetchHomeHtml(allowCached = false)
        val doc = Jsoup.parse(html, HttpClient.BASE_URL)
        val sections = parseHomeSections(doc)

        // Falls auf der Startseite etwas leer war, Beliebte Animes nachladen
        if (sections.isEmpty()) {
            val popular = fetchCategoryOrGenre("beliebt")
            if (popular.isNotEmpty()) {
                sections.add(CatalogSection("popular", "🔥 Beliebte Animes", popular))
            }
        }

        sections
    }

    internal fun parseHomeSections(doc: Document): MutableList<CatalogSection> {
        val sections = mutableListOf<CatalogSection>()

        // 1. Neues AniWorld-v2-Layout: horizontale Regale (ul.v2-shelf__track[aria-label])
        val shelves = doc.select("ul.v2-shelf__track[aria-label]")
        if (shelves.isNotEmpty()) {
            val skipLabels = setOf("Angesagt – Heute", "Angesagt – Woche")
            shelves.forEachIndexed { idx, shelf ->
                val rawLabel = shelf.attr("aria-label").trim()
                if (rawLabel in skipLabels) return@forEachIndexed
                val cards = parseCoverListItems(shelf)
                if (cards.isEmpty()) return@forEachIndexed
                val title = when (rawLabel) {
                    "Angesagt – Aktuell" -> "🔥 Angesagt"
                    "Neu auf AniWorld" -> "✨ Neu auf AniWorld"
                    "Angesagt – Monat" -> "🏆 Beliebt diesen Monat"
                    "Entdecken" -> "🧭 Entdecken"
                    else -> rawLabel.ifBlank { "Animes" }
                }
                sections.add(
                    CatalogSection(
                        id = "home_shelf_$idx",
                        title = title,
                        items = cards
                    )
                )
            }
        }

        // 2. Fallback für älteres Layout (.carousel & .seriesListContainer)
        if (sections.isEmpty()) {
            doc.select(".carousel").forEachIndexed { idx, carousel ->
                val heading = carousel.selectFirst("h2")?.text()?.trim().orEmpty()
                val cards = parseCoverListItems(carousel)
                if (heading.isNotBlank() && cards.isNotEmpty()) {
                    sections.add(
                        CatalogSection(
                            id = "home_carousel_$idx",
                            title = heading,
                            items = cards
                        )
                    )
                }
            }

            val watchingNow = doc.select(".seriesListContainer").lastOrNull()?.let { container ->
                parseCoverListItems(container)
            }.orEmpty()
            if (watchingNow.isNotEmpty()) {
                sections.add(
                    CatalogSection(
                        id = "home_watching_now",
                        title = "👀 Das sehen andere Nutzer gerade",
                        items = watchingNow
                    )
                )
            }
        }

        return sections
    }

    /** Titel einer Liste/eines Genres; Genres blättert AniWorld v2 mit "?page=2", "?page=3" … (30 je Seite). */
    suspend fun fetchCategoryOrGenre(categoryKey: String, page: Int = 1): List<AnimeCard> = withContext(Dispatchers.IO) {
        val lower = categoryKey.lowercase()
        // "/neu" liefert seit dem Redesign 404 – Neuheiten liegen im "Neu auf AniWorld"-Regal der Startseite
        if (lower == "neu" || lower == "new") {
            if (page > 1) return@withContext emptyList()
            val doc = Jsoup.parse(fetchHomeHtml(allowCached = true), HttpClient.BASE_URL)
            // Ohne das Regal lieber nichts zeigen als beliebige Titel der Startseite als "neu"
            val newShelf = doc.selectFirst("ul.v2-shelf__track[aria-label=\"Neu auf AniWorld\"]")
                ?: return@withContext emptyList()
            return@withContext parseCoverListItems(newShelf)
        }

        val basePath = when (lower) {
            "beliebt", "popular" -> "/beliebte-animes"
            "isekai" -> "/genre/fantasy"
            "komoedie" -> "/genre/komodie"
            else -> "/genre/$lower"
        }
        // Nur Genres sind seitenweise; "Beliebt" ist eine einzige Liste – Seite 2 wäre wieder Seite 1
        if (page > 1 && !basePath.startsWith("/genre/")) return@withContext emptyList()
        val path = if (page > 1) "$basePath?page=$page" else basePath
        val (_, html) = HttpClient.getHtml(path, requireSuccess = true)
        val doc = Jsoup.parse(html, HttpClient.BASE_URL)
        parseCoverListItems(doc)
    }

    internal fun parseCoverListItems(root: Element): List<AnimeCard> {
        val seen = HashSet<String>()
        val result = mutableListOf<AnimeCard>()

        val anchors = root.select(
            "a[href^=\"/anime/\"], a[href^=\"https://aniworld.to/anime/\"], a[href^=\"http://aniworld.to/anime/\"]"
        )
        for (a in anchors) {
            val href = a.attr("href").trim()
            if (href.isBlank() || href.contains("/staffel-") || href.contains("/episode-")) continue

            val cleanSlug = extractSlug(href)
            if (cleanSlug.isBlank() || cleanSlug in seen) continue

            // Bild im Link selbst; sonst nur im Elternelement suchen, wenn dort ausschließlich dieser Titel verlinkt ist
            // (in einer Liste mehrerer Karten bekäme sonst jede Karte das erste Bild der Liste)
            val img = a.selectFirst("img") ?: a.parent()?.takeIf { parent ->
                parent.select("a[href]")
                    .map { it.attr("href") }
                    .filter { it.contains("/anime/") }
                    .map { extractSlug(it) }
                    .distinct()
                    .size == 1
            }?.selectFirst("img")
            val coverUrl = extractImageUrl(img)
            if (coverUrl.isBlank()) continue

            seen.add(cleanSlug)
            coverCache[cleanSlug] = coverUrl

            val title = extractCardTitle(a, img, cleanSlug)
            val genre = a.selectFirst(".v2-poster__sub, .v2-row__meta")?.text()?.trim()
                ?: a.selectFirst("small")?.text()?.trim()
                ?: ""

            result.add(
                AnimeCard(
                    slug = cleanSlug,
                    title = cleanTitle(title),
                    coverUrl = coverUrl,
                    genreOrSubtitle = genre
                )
            )
        }
        return result
    }

    private fun extractSlug(raw: String): String = raw
        .trim()
        .removePrefix("https://aniworld.to")
        .removePrefix("http://aniworld.to")
        .removePrefix("/anime/stream/")
        .removePrefix("/anime/")
        .substringBefore("/")
        .substringBefore("?")
        .trim()

    private fun normalizeAniWorldPath(path: String): String = AniWorldPaths.normalize(path)

    private fun extractImageUrl(img: Element?): String {
        if (img == null) return ""
        val candidates = listOf(img.attr("data-src"), img.attr("src"))
        for (raw in candidates) {
            val normalized = HttpClient.normalizeImageUrl(raw)
            if (normalized.isNotBlank()) return normalized
        }
        return ""
    }

    private fun extractCardTitle(a: Element, img: Element?, cleanSlug: String): String {
        val posterTitleEl = a.selectFirst(".v2-poster__title")
        val posterTitleAttr = posterTitleEl?.attr("title")?.trim().orEmpty()
        if (posterTitleAttr.isNotBlank()) return posterTitleAttr

        if (posterTitleEl != null) {
            val clone = posterTitleEl.clone()
            clone.select(".visually-hidden").remove()
            val text = clone.text().trim()
            if (text.isNotBlank()) return text
        }

        // Listenzeilen der Startseite (z. B. "Neu"): Titel in einem eigenen Feld, das Bild hat keinen Alternativtext
        val rowTitle = a.selectFirst(".v2-row__title")?.clone()?.apply { select(".visually-hidden").remove() }
            ?.text()?.trim().orEmpty()
        if (rowTitle.isNotBlank()) return rowTitle

        val h3 = a.selectFirst("h3")?.text()?.trim().orEmpty()
        if (h3.isNotBlank()) return h3

        val imgAlt = img?.attr("alt")?.trim().orEmpty()
        if (imgAlt.isNotBlank()) return imgAlt

        val anchorTitle = a.attr("title")
            .substringBefore(" Stream")
            .substringBefore(" Anime")
            .trim()
        if (anchorTitle.isNotBlank()) return anchorTitle

        return cleanSlug.replace("-", " ").replaceFirstChar { it.uppercase() }
    }

    // ------------------- Suche in der kompletten A–Z-Liste -------------------

    private data class CatalogEntry(val card: AnimeCard, val alternativeTitles: List<String>)

    @Volatile
    private var atoZCatalog: List<CatalogEntry>? = null
    private val atoZLock = kotlinx.coroutines.sync.Mutex()
    private var atoZError: Throwable? = null
    private var atoZFailedAt = 0L
    private const val ATOZ_RETRY_DELAY_MS = 10_000L

    /** Alle Animes aus "/animes" (Titel und alternative Titel), einmal pro App-Start geladen. */
    private suspend fun loadAtoZ(): List<CatalogEntry> = atoZLock.withLock {
        atoZCatalog?.let { return@withLock it }
        // Nach einem Fehlschlag nicht bei jedem Tastendruck die komplette Liste neu anfragen
        atoZError?.let { if (System.currentTimeMillis() - atoZFailedAt < ATOZ_RETRY_DELAY_MS) throw it }

        val loaded = catchingUnlessCancelled {
            withContext(Dispatchers.IO) {
                val (_, html) = HttpClient.getHtml("/animes", requireSuccess = true)
                parseAtoZ(Jsoup.parse(html, HttpClient.BASE_URL))
                    .ifEmpty { throw IOException("Titelliste von AniWorld ist leer") }
            }
        }.onFailure {
            atoZError = it
            atoZFailedAt = System.currentTimeMillis()
        }
        loaded.getOrThrow().also {
            atoZCatalog = it
            atoZError = null
        }
    }

    private fun parseAtoZ(doc: Document): List<CatalogEntry> {
        // Neues Layout: <li class="series-item" data-search="..."><a href="/anime/<slug>">Titel</a></li>
        val v2Entries = doc.select("li.series-item").mapNotNull { li ->
            val a = li.selectFirst("a[href^=\"/anime/\"]") ?: return@mapNotNull null
            val href = a.attr("href").trim()
            if (href.contains("/staffel-") || href.contains("/episode-")) return@mapNotNull null
            val slug = extractSlug(href)
            if (slug.isBlank()) return@mapNotNull null
            val title = a.text().replace("\u200C", "").replace("\u200B", "").trim()
            if (title.isBlank()) return@mapNotNull null
            val alternatives = li.attr("data-search")
                .split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() }
            CatalogEntry(
                AnimeCard(slug = slug, title = title, coverUrl = coverCache[slug].orEmpty()),
                alternatives
            )
        }.distinctBy { it.card.slug }

        if (v2Entries.isNotEmpty()) return v2Entries

        // Fallback für älteres Layout
        return doc.select("a[href^=\"/anime/stream/\"][data-alternative-title]")
            .mapNotNull { a ->
                val slug = extractSlug(a.attr("href"))
                if (slug.isBlank()) return@mapNotNull null
                val title = a.text().replace("\u200C", "").replace("\u200B", "").trim()
                if (title.isBlank()) return@mapNotNull null
                val alternatives = a.attr("data-alternative-title")
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                CatalogEntry(
                    AnimeCard(slug = slug, title = title, coverUrl = coverCache[slug].orEmpty()),
                    alternatives
                )
            }
            .distinctBy { it.card.slug }
    }

    /**
     * Suche nach Wortanfängen in allen Animes (auch alternative Titel, z. B. japanische Namen).
     */
    suspend fun searchCatalog(query: String): List<AnimeCard> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val catalog = loadAtoZ()
        val byTitle = catalog.mapNotNull { entry ->
            TitleSearch.matchPosition(entry.card.title, trimmed)?.let { entry to it }
        }
        val byAlternative = catalog.mapNotNull { entry ->
            entry.alternativeTitles
                .mapNotNull { TitleSearch.matchPosition(it, trimmed) }
                .minOrNull()
                ?.let { entry to it + 100 }
        }
        return (byTitle + byAlternative)
            .sortedWith(compareBy<Pair<CatalogEntry, Int>>({ it.second }, { it.first.card.title.length }))
            .map { (entry, _) ->
                entry.card.copy(coverUrl = coverCache[entry.card.slug].orEmpty().ifBlank { entry.card.coverUrl })
            }
            .distinctBy { it.slug }
            .take(40)
    }

    suspend fun searchAnimes(query: String): List<AnimeCard> = withContext(Dispatchers.IO) {
        val results = searchCatalog(query)
        // Für die ersten 14 Suchergebnisse die echten Cover parallel nachladen, falls noch nicht im Cache
        val head = coroutineScope {
            results.take(14).map { card ->
                async {
                    if (card.coverUrl.isNotBlank()) return@async card
                    val cover = try {
                        fetchCoverOnly(card.cleanSlug)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ""
                    }
                    if (cover.isNotBlank()) card.copy(coverUrl = cover) else card
                }
            }.awaitAll()
        }
        head + results.drop(head.size)
    }

    private fun fetchCoverOnly(slug: String): String {
        coverCache[slug]?.let { if (it.isNotBlank()) return it }
        val (_, html) = HttpClient.getHtml("/anime/$slug", requireSuccess = true)
        val doc = Jsoup.parse(html, HttpClient.BASE_URL)
        val img = doc.selectFirst(
            "img[data-src*=\"/media/images/channel/\"], img[src*=\"/media/images/channel/\"], .seriesCoverBox img"
        )
        val url = extractImageUrl(img)
        if (url.isNotBlank()) coverCache[slug] = url
        return url
    }

    suspend fun fetchAnimeDetail(
        slugOrPath: String,
        seasonPathOverride: String? = null
    ): AnimeDetail = withContext(Dispatchers.IO) {
        val cleanSlug = extractSlug(slugOrPath)
        val targetPath = seasonPathOverride?.let { normalizeAniWorldPath(it) } ?: "/anime/$cleanSlug"
        val cacheKey = targetPath

        detailCache[cacheKey]?.let { return@withContext it }

        val (finalUrl, html) = HttpClient.getHtml(targetPath, requireSuccess = true)
        val doc = Jsoup.parse(html, HttpClient.BASE_URL)
        val effectivePath = finalUrl.removePrefix(HttpClient.BASE_URL).ifBlank { targetPath }
        val detail = parseAnimeDetail(cleanSlug, effectivePath, doc)
        // Leere Ergebnisse (z. B. Schutzseite statt Anime) nicht bis zum App-Neustart festhalten
        if (detail.episodes.isNotEmpty() || detail.seasons.isNotEmpty()) {
            detailCache[cacheKey] = detail
        }
        detail
    }

    internal fun parseAnimeDetail(slug: String, currentPath: String, doc: Document): AnimeDetail {
        val title = doc.selectFirst("h1.series-hero__title")?.text()?.trim()
            ?: doc.selectFirst(".series-title h1 span")?.text()?.trim()
            ?: doc.selectFirst(".series-title h1")?.text()?.trim()
            ?: doc.selectFirst("h1")?.text()?.trim()
            ?: slug

        val descEl = doc.selectFirst("p.seri_des")
        val description = doc.selectFirst("[data-desc-body]")?.text()?.trim()?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("p.series-desc, .series-description")?.text()?.trim()?.takeIf { it.isNotBlank() }
            ?: descEl?.attr("data-full-description")?.takeIf { it.isNotBlank() }
            ?: descEl?.text()?.trim().orEmpty()

        val coverImg = doc.selectFirst(
            "img[data-src*=\"/media/images/channel/\"], img[src*=\"/media/images/channel/\"], .seriesCoverBox img"
        )
        val coverUrl = extractImageUrl(coverImg)
        if (coverUrl.isNotBlank()) coverCache[slug] = coverUrl

        val backdropImg = doc.selectFirst(
            "img[data-src*=\"/media/images/backdrop/\"], img[src*=\"/media/images/backdrop/\"]"
        )
        val ogImage = doc.selectFirst("meta[property=og:image]")?.attr("content")?.trim().orEmpty()
        val backdropStyle = doc.selectFirst(".seriesBackdrop")?.attr("style").orEmpty()
        val backdropUrl = extractImageUrl(backdropImg)
            .ifBlank {
                if (ogImage.contains("/media/images/backdrop/")) HttpClient.normalizeImageUrl(ogImage) else ""
            }
            .ifBlank {
                Regex("""url\(['"]?([^'")]+)['"]?\)""")
                    .find(backdropStyle)?.groupValues?.getOrNull(1)
                    ?.let { HttpClient.normalizeImageUrl(it) }
                    .orEmpty()
            }
            .ifBlank { coverUrl }

        val yearLinks = doc.select("p.series-hero__meta a[href^=\"/jahr/\"]").map { it.text().trim() }.filter { it.isNotBlank() }
        val startYear = yearLinks.firstOrNull()
            ?: doc.selectFirst("span[itemprop=startDate] a")?.text()?.trim().orEmpty()
        val endYear = yearLinks.getOrNull(1)
            ?: doc.selectFirst("span[itemprop=endDate] a")?.text()?.trim().orEmpty()
        val years = when {
            startYear.isNotBlank() && endYear.isNotBlank() && startYear != endYear -> "$startYear – $endYear"
            startYear.isNotBlank() -> startYear
            else -> ""
        }

        val metaText = doc.selectFirst("p.series-hero__meta")?.text().orEmpty()
        val fsk = Regex("""\bFSK\s*(\d{1,2})\b""").find(metaText)?.groupValues?.getOrNull(1)?.let { "FSK $it" }
            ?: doc.selectFirst(".fsk")?.attr("data-fsk")?.takeIf { it.isNotBlank() }?.let { "FSK $it" }
            ?: ""

        val likesText = doc.selectFirst(".series-hero__likes span[aria-hidden=true]")?.text()?.trim().orEmpty()
        val ratingVal = doc.selectFirst("span[itemprop=ratingValue]")?.text()?.trim().orEmpty()
        val rating = when {
            likesText.isNotBlank() -> likesText
            ratingVal.isNotBlank() -> "$ratingVal / 5"
            else -> ""
        }

        val v2Genres = doc.select(".series-hero__genres a[href^=\"/genre/\"], .series-hero__meta-genres a[href^=\"/genre/\"]")
            .map { it.text().trim() }
            .filter { it.isNotBlank() && !isLanguageTag(it) }
            .distinct()
        val genres = v2Genres.ifEmpty {
            doc.select(".genres ul li a")
                .map { it.text().trim() }
                .filter { it.isNotBlank() && !isLanguageTag(it) }
                .distinct()
        }

        // Staffeln: v2 (a[data-season-pill] / a[href*="/staffel-"]) mit Fallback auf v1 (#stream ul)
        val seasons = mutableListOf<SeasonLink>()
        val seenSeasons = HashSet<String>()
        var activeSeasonLabel: String? = null

        val v2SeasonLinks = doc.select("a[data-season-pill], a[href*=\"/anime/$slug/staffel-\"]")
        for (a in v2SeasonLinks) {
            val href = a.attr("href").trim()
            if (href.isBlank() || href.contains("/episode-")) continue
            val normalizedHref = normalizeAniWorldPath(href)
            if (!seenSeasons.add(normalizedHref)) continue
            val seasonPart = normalizedHref.substringBefore("?").trimEnd('/').substringAfterLast("/")
            val label = a.text().trim().ifBlank {
                if (seasonPart == "staffel-0") "Filme" else seasonPart.removePrefix("staffel-")
            }
            seasons.add(
                SeasonLink(
                    label = label,
                    path = normalizedHref,
                    isMovies = label.equals("Filme", ignoreCase = true) || seasonPart == "staffel-0"
                )
            )
            if (a.hasClass("is-current") || a.hasClass("active") || a.attr("aria-current") == "page") {
                activeSeasonLabel = label
            }
        }

        if (seasons.isEmpty()) {
            val seasonUl = doc.select("#stream ul").firstOrNull()
            seasonUl?.select("li a")?.forEach { a ->
                val label = a.text().trim()
                val href = a.attr("href").trim()
                if (label.isNotBlank() && href.isNotBlank() && seenSeasons.add(href)) {
                    seasons.add(
                        SeasonLink(
                            label = label,
                            path = href,
                            isMovies = label.equals("Filme", ignoreCase = true)
                        )
                    )
                    if (a.hasClass("active")) activeSeasonLabel = label
                }
            }
        }

        val resolvedSeasonLabel = activeSeasonLabel
            ?: seasons.firstOrNull { currentPath.endsWith(it.path) }?.label
            ?: Regex("""staffel-([0-9]+)""").find(currentPath)?.groupValues?.getOrNull(1)
                ?.let { if (it == "0") "Filme" else it }
            ?: "1"

        // Episoden der ausgewählten Staffel: v2 (tr.episode-row) mit Fallback auf v1 (table.seasonEpisodesList)
        val episodes = mutableListOf<EpisodeItem>()
        val v2Rows = doc.select("tr.episode-row")
        if (v2Rows.isNotEmpty()) {
            val seasonNumForFallback = Regex("""staffel-([0-9]+)""").find(currentPath)?.groupValues?.getOrNull(1)
                ?: if (resolvedSeasonLabel.equals("Filme", ignoreCase = true)) "0" else resolvedSeasonLabel
            v2Rows.forEachIndexed { idx, row ->
                val numText = row.selectFirst(".episode-number-cell")?.text()?.trim().orEmpty()
                val epNum = numText.toIntOrNull() ?: (idx + 1)

                val titleDe = row.selectFirst(".episode-title-ger")?.text()?.trim().orEmpty()
                val titleEn = row.selectFirst(".episode-title-eng")?.text()?.trim().orEmpty()

                val onclick = row.attr("onclick").orEmpty()
                val epPath = Regex("""['"](/anime/[^'"]+/episode-[0-9]+)['"]""")
                    .find(onclick)?.groupValues?.getOrNull(1)
                    ?: row.selectFirst("a[href*=\"/episode-\"]")?.attr("href")?.trim()
                    ?: "/anime/$slug/staffel-$seasonNumForFallback/episode-$epNum"

                val langs = parseV2EpisodeLanguages(row)
                episodes.add(
                    EpisodeItem(
                        number = epNum,
                        seasonLabel = resolvedSeasonLabel,
                        path = normalizeAniWorldPath(epPath),
                        titleDe = titleDe,
                        titleEn = titleEn,
                        languages = langs
                    )
                )
            }
        } else {
            doc.select("table.seasonEpisodesList tbody tr").forEachIndexed { idx, tr ->
                val a = tr.selectFirst("td.seasonEpisodeTitle a") ?: return@forEachIndexed
                val epPath = a.attr("href").trim()
                if (epPath.isBlank()) return@forEachIndexed

                val epNum = tr.selectFirst("meta[itemprop=episodeNumber]")?.attr("content")?.toIntOrNull()
                    ?: tr.attr("data-episode-season-id").toIntOrNull()
                    ?: (idx + 1)

                val titleDe = a.selectFirst("strong")?.text()?.trim().orEmpty()
                val titleEn = a.selectFirst("span")?.text()?.trim().orEmpty()

                val langs = tr.select("td.editFunctions img")
                    .mapNotNull { img ->
                        val flagInfo = "${img.attr("title")} ${img.attr("src")}"
                        LanguageOption.fromImgOrTitle(flagInfo)
                    }
                    .distinct()

                episodes.add(
                    EpisodeItem(
                        number = epNum,
                        seasonLabel = resolvedSeasonLabel,
                        path = epPath,
                        titleDe = titleDe,
                        titleEn = titleEn,
                        languages = langs
                    )
                )
            }
        }

        return AnimeDetail(
            slug = slug,
            title = cleanTitle(title),
            description = description,
            coverUrl = coverUrl,
            backdropUrl = backdropUrl,
            years = years,
            ageRating = fsk,
            rating = rating,
            genres = genres,
            seasons = seasons,
            currentSeasonPath = currentPath,
            episodes = episodes
        )
    }

    private fun isLanguageTag(text: String): Boolean =
        text.equals("Ger", true) || text.equals("GerSub", true) || text.equals("EngSub", true)

    private fun parseV2EpisodeLanguages(row: Element): List<LanguageOption> {
        val langs = mutableListOf<LanguageOption>()
        for (chip in row.select(".episode-language-cell .lang-chip")) {
            val isDub = chip.hasClass("lang-chip--dub") ||
                chip.selectFirst(".lang-chip__txt")?.text()?.equals("DUB", ignoreCase = true) == true
            val svg = chip.selectFirst("svg")
            val flagRef = svg?.selectFirst("use")?.attr("href").orEmpty().lowercase()
            val flagTitle = svg?.attr("title").orEmpty().lowercase()
            val isGerman = flagRef.contains("german") || flagTitle.contains("deutsch")
            val isEnglish = flagRef.contains("english") || flagTitle.contains("englisch")

            val option = when {
                isGerman && isDub -> LanguageOption.GER_DUB
                isGerman -> LanguageOption.GER_SUB
                isEnglish -> LanguageOption.ENG_SUB
                else -> null
            }
            if (option != null && option !in langs) {
                langs.add(option)
            }
        }
        return langs
    }

    /**
     * Lädt alle verfügbaren Video-Hoster und Sprachversionen für eine konkrete Episode.
     */
    suspend fun fetchEpisodeHosters(episodePath: String): List<HosterLink> = withContext(Dispatchers.IO) {
        val normalizedPath = normalizeAniWorldPath(episodePath)
        val (_, html) = HttpClient.getHtml(normalizedPath, requireSuccess = true)
        parseEpisodeHosters(Jsoup.parse(html, HttpClient.BASE_URL))
    }

    internal fun parseEpisodeHosters(doc: Document): List<HosterLink> {
        val hosters = mutableListOf<HosterLink>()

        // 1. Neues v2-Layout: button[data-play-url] oder beliebiges Element mit [data-play-url][data-provider-name]
        val v2Buttons = doc.select("button[data-play-url], [data-play-url][data-provider-name]")
        val seenKeys = HashSet<String>()
        for (btn in v2Buttons) {
            val redirect = btn.attr("data-play-url").trim()
            if (redirect.isBlank()) continue

            val language = parseV2HosterLanguage(btn) ?: continue
            val hosterName = btn.attr("data-provider-name").trim()
                .ifBlank { btn.selectFirst(".hb-item__text")?.text()?.trim().orEmpty() }
                .ifBlank { "Stream" }

            val dedupeKey = "${language.langKey}|$hosterName|$redirect"
            if (!seenKeys.add(dedupeKey)) continue

            hosters.add(
                HosterLink(
                    hosterName = hosterName,
                    langKey = language.langKey,
                    language = language,
                    redirectPath = redirect
                )
            )
        }

        // 2. Fallback für älteres Layout (ul.row li[data-lang-key])
        if (hosters.isEmpty()) {
            for (li in doc.select("ul.row li[data-lang-key]")) {
                val langKey = li.attr("data-lang-key").toIntOrNull() ?: continue
                val language = LanguageOption.fromKey(langKey) ?: continue
                val redirect = li.attr("data-link-target").trim()
                    .ifBlank { li.selectFirst("a.watchEpisode")?.attr("href")?.trim().orEmpty() }
                if (redirect.isBlank()) continue

                val hosterName = li.selectFirst("h4")?.text()?.trim().orEmpty().ifBlank { "Stream" }
                hosters.add(
                    HosterLink(
                        hosterName = hosterName,
                        langKey = langKey,
                        language = language,
                        redirectPath = redirect
                    )
                )
            }
        }

        // Bevorzugte Reihenfolge der Hoster: VOE -> Vidmoly -> Filemoon -> Doodstream -> Rest
        return hosters.sortedWith(
            compareBy<HosterLink> { hosterPriority(it.hosterName) }
                .thenBy { it.langKey }
        )
    }

    private fun parseV2HosterLanguage(btn: Element): LanguageOption? {
        btn.attr("data-language-id").toIntOrNull()?.let { id ->
            LanguageOption.fromKey(id)?.let { return it }
        }
        return when (btn.attr("data-track-key").trim().lowercase()) {
            "de" -> LanguageOption.GER_DUB
            "ja+de", "jp+de" -> LanguageOption.GER_SUB
            "ja+en", "jp+en", "en" -> LanguageOption.ENG_SUB
            else -> null
        }
    }

    private fun hosterPriority(name: String): Int {
        val lower = name.lowercase()
        return when {
            lower.contains("voe") -> 0
            lower.contains("vidmoly") -> 1
            lower.contains("speedfiles") || lower.contains("vidoza") -> 2
            lower.contains("filemoon") -> 3
            lower.contains("dood") -> 4
            else -> 5
        }
    }

    private fun cleanTitle(raw: String): String =
        raw.replace(" Stream anschauen", "", ignoreCase = true)
            .replace(" kostenlos", "", ignoreCase = true)
            .trim()
}
