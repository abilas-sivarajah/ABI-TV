package de.aniworld.tv.data.remote

import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.AnimeDetail
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.SeasonLink
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.data.model.episodeLabel
import de.aniworld.tv.data.model.hasPlayableEpisodes
import de.aniworld.tv.data.model.nextAfter
import de.aniworld.tv.data.model.shownSeason
import de.aniworld.tv.platform.KeyValueStore
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Weiterschauen" nach einer zu Ende geschauten Folge. */
class ContinueWatchingTest {

    private fun path(season: Int, number: Int) = "/anime/x/staffel-$season/episode-$number"

    private fun episode(season: Int, number: Int) = EpisodeItem(
        number = number, seasonLabel = "$season", path = path(season, number),
        titleDe = "S${season}F$number", titleEn = "", languages = emptyList()
    )

    private val seasons = listOf(
        SeasonLink("Filme", "/anime/x/filme"),
        SeasonLink("1", "/anime/x/staffel-1"),
        SeasonLink("2", "/anime/x/staffel-2")
    )

    private fun detail(season: Int, count: Int) = AnimeDetail(
        slug = "x", title = "X", description = "", coverUrl = "", backdropUrl = "", years = "", ageRating = "",
        rating = "", genres = emptyList(), seasons = seasons, currentSeasonPath = "/anime/x/staffel-$season",
        episodes = (1..count).map { episode(season, it) }
    )

    /** Staffel 1 mit 3 Folgen (Seite ohne Staffelangabe), Staffel 2 mit 2 Folgen. */
    private val load: suspend (String, String?) -> AnimeDetail? = { _, seasonPath ->
        when (seasonPath) {
            null, "/anime/x/staffel-1" -> detail(1, 3)
            "/anime/x/staffel-2" -> detail(2, 2)
            else -> null
        }
    }

    private fun entry(season: Int, number: Int, fraction: Float, label: String = "$season") = WatchProgressEntry(
        animeSlug = "x", animeTitle = "X", coverUrl = "", seasonLabel = label, episodeNumber = number,
        episodeTitle = "", episodePath = path(season, number), preferredLangKey = 1,
        positionMs = (1_000_000 * fraction).toLong(), durationMs = 1_000_000, updatedAt = 5
    )

    @Test
    fun angefangeneFolgeBleibtStehen() = runBlocking {
        val started = entry(1, 2, 0.5f)
        assertEquals(started, TitlePreview.continueEntry(started, load))
    }

    @Test
    fun nachDerFolgeKommtDieNaechsteAuchInDerNaechstenStaffel() = runBlocking {
        val second = TitlePreview.continueEntry(entry(1, 1, 0.97f), load)
        assertEquals(path(1, 2), second.episodePath)
        assertEquals(0L, second.positionMs)
        assertTrue(second.canContinue)

        val nextSeason = TitlePreview.continueEntry(entry(1, 3, 0.97f), load)
        assertEquals(path(2, 1), nextSeason.episodePath)
        assertEquals("2", nextSeason.seasonLabel)

        // Die Folge steht nicht auf der zuerst geladenen Staffelseite
        assertEquals(path(2, 2), TitlePreview.continueEntry(entry(2, 1, 0.97f), load).episodePath)
    }

    @Test
    fun nachDerLetztenFolgeIstDieSerieFertig() = runBlocking {
        val done = TitlePreview.continueEntry(entry(2, 2, 0.97f), load)
        assertTrue(done.completed)
        assertFalse(done.canContinue)
        assertEquals(path(2, 2), done.episodePath)
    }

    @Test
    fun filmeUndLadefehlerLassenDenEintragWieErIst() = runBlocking {
        val film = entry(1, 1, 0.97f, label = "Film")
        assertEquals(film, TitlePreview.continueEntry(film, load))
        assertFalse(film.canContinue)

        val finished = entry(1, 1, 0.97f)
        assertEquals(finished, TitlePreview.continueEntry(finished) { _, _ -> null })
    }

