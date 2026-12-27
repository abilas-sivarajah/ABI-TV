package de.aniworld.tv.data.sync

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import de.aniworld.tv.data.model.AniWorldPaths
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.WatchProgressEntry

/**
 * Stand, den das Handy mit seinem Sync-Gerät (PC oder Fernseher) austauscht: gesehene Folgen,
 * "Weiterschauen" und Merkliste.
 */
data class SyncState(
    val version: Int = WatchSync.FORMAT_VERSION,
    /** Pfade der gesehenen Folgen. */
    val watched: List<String> = emptyList(),
    /** "Weiterschauen": je Titel die zuletzt geschaute Folge mit Stelle. */
    val progress: List<WatchProgressEntry> = emptyList(),
    /** Aus "Weiterschauen" entfernte Titel (Slug -> Zeitpunkt), damit sie nicht vom anderen Gerät zurückkommen. */
    val progressRemoved: Map<String, Long> = emptyMap(),
    val watchlist: List<SyncWatchlistItem> = emptyList(),
    /** Von der Merkliste entfernte Titel (Slug -> Zeitpunkt). */
    val watchlistRemoved: Map<String, Long> = emptyMap()
)

/** Eintrag der Merkliste mit dem Zeitpunkt, zu dem er hinzugefügt wurde (0 = vor dem Abgleich, unbekannt). */
data class SyncWatchlistItem(
    val slug: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val genreOrSubtitle: String = "",
    val rating: String = "",
    val addedAt: Long = 0L
) {
    fun toCard(): AnimeCard = AnimeCard(
        slug = slug,
        title = title,
        coverUrl = coverUrl,
        genreOrSubtitle = genreOrSubtitle,
        rating = rating
    )

    companion object {
        fun from(card: AnimeCard, addedAt: Long) = SyncWatchlistItem(
            slug = card.slug,
            title = card.title,
            coverUrl = card.coverUrl,
            genreOrSubtitle = card.genreOrSubtitle,
            rating = card.rating,
            addedAt = addedAt
        )
    }
}

/**
 * Regeln zum Zusammenführen zweier Stände. Inhaltlich hängt das Ergebnis nicht davon ab, welches Gerät
 * zuerst abgleicht, und ein zweites Zusammenführen ändert nichts mehr.
 */
object WatchSync {

    const val FORMAT_VERSION = 1

    /** Gleiche Grenze wie die Liste "Weiterschauen" im Speicher. */
    const val MAX_PROGRESS = 40

    /** Entfernt-Vermerke je Liste; ältere fallen weg, damit der Stand nicht endlos wächst. */
    const val MAX_REMOVED = 1000

    private val gson: Gson = GsonBuilder().disableHtmlEscaping().create()

    /**
     * Führt zwei Stände zusammen:
     * - Gesehene Folgen: was auf einem Gerät gesehen ist, gilt überall als gesehen.
     * - Weiterschauen: je Titel gewinnt der zuletzt gespeicherte Eintrag; entfernt bleibt entfernt,
     *   bis danach wieder geschaut wird.
     * - Merkliste: je Titel gewinnt die letzte Aktion (hinzugefügt oder entfernt).
     */
    fun merge(local: SyncState, remote: SyncState): SyncState {
        val a = sanitize(local)
        val b = sanitize(remote)

        val watched = (a.watched + b.watched).toSortedSet().toList()

        val progressRemoved = mergeRemoved(a.progressRemoved, b.progressRemoved)
        val newestProgress = LinkedHashMap<String, WatchProgressEntry>()
        for (entry in a.progress + b.progress) {
            val key = cleanSlug(entry.animeSlug)
            val current = newestProgress[key]
            if (current == null || isNewer(entry, current)) newestProgress[key] = entry
        }
        val progress = newestProgress
            .filter { (key, entry) -> entry.updatedAt > (progressRemoved[key] ?: Long.MIN_VALUE) }
            .values
            .sortedByDescending { it.updatedAt }
            .take(MAX_PROGRESS)

        val watchlistRemoved = mergeRemoved(a.watchlistRemoved, b.watchlistRemoved)
        val newestCards = LinkedHashMap<String, SyncWatchlistItem>()
        for (item in a.watchlist + b.watchlist) {
            val key = cleanSlug(item.slug)
            val current = newestCards[key]
            if (current == null || item.addedAt > current.addedAt) newestCards[key] = item
        }
        // Stabile Sortierung: Einträge ohne Zeitpunkt (von vor dem Abgleich) behalten ihre Reihenfolge
        val watchlist = newestCards
            .filter { (key, item) -> !watchlistRemoved.containsKey(key) || item.addedAt > watchlistRemoved.getValue(key) }
            .values
            .sortedByDescending { it.addedAt }

        return SyncState(
            watched = watched,
            progress = progress,
            progressRemoved = progressRemoved,
            watchlist = watchlist,
            watchlistRemoved = watchlistRemoved
        )
    }

