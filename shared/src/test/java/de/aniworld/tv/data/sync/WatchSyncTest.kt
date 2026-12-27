package de.aniworld.tv.data.sync

import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.platform.KeyValueStore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WatchSyncTest {

    private fun progress(slug: String, episode: Int, updatedAt: Long, positionMs: Long = 600_000) = WatchProgressEntry(
        animeSlug = slug, animeTitle = slug, coverUrl = "", seasonLabel = "1", episodeNumber = episode,
        episodeTitle = "Folge $episode", episodePath = "/anime/$slug/staffel-1/episode-$episode",
        preferredLangKey = 1, positionMs = positionMs, durationMs = 1_400_000, updatedAt = updatedAt
    )

    private fun item(slug: String, addedAt: Long) = SyncWatchlistItem(slug = slug, title = slug, addedAt = addedAt)

    @Test
    fun fertigGeschauteSerieBleibtAufBeidenGeraetenFertig() {
        val open = SyncState(progress = listOf(progress("a", 12, updatedAt = 10)))
        val done = SyncState(progress = listOf(progress("a", 12, updatedAt = 10).copy(completed = true)))

        assertTrue(WatchSync.merge(open, done).progress.single().completed)
        assertTrue(WatchSync.merge(done, open).progress.single().completed)
    }

    @Test
    fun neuereFolgeVomPcErscheintAufDemHandy() {
        val phone = SyncState(
            watched = (1..4).map { "/anime/solo-leveling/staffel-1/episode-$it" },
            progress = listOf(progress("solo-leveling", 5, updatedAt = 1_000))
        )
        val pc = SyncState(
            watched = (1..6).map { "/anime/solo-leveling/staffel-1/episode-$it" },
            progress = listOf(progress("solo-leveling", 7, updatedAt = 2_000))
        )

        val merged = WatchSync.merge(phone, pc)

        assertEquals(7, merged.progress.single().episodeNumber)
        assertEquals((1..6).map { "/anime/solo-leveling/staffel-1/episode-$it" }.toSet(), merged.watched.toSet())
    }

    @Test
    fun zusammenfuehrenIstStabilUndUnabhaengigVomZuerstAbgleichendenGeraet() {
        val a = SyncState(
            watched = listOf("/anime/a/staffel-1/episode-1"),
            progress = listOf(progress("a", 1, 10), progress("b", 3, 30)),
            watchlist = listOf(item("x", 5), item("y", 0)),
            watchlistRemoved = mapOf("z" to 7)
        )
        val b = SyncState(
            watched = listOf("/anime/b/staffel-1/episode-2"),
            progress = listOf(progress("a", 2, 20)),
            watchlist = listOf(item("z", 3), item("w", 9)),
            progressRemoved = mapOf("b" to 25)
        )

        val ab = WatchSync.merge(a, b)
        val ba = WatchSync.merge(b, a)

        assertEquals(ab.watched, ba.watched)
        assertEquals(ab.progress, ba.progress)
        assertEquals(ab.progressRemoved, ba.progressRemoved)
        assertEquals(ab.watchlistRemoved, ba.watchlistRemoved)
        assertEquals(ab.watchlist.map { it.slug }.toSet(), ba.watchlist.map { it.slug }.toSet())
        // Zweimal zusammenführen ändert nichts mehr
        assertEquals(ab, WatchSync.merge(ab, b))
        assertEquals(ab, WatchSync.merge(ab, ab))
    }

    @Test
    fun merklisteLetzteAktionGewinnt() {
        // Am Handy entfernt (Zeit 50), am PC noch vom Hinzufügen (Zeit 10) drauf
        val phone = SyncState(watchlistRemoved = mapOf("frieren" to 50))
        val pc = SyncState(watchlist = listOf(item("frieren", 10)))
        assertTrue(WatchSync.merge(phone, pc).watchlist.isEmpty())

        // Danach am PC erneut hinzugefügt (Zeit 60): wieder drauf
        val readded = SyncState(watchlist = listOf(item("frieren", 60)))
        assertEquals(listOf("frieren"), WatchSync.merge(phone, readded).watchlist.map { it.slug })

        // Einträge von vor dem Abgleich (ohne Zeitpunkt) werden zusammengelegt, ein Entfernen gilt auch für sie
        val oldPhone = SyncState(watchlist = listOf(item("a", 0), item("b", 0)))
        val oldPc = SyncState(watchlist = listOf(item("b", 0), item("c", 0)), watchlistRemoved = mapOf("a" to 1))
        assertEquals(listOf("b", "c"), WatchSync.merge(oldPhone, oldPc).watchlist.map { it.slug })
    }

    @Test
    fun ausWeiterschauenEntferntBleibtEntferntBisWiederGeschautWird() {
        val phone = SyncState(progressRemoved = mapOf("one-piece" to 100))
        val pcOld = SyncState(progress = listOf(progress("one-piece", 3, updatedAt = 90)))
        assertTrue(WatchSync.merge(phone, pcOld).progress.isEmpty())

        val pcNew = SyncState(progress = listOf(progress("one-piece", 4, updatedAt = 110)))
        assertEquals(4, WatchSync.merge(phone, pcNew).progress.single().episodeNumber)
    }

    @Test
    fun jsonVertraegtFehlendeFelderUndAltePfade() {
        val json = """
            {"watched":["/anime/stream/one-piece/staffel-1/episode-5", null, ""],
             "progress":[{"animeSlug":"one-piece","episodePath":"/anime/stream/one-piece/staffel-1/episode-6","positionMs":5,"updatedAt":9},
                         {"animeTitle":"ohne Slug"}],
             "watchlist":[{"slug":"frieren"},{"title":"ohne Slug"}],
             "watchlistRemoved":{"x":3}}
        """.trimIndent()

        val state = assertNotNull(WatchSync.fromJson(json))

        assertEquals(listOf("/anime/one-piece/staffel-1/episode-5"), state.watched)
        val entry = state.progress.single()
        assertEquals("/anime/one-piece/staffel-1/episode-6", entry.episodePath)
        assertEquals("", entry.animeTitle)
        assertEquals(listOf("frieren"), state.watchlist.map { it.slug })
        assertEquals(mapOf("x" to 3L), state.watchlistRemoved)
        assertEquals(state, WatchSync.fromJson(WatchSync.toJson(state)))
    }

    @Test
    fun zweiGeraeteHabenNachDemAbgleichDenselbenStand() = runBlocking {
        // Handy: Merkliste und eine Folge
        val phoneStore = MemoryStore()
        LocalStorage.init(phoneStore)
        LocalStorage.toggleWatchlist(AnimeCard(slug = "frieren", title = "Frieren", coverUrl = ""))
        LocalStorage.saveWatchProgress(progress("solo-leveling", 5, updatedAt = 1_000))
        val phoneState = LocalStorage.exportSyncState()

        // PC: weiter geschaut, anderer Titel auf der Merkliste
        val pcStore = MemoryStore()
        LocalStorage.init(pcStore)
        LocalStorage.toggleWatchlist(AnimeCard(slug = "dune", title = "Dune", coverUrl = ""))
        LocalStorage.saveWatchProgress(progress("solo-leveling", 7, updatedAt = 2_000, positionMs = 1_300_000))

        // Abgleich darf weder die Letterboxd-Liste noch einen neuen Abgleich auslösen
        val additions = mutableListOf<AnimeCard>()
        var edits = 0
        val watchers = listOf(
            launch(start = CoroutineStart.UNDISPATCHED) { LocalStorage.watchlistAdditions.collect { additions += it } },
            launch(start = CoroutineStart.UNDISPATCHED) { LocalStorage.localEdits.collect { edits++ } }
        )
        val merged = LocalStorage.applySyncState(phoneState)
        yield()
        watchers.forEach { it.cancel() }
        assertTrue(additions.isEmpty())
        assertEquals(0, edits)

        assertEquals(7, LocalStorage.getProgressForAnime("solo-leveling")?.episodeNumber)
        assertTrue(LocalStorage.isEpisodeWatched("/anime/solo-leveling/staffel-1/episode-7"))
        assertEquals(setOf("frieren", "dune"), LocalStorage.watchlistFlow.value.map { it.slug }.toSet())

        // Das Handy übernimmt die Antwort: danach sind beide Stände gleich
        LocalStorage.init(phoneStore)
        val phoneAfter = LocalStorage.applySyncState(merged)
        assertEquals(merged.watched, phoneAfter.watched)
        assertEquals(merged.progress, phoneAfter.progress)
        assertEquals(merged.watchlist.map { it.slug }.toSet(), phoneAfter.watchlist.map { it.slug }.toSet())
        assertEquals(7, LocalStorage.getProgressForAnime("solo-leveling")?.episodeNumber)

        // Am Handy entfernen und erneut abgleichen: auch am PC weg
        LocalStorage.toggleWatchlist(AnimeCard(slug = "dune", title = "Dune", coverUrl = ""))
        val phoneRemoved = LocalStorage.exportSyncState()
        LocalStorage.init(pcStore)
        LocalStorage.applySyncState(phoneRemoved)
        assertEquals(listOf("frieren"), LocalStorage.watchlistFlow.value.map { it.slug })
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