    @Test
    fun speichernZeigtGleichAufDieNaechsteFolge() {
        LocalStorage.init(MemoryStore())
        LocalStorage.saveWatchProgress(entry(1, 1, 0.97f), next = episode(1, 2))

        val stored = LocalStorage.getProgressForAnime("x")!!
        assertEquals(path(1, 2), stored.episodePath)
        assertEquals(0L, stored.positionMs)
        assertTrue(LocalStorage.isEpisodeWatched(path(1, 1)))
        assertFalse(LocalStorage.isEpisodeWatched(path(1, 2)))

        // Mitten in der Folge zählt "next" nicht
        LocalStorage.saveWatchProgress(entry(1, 2, 0.4f), next = episode(1, 3))
        assertEquals(400_000L, LocalStorage.getSavedPositionForEpisode(path(1, 2)))

        // Letzte Folge zu Ende: nicht mehr unter "Weiterschauen", von vorne startbar
        LocalStorage.saveWatchProgress(entry(2, 2, 0.98f), isLast = true)
        assertFalse(LocalStorage.getProgressForAnime("x")!!.canContinue)
        assertEquals(0L, LocalStorage.getSavedPositionForEpisode(path(2, 2)))
    }

    @Test
    fun ohneNaechsteFolgeBleibtDerEintragBisErAlsFertigGilt() {
        LocalStorage.init(MemoryStore())
        LocalStorage.saveWatchProgress(entry(2, 2, 0.98f))
        val stored = LocalStorage.getProgressForAnime("x")!!
        assertTrue(stored.canContinue)
        LocalStorage.markCompleted(stored)
        assertFalse(LocalStorage.getProgressForAnime("x")!!.canContinue)
    }

    @Test
    fun beschriftungenOhneLeereStaffel() {
        assertEquals("S1 E4", episodeLabel("1", 4))
        assertEquals("Film 2", episodeLabel("Filme", 2))
        assertEquals("Film", episodeLabel("Film", 1))
        assertEquals("", episodeLabel("", 1))
    }

    @Test
    fun genauEineStaffelIstHervorgehoben() {
        assertEquals("2", detail(2, 2).shownSeason?.label)
        // Seite ohne passenden Staffelpfad: nach den geladenen Folgen, sonst die erste richtige Staffel
        assertEquals("2", detail(2, 2).copy(currentSeasonPath = "/anime/x").shownSeason?.label)
        assertEquals("1", detail(1, 0).copy(currentSeasonPath = "/anime/x").shownSeason?.label)
    }

    @Test
    fun zweistelligeStaffelnWerdenNichtVerwechselt() {
        // HD-Filme: Der Pfad ist nur die Staffelnummer
        val numbers = (1..12).map { SeasonLink("$it", "$it") }
        val base = detail(1, 0).copy(seasons = numbers)
        assertEquals("11", base.copy(currentSeasonPath = "11").shownSeason?.label)
        assertEquals("1", base.copy(currentSeasonPath = "1").shownSeason?.label)
        // Ganze Adressen passen weiterhin, auch mit Schrägstrich am Ende
        assertEquals("2", detail(2, 2).copy(currentSeasonPath = "https://aniworld.to/anime/x/staffel-2/").shownSeason?.label)
    }

    @Test
    fun nachDenFilmenKommtNichtStaffelEins() = runBlocking {
        assertNull(seasons.nextAfter("Filme"))
        assertEquals("2", seasons.nextAfter("1")?.label)
        assertNull(seasons.nextAfter("2"))
        assertNull(seasons.nextAfter("gibt es nicht"))

        val film = entry(0, 1, 0.97f, label = "Filme")
        val films = detail(0, 1).copy(currentSeasonPath = "/anime/x/filme")
        val done = TitlePreview.continueEntry(film) { _, path -> if (path == null) detail(1, 3) else films }
        assertTrue(done.completed)
        assertEquals(path(0, 1), done.episodePath)
    }

    @Test
    fun seitenOhneFolgenGeltenAlsNichtGeladen() {
        assertTrue(detail(1, 1).hasPlayableEpisodes)
        assertFalse(detail(1, 0).hasPlayableEpisodes)
        val empty = detail(1, 0).copy(episodes = listOf(episode(1, 1).copy(path = "hdfilme_direct:")))
        assertFalse(empty.hasPlayableEpisodes)
    }

    private class MemoryStore : KeyValueStore {
        private val values = HashMap<String, Any>()
        override fun getString(key: String, default: String?) = values[key] as? String ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
        override fun putInt(key: String, value: Int) { values[key] = value }
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun putLong(key: String, value: Long) { values[key] = value }
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, default: Set<String>) = values[key] as? Set<String> ?: default
        override fun putStringSet(key: String, value: Set<String>) { values[key] = value.toSet() }
    }
}