    fun toJson(state: SyncState): String = gson.toJson(sanitize(state))

    /** Liest einen Stand; null, wenn das JSON kaputt ist. Fehlende Felder werden leer. */
    fun fromJson(json: String): SyncState? = runCatching {
        gson.fromJson(json, SyncState::class.java)?.let { sanitize(it) }
    }.getOrNull()

    /**
     * Gson füllt fehlende Felder mit null, auch in Nicht-null-Typen (alte Einträge, andere App-Versionen).
     * Hier wird alles in einen sauberen Stand gebracht, bevor damit gerechnet wird. Die Prüfungen laufen
     * über Parameter mit Fragezeichen-Typ, damit der Compiler sie nicht als überflüssig weglässt.
     */
    fun sanitize(state: SyncState): SyncState {
        val watched = items(state.watched)
            .mapNotNull { path -> path?.takeIf { it.isNotBlank() }?.let { AniWorldPaths.normalize(it) } }
        val progress = items(state.progress).mapNotNull { entry ->
            if (entry == null) return@mapNotNull null
            val slug = str(entry.animeSlug)
            val path = str(entry.episodePath)
            if (slug.isBlank() || path.isBlank()) return@mapNotNull null
            entry.copy(
                animeSlug = slug,
                animeTitle = str(entry.animeTitle),
                coverUrl = str(entry.coverUrl),
                seasonLabel = str(entry.seasonLabel),
                episodeTitle = str(entry.episodeTitle),
                episodePath = AniWorldPaths.normalize(path)
            )
        }
        val watchlist = items(state.watchlist).mapNotNull { item ->
            if (item == null || str(item.slug).isBlank()) return@mapNotNull null
            item.copy(
                title = str(item.title),
                coverUrl = str(item.coverUrl),
                genreOrSubtitle = str(item.genreOrSubtitle),
                rating = str(item.rating)
            )
        }
        return SyncState(
            version = FORMAT_VERSION,
            watched = watched,
            progress = progress,
            progressRemoved = cleanRemoved(state.progressRemoved),
            watchlist = watchlist,
            watchlistRemoved = cleanRemoved(state.watchlistRemoved)
        )
    }

    /** Gleiche Regeln wie die Karten selbst (z. B. "/anime/stream/x/staffel-1" -> "x"). */
    fun cleanSlug(raw: String): String = AnimeCard(slug = raw, title = "", coverUrl = "").cleanSlug

    private fun isNewer(candidate: WatchProgressEntry, current: WatchProgressEntry): Boolean = when {
        candidate.updatedAt != current.updatedAt -> candidate.updatedAt > current.updatedAt
        // Gleicher Zeitpunkt: fest nach Folge und Stelle entscheiden, damit beide Geräte dasselbe wählen
        candidate.episodePath != current.episodePath -> candidate.episodePath > current.episodePath
        candidate.positionMs != current.positionMs -> candidate.positionMs > current.positionMs
        // "Keine weitere Folge" kennt vielleicht nur eines der Geräte
        else -> candidate.completed && !current.completed
    }

    private fun mergeRemoved(a: Map<String, Long>, b: Map<String, Long>): Map<String, Long> {
        val merged = HashMap<String, Long>(a)
        for ((key, at) in b) merged[key] = maxOf(merged[key] ?: Long.MIN_VALUE, at)
        return merged.entries
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .take(MAX_REMOVED)
            .associateTo(LinkedHashMap()) { it.key to it.value }
    }

    private fun cleanRemoved(raw: Map<*, *>?): Map<String, Long> {
        if (raw == null) return emptyMap()
        val result = LinkedHashMap<String, Long>()
        for ((key, value) in raw) {
            val slug = (key as? String)?.takeIf { it.isNotBlank() } ?: continue
            val at = (value as? Number)?.toLong() ?: continue
            val clean = cleanSlug(slug)
            result[clean] = maxOf(result[clean] ?: Long.MIN_VALUE, at)
        }
        return result
    }

    private fun str(value: String?): String = value ?: ""

    private fun <T : Any> items(list: List<T>?): List<T?> = list ?: emptyList()
}
