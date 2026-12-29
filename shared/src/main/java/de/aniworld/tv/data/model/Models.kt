package de.aniworld.tv.data.model

import java.io.Serializable
import java.net.URI

/**
 * Sprach-Option bei AniWorld:
 * - key = 1: Deutsch (GerDub)
 * - key = 2: Englisch Sub (EngSub)
 * - key = 3: Deutsch Sub (GerSub)
 */
enum class LanguageOption(
    val langKey: Int,
    val shortLabel: String,
    val fullLabel: String,
    val badgeColorHex: Long
) : Serializable {
    GER_DUB(1, "GER DUB", "Deutsch (Synchronisation)", 0xFF10B981),
    GER_SUB(3, "GER SUB", "Japanisch mit deutschem Untertitel", 0xFF3B82F6),
    ENG_SUB(2, "ENG SUB", "Japanisch mit englischem Untertitel", 0xFFF59E0B);

    companion object {
        fun fromKey(key: Int): LanguageOption? = entries.find { it.langKey == key }

        fun fromImgOrTitle(raw: String): LanguageOption? {
            val lower = raw.lowercase()
            return when {
                lower.contains("japanese-german") || lower.contains("deutschem untertitel") -> GER_SUB
                lower.contains("japanese-english") || lower.contains("englisch") -> ENG_SUB
                lower.contains("german") || lower.contains("deutsch") -> GER_DUB
                else -> null
            }
        }
    }
}

data class AnimeCard(
    val slug: String,           // z.B. "solo-leveling" oder "hdfilme:/filme1/42002-..."
    val title: String,
    val coverUrl: String,
    val genreOrSubtitle: String = "",
    val rating: String = ""
) : Serializable {
    val isFilmpalast: Boolean
        get() = slug.startsWith("filmpalast:") || slug.contains("filmpalast.to")

    val isHdFilme: Boolean
        get() = HdFilmeRef.matches(slug)

    val isSto: Boolean
        get() = SerienStreamRef.matches(slug)

    val isKissAsian: Boolean
        get() = KissAsianRef.matches(slug)

    val cleanSlug: String
        get() = when {
            isFilmpalast -> {
                val rel = slug
                    .removePrefix("filmpalast:")
                    .removePrefix("https://filmpalast.to")
                    .removePrefix("//filmpalast.to")
                    .trim()
                "filmpalast:${if (rel.startsWith("/")) rel else "/$rel"}"
            }
            isHdFilme -> HdFilmeRef.PREFIX + HdFilmeRef.relativePath(slug)
            isSto -> "${SerienStreamRef.PREFIX}${SerienStreamRef.bareSlug(slug)}"
            isKissAsian -> "${KissAsianRef.PREFIX}${KissAsianRef.bareSlug(slug)}"
            else -> {
                slug
                    .removePrefix("https://aniworld.to")
                    .removePrefix("http://aniworld.to")
                    .removePrefix("/anime/stream/")
                    .removePrefix("/anime/")
                    .substringBefore("/")
                    .trim()
            }
        }

    val streamPath: String
        get() = when {
            isFilmpalast -> cleanSlug
            isHdFilme -> cleanSlug
            isSto -> "/serie/${SerienStreamRef.bareSlug(slug)}"
            isKissAsian -> "/series/${KissAsianRef.bareSlug(slug)}/"
            else -> "/anime/$cleanSlug"
        }
}

/** Erkennt HD-Filme-Slugs und -Adressen. Die Endung zählt nicht mit: Die Seite zieht öfter um (.one, .today, .stream). */
object HdFilmeRef {
    const val PREFIX = "hdfilme:"
    private val ADDRESS = Regex("""^(?:https?:)?(?://)?(?:www\.)?hd-filme\.[a-z]+(?=/|$)""")

    fun matches(slug: String): Boolean = slug.startsWith(PREFIX) || ADDRESS.containsMatchIn(slug)

    /** Pfad auf der Seite, z. B. "/filme1/603-matrix-stream". */
    fun relativePath(slug: String): String {
        val rel = slug.removePrefix(PREFIX).trim().replace(ADDRESS, "")
        return if (rel.startsWith("/")) rel else "/$rel"
    }
}

/**
 * Erkennt S.to-Slugs und -Adressen an einer Stelle, damit Modell, Scraper und Stream-Resolver gleich entscheiden.
 * Zählt nur der eigene Präfix, ein /serie/-Pfad oder eine echte S.to-Domain – nicht jedes "s.to" irgendwo im Text.
 */
object SerienStreamRef {
    const val PREFIX = "sto:"
    private val HOSTS = setOf("serienstream.to", "s.to")

    fun matches(value: String): Boolean {
        val v = value.trim()
        return v.startsWith(PREFIX) || v.startsWith("/serie/") || isStoUrl(v)
    }

    fun isStoUrl(url: String): Boolean {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return false
        return host in HOSTS
    }

