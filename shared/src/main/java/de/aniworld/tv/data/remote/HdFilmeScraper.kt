package de.aniworld.tv.data.remote

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.AnimeDetail
import de.aniworld.tv.data.model.CatalogSection
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.HdFilmeRef
import de.aniworld.tv.data.model.HosterLink
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.SeasonLink
import de.aniworld.tv.data.model.hasPlayableEpisodes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Vollständiger Parser & Resolver für https://hd-filme.stream/ (Filme & Serien; früher hd-filme.one, dessen
 * Adressen dorthin weiterleiten)
 * inkl. DeVideoSRC-API (/api/resolve & /api/embed-links).
 */
object HdFilmeScraper {

    const val BASE_URL = "https://hd-filme.stream"
    const val PREFIX = HdFilmeRef.PREFIX
    private const val DEVIDEOSRC_BASE = "https://devideosrc.co"
    private const val MOVIE_PATH = "/filme1/"
    private const val SERIES_PATH = "/serie/"

    private val detailCache = TtlCache<AnimeDetail>()
    // Hoster-Listen pro Folge ("hdfilme_tv:<imdbId>:<season>:<episode>"); verfallen, weil die Adressen nur eine Zeit lang gelten
    private val episodeSourcesCache = TtlCache<List<HosterLink>>()

    val CATEGORIES: List<Pair<String, String>> = listOf(
        "/filme1" to "🎬 Alle Filme (Neu)",
        "/kinofilme" to "🍿 Aktuelle Kinofilme",
        "/serien" to "📺 Beliebte Serien",
        "/genre/action" to "💥 Action",
        "/genre/thriller" to "🔪 Thriller",
        "/genre/horror" to "👻 Horror",
        "/genre/komoedie" to "😂 Komödie",
        "/genre/science-fiction" to "🚀 Sci-Fi",
        "/genre/drama" to "🎭 Drama",
        "/genre/abenteuer" to "🗺️ Abenteuer",
        "/genre/fantasy" to "🪄 Fantasy",
        "/genre/krimi" to "🕵️ Krimi",
        "/genre/mystery" to "🔍 Mystery",
        "/genre/liebesfilm" to "❤️ Romantik",
        "/genre/animation" to "✨ Animation",
        "/genre/familie" to "👨‍👩‍👧 Familie"
    )

    fun isHdFilmeSlug(slugOrPath: String): Boolean = HdFilmeRef.matches(slugOrPath)

    fun toRelativePath(slugOrPath: String): String = HdFilmeRef.relativePath(slugOrPath)

    /**
     * Lädt die Startseiten-Sektionen für den Tab „🎬 Filme & Serien“,
     * inklusive des vom Nutzer gewünschten Films „Obsession - Du sollst mich lieben“ als Direkt-Highlight.
     */
    suspend fun fetchHomeSections(): List<CatalogSection> = withContext(Dispatchers.IO) {
        val featuredObsession = AnimeCard(
            slug = "$PREFIX/filme1/1339713-obsession-du-sollst-mich-lieben-stream",
            title = "Obsession – Du sollst mich lieben",
            coverUrl = "https://img.hd-filme.stream/t/p/w342/1bAhSRf3BVOCI9zNzTLrsJA1LAq.jpg",
            genreOrSubtitle = "2026 • Deutsch"
        )
        val featuredBatman = AnimeCard(
            slug = "$PREFIX/serie/2098-batman-2098-stream",
            title = "Batman",
            coverUrl = "https://img.hd-filme.stream/t/p/w342/rgSoX2lnA85EzMtKlK87BSSbZiM.jpg",
            genreOrSubtitle = "Serie • Deutsch"
        )

        val (newMovies, cinemaMovies, seriesList, actionMovies) =
            listOf("/filme1", "/kinofilme", "/serien", "/genre/action")
                .map { path -> async { catchingUnlessCancelled { fetchCategory(path) } } }
                .awaitAll()
                .orThrowIfNothingLoaded()

        val featured = listOf(featuredObsession, featuredBatman)
        listOf(
            CatalogSection("hdf_new", "🎬 Neu auf HD-Filme", featured + newMovies.filterNot { new -> featured.any { it.slug == new.slug } }),
            CatalogSection("hdf_cinema", "🍿 Aktuelle Kinofilme", cinemaMovies),
            CatalogSection("hdf_series", "📺 Serien-Highlights", seriesList),
            CatalogSection("hdf_action", "💥 Action & Blockbuster", actionMovies)
        ).filter { it.items.isNotEmpty() }
    }

