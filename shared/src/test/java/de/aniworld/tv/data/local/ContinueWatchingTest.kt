package de.aniworld.tv.data.local

import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.platform.BrowserStreamHooks
import de.aniworld.tv.platform.KeyValueStore
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Weiterschauen": nach einer zu Ende geschauten Folge geht es mit der nächsten weiter, nicht mit derselben. */
class ContinueWatchingTest {

    @BeforeTest
    fun setUp() {
        LocalStorage.init(MemoryStore())
    }

    private fun entry(path: String, number: Int, positionMs: Long, durationMs: Long = 1_400_000, season: String = "1", slug: String = "one-piece") =
        WatchProgressEntry(
            animeSlug = slug, animeTitle = "One Piece", coverUrl = "", seasonLabel = season,
            episodeNumber = number, episodeTitle = "Folge $number", episodePath = path,
            preferredLangKey = 1, positionMs = positionMs, durationMs = durationMs, updatedAt = 1
        )

    private fun episode(path: String, number: Int) =
        EpisodeItem(number = number, seasonLabel = "1", path = path, titleDe = "", titleEn = "", languages = emptyList())

    @Test
    fun halbGeschauteFolgeBleibtMitStelle() {
        val ep5 = "/anime/one-piece/staffel-1/episode-5"
        LocalStorage.saveWatchProgress(entry(ep5, 5, positionMs = 600_000), nextEpisode = episode("/anime/one-piece/staffel-1/episode-6", 6))

        val saved = LocalStorage.getProgressForAnime("one-piece")!!
        assertEquals(ep5, saved.episodePath)
        assertEquals(600_000, LocalStorage.getSavedPositionForEpisode(ep5))
        assertFalse(LocalStorage.isEpisodeWatched(ep5))
    }

    @Test
    fun imAbspannBeendetGehtEsMitDerNaechstenFolgeWeiter() {
        val ep5 = "/anime/one-piece/staffel-1/episode-5"
        val ep6 = "/anime/one-piece/staffel-1/episode-6"
        LocalStorage.saveWatchProgress(entry(ep5, 5, positionMs = 1_350_000), nextEpisode = episode(ep6, 6))

        val saved = LocalStorage.getProgressForAnime("one-piece")!!
        assertEquals(ep6, saved.episodePath)
        assertEquals(6, saved.episodeNumber)
        assertTrue(saved.isUpNext)
        assertEquals(0, LocalStorage.getSavedPositionForEpisode(ep6))
        assertTrue(LocalStorage.isEpisodeWatched(ep5))
        assertEquals(1, LocalStorage.progressFlow.value.size)
    }

    @Test
    fun letzteFolgeOhneNachfolgerBleibtUndStartetVonVorn() {
        val ep12 = "/anime/one-piece/staffel-1/episode-12"
        LocalStorage.saveWatchProgress(entry(ep12, 12, positionMs = 1_390_000), nextEpisode = null)

        assertEquals(ep12, LocalStorage.getProgressForAnime("one-piece")!!.episodePath)
        assertEquals(0, LocalStorage.getSavedPositionForEpisode(ep12))
        assertTrue(LocalStorage.isEpisodeWatched(ep12))
    }

    @Test
    fun fertigerFilmFaelltAusWeiterschauen() {
        val film = "filmpalast:/stream/dune"
        LocalStorage.saveWatchProgress(entry(film, 1, positionMs = 3_000_000, durationMs = 3_100_000, season = "Film", slug = "filmpalast:/stream/dune"))

        assertNull(LocalStorage.getProgressForAnime("filmpalast:/stream/dune"))
        assertTrue(LocalStorage.isEpisodeWatched(film))
    }

    @Test
    fun entfernenAusWeiterschauen() {
        LocalStorage.saveWatchProgress(entry("/anime/one-piece/staffel-1/episode-2", 2, positionMs = 100_000))
        LocalStorage.removeFromContinueWatching("one-piece")
        assertTrue(LocalStorage.progressFlow.value.isEmpty())
    }

    @Test
    fun kurzangabeDerFolge() {
        assertEquals("S2 E7", entry("/x", 7, positionMs = 0, season = "2").episodeLabel)
        assertEquals("Film", entry("/x", 1, positionMs = 0, season = "Film").episodeLabel)
        assertEquals("Film 3", entry("/x", 3, positionMs = 0, season = "Filme").episodeLabel)
    }

    @Test
    fun werbefilterTrifftNurEchteWerbeAdressen() {
        assertTrue(BrowserStreamHooks.isMediaStreamUrl("https://cdn.example.com/download/video.mp4"))
        assertTrue(BrowserStreamHooks.isMediaStreamUrl("https://s3.dropload.io/upload/abc.mp4?token=1"))
        assertTrue(BrowserStreamHooks.isMediaStreamUrl("https://head-cdn.example.com/master.m3u8"))
        assertFalse(BrowserStreamHooks.isMediaStreamUrl("https://example.com/ads/clip.mp4"))
        assertFalse(BrowserStreamHooks.isMediaStreamUrl("https://ad.doubleclick.net/video.mp4"))
        assertFalse(BrowserStreamHooks.isMediaStreamUrl("https://example.com/media/preroll-15s.mp4"))
        assertFalse(BrowserStreamHooks.isMediaStreamUrl("https://example.com/thumb/video.mp4"))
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