    /** "sto:breaking-bad", "/serie/breaking-bad/staffel-1" oder volle Adresse -> "breaking-bad" */
    fun bareSlug(value: String): String {
        val v = value.trim().removePrefix(PREFIX)
        val path = if (isStoUrl(v)) runCatching { URI(v).path }.getOrNull().orEmpty() else v
        return path.removePrefix("/serie/").substringBefore("/").trim()
    }
}

/**
 * Erkennt KissAsian-Slugs und -Adressen (https://kissasian.cam) einheitlich.
 */
object KissAsianRef {
    const val PREFIX = "kissasian:"
    const val EPISODE_PREFIX = "kissasian_ep:"
    private val HOSTS = setOf("kissasian.cam")

    fun matches(value: String): Boolean {
        val v = value.trim()
        return v.startsWith(PREFIX) || v.startsWith(EPISODE_PREFIX) || v.startsWith("/series/") || isKissAsianUrl(v)
    }

    fun isKissAsianUrl(url: String): Boolean {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return false
        return host in HOSTS
    }

    /** "kissasian:love-in-disguise", "/series/love-in-disguise/" oder volle Adresse -> "love-in-disguise" */
    fun bareSlug(value: String): String {
        val v = value.trim().removePrefix(PREFIX).removePrefix(EPISODE_PREFIX)
        val path = if (isKissAsianUrl(v)) runCatching { URI(v).path }.getOrNull().orEmpty() else v
        return path.removePrefix("/series/").trim('/').substringBefore("/").trim()
    }
}

data class CatalogSection(
    val id: String,
    val title: String,
    val items: List<AnimeCard>
) : Serializable

data class SeasonLink(
    val label: String,          // z.B. "1", "2", "Filme"
    val path: String,           // z.B. "/anime/stream/solo-leveling/staffel-1"
    val isMovies: Boolean = label.equals("Filme", ignoreCase = true)
) : Serializable

data class EpisodeItem(
    val number: Int,
    val seasonLabel: String,
    val path: String,           // z.B. "/anime/stream/solo-leveling/staffel-1/episode-1"
    val titleDe: String,
    val titleEn: String,
    val languages: List<LanguageOption>
) : Serializable {
    val displayTitle: String
        get() = titleDe.ifBlank { titleEn.ifBlank { "Folge $number" } }

    val secondaryTitle: String
        get() = if (titleDe.isNotBlank() && titleEn.isNotBlank() && titleDe != titleEn) titleEn else ""
}

data class AnimeDetail(
    val slug: String,
    val title: String,
    val description: String,
    val coverUrl: String,
    val backdropUrl: String,
    val years: String,
    val ageRating: String,
    val rating: String,
    val genres: List<String>,
    val seasons: List<SeasonLink>,
    val currentSeasonPath: String,
    val episodes: List<EpisodeItem>
) : Serializable

data class HosterLink(
    val hosterName: String,     // z.B. "VOE", "Vidmoly", "Filemoon", "Doodstream"
    val langKey: Int,
    val language: LanguageOption,
    val redirectPath: String    // z.B. "/redirect/3800363"
) : Serializable

data class ResolvedStream(
    val streamUrl: String,
    val isHls: Boolean,
    val hosterName: String,
    val language: LanguageOption,
    val headers: Map<String, String>
) : Serializable

data class WatchProgressEntry(
    val animeSlug: String,
    val animeTitle: String,
    val coverUrl: String,
    val seasonLabel: String,
    val episodeNumber: Int,
    val episodeTitle: String,
    val episodePath: String,
    val preferredLangKey: Int,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    /** Letzte vorhandene Folge zu Ende geschaut: Es gibt nichts zum Weiterschauen, bis eine neue erscheint. */
    val completed: Boolean = false
) : Serializable {
    val progressFraction: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    /** Im Abspann oder danach: Die Folge gilt als zu Ende geschaut. */
    val isFinished: Boolean
        get() = progressFraction >= FINISHED_FRACTION

    /** Einzelner Film (nicht die Filme einer Serie, die stehen unter "Filme"). */
    val isFilm: Boolean
        get() = seasonLabel.equals("Film", ignoreCase = true)

    /** Gehört in "Weiterschauen"? Zu Ende geschaute Filme und Serien ohne weitere Folge nicht. */
    val canContinue: Boolean
        get() = !isFinished || !(completed || isFilm)

    /** Was die Karte neben dem Balken anzeigt, z. B. "noch 12 Min."; leer, wenn die Laufzeit unbekannt ist. */
    val remainingLabel: String
        get() {
            if (isFinished || (positionMs <= 0L && durationMs <= 0L)) return "Nächste Folge"
            if (durationMs <= 0L) return ""
            val minutes = (durationMs - positionMs).coerceAtLeast(0L) / 60_000L
            return if (minutes > 0) "noch $minutes Min." else "Fast fertig"
        }

    /** Derselbe Titel, aber am Anfang der Folge [next]. */
    fun movedTo(next: EpisodeItem): WatchProgressEntry = copy(
        seasonLabel = next.seasonLabel,
        episodeNumber = next.number,
        episodeTitle = next.displayTitle,
        episodePath = next.path,
        positionMs = 0L,
        durationMs = 0L,
        completed = false
    )

    companion object {
        /** Ab diesem Anteil gilt eine Folge als zu Ende geschaut. */
        const val FINISHED_FRACTION = 0.93f
    }
}