    suspend fun fetchCategory(categoryPath: String, page: Int = 1): List<AnimeCard> = withContext(Dispatchers.IO) {
        val url = (if (categoryPath.startsWith("http")) categoryPath else "$BASE_URL$categoryPath").toHttpUrl().newBuilder()
            .apply { if (page > 1) setQueryParameter("page", page.toString()) }
            .build()
        // Hinter der letzten Seite kommt eine Seite ohne Titel; auf Seite 1 ist auch 404 ein Fehler
        if (page > 1) emptyOn404 { loadCards(url.toString()) } else loadCards(url.toString())
    }

    /** Filme zu einem Titel; Serien, die die Seite mitliefert, bleiben weg. */
    suspend fun searchMovies(query: String): List<AnimeCard> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        val url = "$BASE_URL/suche".toHttpUrl().newBuilder().addQueryParameter("q", trimmed).build()
        emptyOn404 { loadCards(url.toString()) }.filter { it.slug.startsWith("$PREFIX$MOVIE_PATH") }
    }

    private fun loadCards(url: String): List<AnimeCard> {
        val (_, html) = HttpClient.getHtml(url, "$BASE_URL/", requireSuccess = true)
        return parseCards(Jsoup.parse(html, BASE_URL))
    }

    internal fun parseCards(doc: Document): List<AnimeCard> =
        doc.select("a[href*=\"$MOVIE_PATH\"], a[href*=\"$SERIES_PATH\"]").mapNotNull { a ->
            // Links ohne Namen gehören nicht zu einer Karte (z. B. der Pfad oben auf der Titelseite)
            val title = a.attr("title").trim().ifBlank { a.selectFirst(".cv-t")?.text()?.trim().orEmpty() }
            if (title.isBlank()) return@mapNotNull null
            val img = a.selectFirst("img")
            AnimeCard(
                slug = PREFIX + HdFilmeRef.relativePath(a.attr("href").substringBefore("?")),
                title = title,
                coverUrl = normalizeCover(img?.attr("data-src").orEmpty().ifBlank { img?.attr("src").orEmpty() }),
                // Bei Filmen steht hier das Jahr, bei Serien "Serie"
                genreOrSubtitle = listOf(a.selectFirst(".cv-m")?.text()?.trim().orEmpty(), "Deutsch")
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
            )
        }.distinctBy { it.slug }

    /** Was auf der Seite eines Films oder einer Serie steht. */
    internal class TitlePage(
        val title: String,
        val description: String,
        val coverUrl: String,
        val backdropUrl: String,
        val year: String,
        val genres: List<String>,
        /** Player des Films bei DeVideoSRC; null bei Serien und solange es den Film noch nicht gibt. */
        val movieEmbed: String?,
        /** IMDb-Nummer einer Serie, unter der DeVideoSRC die Folgen führt. */
        val seriesImdb: String?
    )

    internal fun parseTitlePage(html: String): TitlePage {
        val doc = Jsoup.parse(html, BASE_URL)
        // Angaben für Suchmaschinen: Name, Beschreibung und Cover ohne Drumherum
        val info = doc.select("script[type=\"application/ld+json\"]").firstNotNullOfOrNull { script ->
            runCatching { JsonParser.parseString(script.data()).asJsonObject }.getOrNull()
                ?.takeIf { it.text("@type") in setOf("Movie", "TVSeries") }
        }
        val cover = normalizeCover(info?.text("image").orEmpty())
        // Der Player steckt in den Daten für das Skript der Seite, dort mit Backslash vor jedem Anführungszeichen
        val movieEmbed = Regex("""https://devideosrc\.co/[a-z/]*movie/\w+""").find(html)?.value
        val imdb = Regex("""\bimdb\\*"\s*:\s*\\*"(tt\d+)""").find(html)?.groupValues?.get(1)
        return TitlePage(
            title = info?.text("name").orEmpty().ifBlank { doc.selectFirst("h1")?.text()?.trim().orEmpty() },
            description = info?.text("description").orEmpty().ifBlank { doc.selectFirst("p.dsyn")?.text()?.trim().orEmpty() },
            coverUrl = cover,
            backdropUrl = normalizeCover(doc.selectFirst("meta[property=\"og:image\"]")?.attr("content").orEmpty()).ifBlank { cover },
            // "Interstellar (2014) Kostenlos Stream Online | HDfilme"
            year = Regex("""\((\d{4})\)""").findAll(doc.title()).lastOrNull()?.groupValues?.get(1).orEmpty(),
            genres = doc.select(".dmeta a[href*=\"/genre/\"]").map { it.text().trim() }.filter { it.isNotBlank() }.distinct().take(5),
            movieEmbed = movieEmbed,
            seriesImdb = imdb.takeIf { info?.text("@type") == "TVSeries" }
        )
    }

    private fun JsonObject.text(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()

    suspend fun fetchDetail(
        slugOrPath: String,
        seasonPathOverride: String? = null
    ): AnimeDetail = withContext(Dispatchers.IO) {
        val relPath = toRelativePath(slugOrPath)
        val cacheKey = "$relPath|${seasonPathOverride.orEmpty()}"
        detailCache[cacheKey]?.let { return@withContext it }

        val fullUrl = "$BASE_URL$relPath"
        val (_, html) = HttpClient.getHtml(fullUrl, "$BASE_URL/", requireSuccess = true)
        val page = parseTitlePage(html)
        val title = page.title.ifBlank { relPath.substringAfterLast("/").substringBefore(".html") }

        val detail = if (page.seriesImdb != null) {
            loadSeries("$PREFIX$relPath", title, page, page.seriesImdb, seasonPathOverride)
        } else {
            AnimeDetail(
                slug = "$PREFIX$relPath",
                title = title,
                description = page.description,
                coverUrl = page.coverUrl,
                backdropUrl = page.backdropUrl,
                years = page.year,
                ageRating = "HD",
                rating = "",
                genres = page.genres,
                seasons = emptyList(),
                currentSeasonPath = relPath,
                episodes = listOf(
                    EpisodeItem(
                        number = 1,
                        seasonLabel = "Film",
                        path = page.movieEmbed?.let { "hdfilme_movie:$it" } ?: "hdfilme_direct:",
                        titleDe = "$title (Kompletter Film)",
                        titleEn = "HD Stream",
                        languages = listOf(LanguageOption.GER_DUB)
                    )
                )
            )
        }

        // Ohne abspielbare Folge war es keine Titelseite (z. B. Schutzseite) oder der Titel ist noch nicht da: nicht festhalten
        if (detail.hasPlayableEpisodes) detailCache[cacheKey] = detail
        detail
    }

    /** Staffeln und Folgen einer Serie; die führt DeVideoSRC. */
    private fun loadSeries(slug: String, title: String, page: TitlePage, imdbId: String, selectedSeason: String?): AnimeDetail {
        val serialUrl = "$DEVIDEOSRC_BASE/serial/$imdbId"
        val (_, serialHtml) = HttpClient.getHtml(serialUrl, "$BASE_URL/", requireSuccess = true)
        val serialDoc = Jsoup.parse(serialHtml, DEVIDEOSRC_BASE)

        // Alle Episoden-Hoster vorab laden; klappt das nicht, fragt jede Folge beim Abspielen selbst nach
        runCatching { loadSeriesSources(imdbId, serialUrl, serialHtml) }

        val seasons = serialDoc.select("._stab[data-season]").map { tab ->
            val number = tab.attr("data-season").trim()
            SeasonLink(label = number, path = number, isMovies = false)
        }
        val activeSeason = selectedSeason?.takeIf { it.isNotBlank() } ?: seasons.firstOrNull()?.label ?: "1"

        return AnimeDetail(
            slug = slug,
            title = title,
            description = page.description,
            coverUrl = page.coverUrl,
            backdropUrl = page.backdropUrl,
            years = page.year,
            ageRating = "Serie • HD",
            rating = "",
            genres = page.genres,
            seasons = seasons,
            currentSeasonPath = activeSeason,
            episodes = parseSeriesEpisodes(serialDoc, imdbId, activeSeason)
        )
    }

    /** Folgen einer Staffel, die es schon gibt: "no-link" tragen die, zu denen DeVideoSRC noch keinen Stream hat. */
    internal fun parseSeriesEpisodes(serialDoc: Document, imdbId: String, season: String): List<EpisodeItem> =
        serialDoc.select("._grp[data-season=\"$season\"] ._ep:not(.no-link)").map { ep ->
            val number = ep.attr("data-episode").toIntOrNull() ?: 1
            EpisodeItem(
                number = number,
                seasonLabel = season,
                path = "hdfilme_tv:$imdbId:$season:$number",
                titleDe = ep.selectFirst("._ept")?.text()?.trim().orEmpty().ifBlank { "Folge $number" },
                titleEn = ep.selectFirst("._epd")?.text()?.trim().orEmpty().take(90),
                languages = listOf(LanguageOption.GER_DUB)
            )
        }

    /** Hoster aller Folgen einer Serie über /api/embed-links holen und merken; das Token dafür steht in der Serienseite. */
    private fun loadSeriesSources(imdbId: String, serialUrl: String, serialHtml: String) {
        val token = Regex("""token:\s*["']([^"']+)["']""").find(serialHtml)?.groupValues?.get(1) ?: return
        val payload = JsonObject().apply {
            addProperty("type", "tv")
            addProperty("id", imdbId)
            addProperty("token", token)
        }.toString()
        val req = Request.Builder()
            .url("$DEVIDEOSRC_BASE/api/embed-links")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .header("Referer", serialUrl)
            .build()
        val jsonStr = HttpClient.okHttp.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw HttpStatusException(res.code, req.url.toString())
            res.body?.string().orEmpty()
        }
        val root = JsonParser.parseString(jsonStr).asJsonObject
        if (root.get("ok")?.asBoolean != true || !root.has("tv")) return
        root.getAsJsonObject("tv").getAsJsonArray("seasons")?.forEach { sEl ->
            val sObj = sEl.asJsonObject
            val sNum = sObj.get("season_number")?.asInt ?: 1
            sObj.getAsJsonArray("episodes")?.forEach { eEl ->
                val eObj = eEl.asJsonObject
                val eNum = eObj.get("episode_number")?.asInt ?: 1
                val hosters = parseSourcesArray(eObj.getAsJsonArray("sources"))
                if (hosters.isNotEmpty()) episodeSourcesCache["hdfilme_tv:$imdbId:$sNum:$eNum"] = hosters
            }
        }
    }

    /**
     * Löst die Hoster-Liste für einen Film (`hdfilme_movie:...`) oder eine Serien-Episode (`hdfilme_tv:...`) auf.
     */
    suspend fun fetchHostersForEpisode(episodePath: String): List<HosterLink> = withContext(Dispatchers.IO) {
        episodeSourcesCache[episodePath]?.let { if (it.isNotEmpty()) return@withContext it }

        if (episodePath.startsWith("hdfilme_direct:")) {
            val url = episodePath.removePrefix("hdfilme_direct:")
            if (url.isNotBlank()) {
                return@withContext listOf(
                    HosterLink("Direct", LanguageOption.GER_DUB.langKey, LanguageOption.GER_DUB, url)
                )
            }
        }

        if (episodePath.startsWith("hdfilme_tv:")) {
            // Format: hdfilme_tv:<imdbId>:<season>:<episode>
            val parts = episodePath.removePrefix("hdfilme_tv:").split(":")
            val imdbId = parts.getOrNull(0).orEmpty()
            if (imdbId.isBlank()) return@withContext emptyList()
            val loaded = catchingUnlessCancelled {
                val serialUrl = "$DEVIDEOSRC_BASE/serial/$imdbId"
                val (_, serialHtml) = HttpClient.getHtml(serialUrl, "$BASE_URL/", requireSuccess = true)
                loadSeriesSources(imdbId, serialUrl, serialHtml)
            }
            episodeSourcesCache[episodePath]?.let { if (it.isNotEmpty()) return@withContext it }
            loaded.getOrThrow()
            return@withContext emptyList()
        }

        if (episodePath.startsWith("hdfilme_movie:")) {
            val embedUrl = episodePath.removePrefix("hdfilme_movie:")
            val (_, embedHtml) = HttpClient.getHtml(embedUrl, "$BASE_URL/", requireSuccess = true)
            val doc = Jsoup.parse(embedHtml, DEVIDEOSRC_BASE)
            val shell = doc.selectFirst(".player-shell") ?: return@withContext emptyList()

            val payload = JsonObject().apply {
                addProperty("type", shell.attr("data-type").ifBlank { "movie" })
                addProperty("id", shell.attr("data-id"))
                addProperty("season", shell.attr("data-season").toIntOrNull() ?: 1)
                addProperty("episode", shell.attr("data-episode").toIntOrNull() ?: 1)
                addProperty("mode", shell.attr("data-mode").ifBlank { "custom" })
                addProperty("token", shell.attr("data-resolve-token"))
            }.toString()

            val req = Request.Builder()
                .url("$DEVIDEOSRC_BASE/api/resolve")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .header("Referer", embedUrl)
                .header("Accept", "application/json")
                .build()

            val jsonStr = HttpClient.okHttp.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw HttpStatusException(res.code, req.url.toString())
                res.body?.string().orEmpty()
            }
            val root = JsonParser.parseString(jsonStr).asJsonObject
            val hosters = parseSourcesArray(root.getAsJsonArray("sources"))
            if (hosters.isNotEmpty()) {
                episodeSourcesCache[episodePath] = hosters
            }
            return@withContext hosters
        }

        emptyList()
    }

    private fun parseSourcesArray(sourcesArr: com.google.gson.JsonArray?): List<HosterLink> {
        if (sourcesArr == null) return emptyList()
        val list = mutableListOf<HosterLink>()
        for (el in sourcesArr) {
            if (!el.isJsonObject) continue
            val obj = el.asJsonObject
            val rawName = obj.get("name")?.asString.orEmpty()
            val url = obj.get("url")?.asString.orEmpty()
            if (url.isBlank()) continue

            val cleanName = when {
                rawName.contains("voe", true) -> "VOE"
                rawName.contains("dood", true) -> "Doodstream"
                rawName.contains("mixdrop", true) -> "Mixdrop"
                rawName.contains("dropload", true) -> "Dropload"
                rawName.contains("vidmoly", true) -> "Vidmoly"
                rawName.contains("supervideo", true) -> "Supervideo"
                else -> rawName.substringBefore(".").replaceFirstChar { it.uppercase() }
            }

            list.add(
                HosterLink(
                    hosterName = cleanName,
                    langKey = LanguageOption.GER_DUB.langKey,
                    language = LanguageOption.GER_DUB,
                    redirectPath = url
                )
            )
        }

        // Nativ zuverlässig auflösbare Hoster zuerst; Mixdrop (reCAPTCHA) und Doodstream (Turnstile) zuletzt
        return list.sortedBy { h ->
            when (h.hosterName.lowercase()) {
                "voe" -> 0
                "vidmoly" -> 2
                "dropload" -> 3
                "mixdrop" -> 5
                "doodstream" -> 6
                else -> 4
            }
        }
    }

    private fun normalizeCover(raw: String): String {
        if (raw.isBlank()) return ""
        return when {
            raw.startsWith("http") -> raw
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("/") -> "$BASE_URL$raw"
            else -> "$BASE_URL/$raw"
        }
    }
}