/**
 * Kurze Angabe zu einer Folge: "S1 E4", "Film 2" (Filme einer Serie), "Film" – oder leer, wenn die Quelle
 * keine Staffel kennt (Titel aus eigenen Listen).
 */
fun episodeLabel(seasonLabel: String, number: Int, separator: String = " "): String = when {
    seasonLabel.isBlank() -> ""
    seasonLabel.equals("Film", ignoreCase = true) -> "Film"
    seasonLabel.equals("Filme", ignoreCase = true) -> "Film $number"
    else -> "S$seasonLabel${separator}E$number"
}

/** Staffel, deren Folgen gerade geladen sind; genau eine, damit nicht zwei Knöpfe hervorgehoben sind. */
val AnimeDetail.shownSeason: SeasonLink?
    get() = seasons.firstOrNull { it.path == currentSeasonPath }
        ?: seasons.firstOrNull { isPathSuffix(it.path, currentSeasonPath) }
        ?: seasons.firstOrNull { season -> season.label == episodes.firstOrNull()?.seasonLabel }
        ?: seasons.firstOrNull { !it.isMovies }

/** Endet [full] mit dem Pfad [suffix]? Nur an einer Pfadgrenze, sonst passte "1" auch auf Staffel "11". */
private fun isPathSuffix(suffix: String, full: String): Boolean {
    val end = suffix.trim('/')
    return end.isNotEmpty() && full.trimEnd('/').endsWith("/$end")
}

/** Sind Folgen zum Abspielen dabei? Ohne war es meist eine Schutz- oder Fehlerseite, die nicht gemerkt werden darf. */
val AnimeDetail.hasPlayableEpisodes: Boolean
    get() = episodes.any { it.path != EMPTY_HDFILME_PATH }

/** Pfad, den HD-Filme liefert, wenn auf der Seite kein Player gefunden wurde. */
private const val EMPTY_HDFILME_PATH = "hdfilme_direct:"

/**
 * Nächste reguläre Staffel nach der Staffel [currentLabel] (ohne "Filme"); null, wenn es keine gibt. Nach den
 * "Filmen" auch nicht: Sie stehen in der Liste vor Staffel 1, sind aber nicht deren Vorgeschichte.
 */
fun List<SeasonLink>.nextAfter(currentLabel: String): SeasonLink? {
    val index = indexOfFirst { it.label == currentLabel }
    if (index < 0 || this[index].isMovies) return null
    return drop(index + 1).firstOrNull { !it.isMovies }
}

enum class SearchScope(
    val label: String,
    val icon: String
) {
    ANIMES("Animes", "🍙"),
    SERIES("Serien", "📺"),
    MOVIES("Filme", "🎬"),
    ALL("Alle", "✨")
}

/**
 * Pfade der alten AniWorld-Seite (v1: "/anime/stream/<slug>/…") auf das neue Schema (v2: "/anime/<slug>/…")
 * umschreiben. Gespeicherte Folgen (gesehen, Fortschritt) nutzen den Pfad als Schlüssel und passen sonst
 * nicht mehr zu den Folgen, die der Scraper liefert. Pfade anderer Quellen bleiben unverändert.
 */
object AniWorldPaths {
    private val hosts = listOf("https://aniworld.to", "http://aniworld.to", "https://www.aniworld.to", "http://www.aniworld.to")
    private val legacyMovieEpisode = Regex("""^(/anime/[^/?#]+)/filme/film-(\d+)(?=[/?#]|$)/?""")
    private val legacyMovieSeason = Regex("""^(/anime/[^/?#]+)/filme/?(?=[?#]|$)""")

    fun normalize(path: String): String {
        val trimmed = path.trim()
        val host = hosts.firstOrNull { trimmed.startsWith("$it/anime/stream/") }.orEmpty()
        val rest = trimmed.removePrefix(host)
        if (!rest.startsWith("/anime/stream/")) return trimmed
        // Filme lagen früher unter ".../filme/film-N", heute als "Staffel 0" unter ".../staffel-0/episode-N"
        val v2 = "/anime/" + rest.removePrefix("/anime/stream/")
        val mapped = when {
            legacyMovieEpisode.containsMatchIn(v2) -> legacyMovieEpisode.replace(v2) { "${it.groupValues[1]}/staffel-0/episode-${it.groupValues[2]}" }
            legacyMovieSeason.containsMatchIn(v2) -> legacyMovieSeason.replace(v2) { "${it.groupValues[1]}/staffel-0" }
            else -> v2
        }
        return host + mapped
    }
}
