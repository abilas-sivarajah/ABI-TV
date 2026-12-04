package de.aniworld.tv.data.remote

import com.google.gson.Gson
import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.AniWorldPaths
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.platform.KeyValueStore
import org.jsoup.Jsoup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Prüft den Scraper gegen Ausschnitte der neuen AniWorld-Seite (v2) – gleiche Fälle wie `testAniWorldV2Parsing` auf dem iPhone. */
class AniWorldV2Test {

    private fun doc(html: String) = Jsoup.parse(html, HttpClient.BASE_URL)

    @Test
    fun startseiteLiestRegaleUndUeberspringtTagesUndWochenListe() {
        val html = """
            <ul class="v2-shelf__track" aria-label="Angesagt – Aktuell">
                <li class="v2-shelf__item">
                    <a href="/anime/overgeared" class="v2-poster v2-poster--ranked">
                        <img src="/media/images/channel/mobile/overgeared?format=jpg" alt="">
                        <span class="v2-poster__title" title="Overgeared"><span class="visually-hidden">1. </span>Overgeared</span>
                    </a>
                </li>
            </ul>
            <ul class="v2-shelf__track" aria-label="Angesagt – Heute">
                <li><a href="/anime/skip-me" class="v2-poster"><img src="/media/images/channel/mobile/x?format=jpg"><span class="v2-poster__title" title="Skip">Skip</span></a></li>
            </ul>
            <ul class="v2-shelf__track" aria-label="Neu auf AniWorld">
                <li>
                    <a href="/anime/false-memory" class="v2-poster">
                        <img data-src="/media/images/channel/desktop/false-memory?format=jpg" src="data:image/gif;base64,R0lGODlhAQABAIAAAP///wAAACH5BAEAAAAALAAAAAABAAEAAAICRAEAOw==" alt="False Memory">
                        <span class="v2-poster__title" title="False Memory">False Memory</span>
                        <span class="v2-poster__sub">Actiondrama</span>
                    </a>
                </li>
            </ul>
        """.trimIndent()

        val sections = AniWorldScraper.parseHomeSections(doc(html))
        assertEquals(listOf("🔥 Angesagt", "✨ Neu auf AniWorld"), sections.map { it.title })
        assertEquals("overgeared", sections[0].items.first().slug)
        assertEquals("Overgeared", sections[0].items.first().title)
        assertEquals("https://aniworld.to/media/images/channel/desktop/false-memory?format=jpg", sections[1].items.first().coverUrl)
        assertEquals("Actiondrama", sections[1].items.first().genreOrSubtitle)
    }

    @Test
    fun karteBekommtKeinFremdesBildAusDerListe() {
        // Zwei Titel ohne eigenes Bild im selben Element: das Bild darf keinem der beiden zugeordnet werden
        val shared = """
            <ul><li>
                <a href="/anime/a">A</a>
                <a href="/anime/b">B</a>
                <img src="/media/images/channel/mobile/a">
            </li></ul>
        """.trimIndent()
        assertTrue(AniWorldScraper.parseCoverListItems(doc(shared)).isEmpty())

        // Bild neben genau einem Titel (auch mit zweitem Link auf denselben Titel) darf übernommen werden
        val single = """
            <div class="card">
                <img src="/media/images/channel/mobile/x">
                <a href="/anime/x">X</a>
                <a href="/anime/x/staffel-1">Staffel 1</a>
            </div>
        """.trimIndent()
        val cards = AniWorldScraper.parseCoverListItems(doc(single))
        assertEquals(listOf("x"), cards.map { it.slug })
        assertEquals("https://aniworld.to/media/images/channel/mobile/x", cards[0].coverUrl)
    }

    @Test
    fun detailseiteMitStaffelnUndFolgen() {
        val html = """
            <html>
            <head><meta property="og:image" content="https://aniworld.to/media/images/backdrop/orig/one-piece"></head>
            <body>
            <img data-src="/media/images/channel/desktop/one-piece?format=jpg" src="data:image/gif;base64,AAA" alt="One Piece">
            <h1 class="series-hero__title fw-bold">One Piece</h1>
            <p class="series-hero__meta"><a href="/jahr/1999">1999</a> – <a href="/jahr/2026">2026</a> · FSK 16</p>
            <span class="series-hero__likes"><span aria-hidden="true">95 % (28.887)</span></span>
            <div class="series-hero__genres"><a href="/genre/action">Action</a><a href="/genre/abenteuer">Abenteuer</a></div>
            <p class="series-desc"><span data-desc-body>Reichtum, Macht und Ruhm.</span></p>
            <a href="/anime/one-piece/staffel-0" data-season-pill="0">Filme</a>
            <a href="/anime/one-piece/staffel-1" class="is-current" aria-current="page" data-season-pill="1">1</a>
            <table><tbody>
                <tr class="episode-row" onclick="window.location='/anime/one-piece/staffel-1/episode-1'">
                    <th class="episode-number-cell">1</th>
                    <td><strong class="episode-title-ger">Hier kommt Ruffy!</strong><span class="episode-title-eng">I'm Luffy!</span></td>
                    <td class="episode-language-cell">
                        <span class="lang-chip lang-chip--dub"><svg title="Deutsch"><use href="#icon-flag-german"></use></svg><span class="lang-chip__txt">DUB</span></span>
                        <span class="lang-chip lang-chip--sub"><svg title="Deutsch"><use href="#icon-flag-german"></use></svg><span class="lang-chip__txt">SUB</span></span>
                        <span class="lang-chip lang-chip--sub"><svg title="Englisch"><use href="#icon-flag-english"></use></svg><span class="lang-chip__txt">SUB</span></span>
                    </td>
                </tr>
            </tbody></table>
            </body></html>
        """.trimIndent()

        val detail = AniWorldScraper.parseAnimeDetail("one-piece", "/anime/one-piece", doc(html))
        assertEquals("One Piece", detail.title)
        assertEquals("Reichtum, Macht und Ruhm.", detail.description)
        assertEquals("https://aniworld.to/media/images/channel/desktop/one-piece?format=jpg", detail.coverUrl)
        assertEquals("https://aniworld.to/media/images/backdrop/orig/one-piece", detail.backdropUrl)
        assertEquals("1999 – 2026", detail.years)
        assertEquals("FSK 16", detail.ageRating)
        assertEquals("95 % (28.887)", detail.rating)
        assertEquals(listOf("Action", "Abenteuer"), detail.genres)
        assertEquals(2, detail.seasons.size)
        assertTrue(detail.seasons[0].isMovies)
        assertEquals(1, detail.episodes.size)
        assertEquals("1", detail.episodes[0].seasonLabel)
        assertEquals("/anime/one-piece/staffel-1/episode-1", detail.episodes[0].path)
        assertEquals(listOf(LanguageOption.GER_DUB, LanguageOption.GER_SUB, LanguageOption.ENG_SUB), detail.episodes[0].languages)
    }

    @Test
    fun hosterAusButtonsUndAnderenElementen() {
        val html = """
            <button type="button" class="link-box" data-play-url="/r?t=abc" data-provider-name="Filemoon" data-language-id="3"></button>
            <button type="button" class="link-box" data-play-url="/r?t=xyz" data-provider-name="VOE" data-language-id="1"></button>
            <a class="hb-item" data-play-url="/r?t=vid&amp;x=1" data-provider-name="" data-language-id="2"><span class="hb-item__text">Vidmoly</span></a>
            <div data-play-url="/r?t=ohne-namen"></div>
        """.trimIndent()

        val hosters = AniWorldScraper.parseEpisodeHosters(doc(html))
        assertEquals(listOf("VOE", "Vidmoly", "Filemoon"), hosters.map { it.hosterName })
        assertEquals(LanguageOption.GER_DUB, hosters[0].language)
        assertEquals("/r?t=xyz", hosters[0].redirectPath)
        assertEquals(LanguageOption.ENG_SUB, hosters[1].language)
        assertEquals("/r?t=vid&x=1", hosters[1].redirectPath)
        assertEquals(LanguageOption.GER_SUB, hosters[2].language)
    }

    @Test
    fun altePfadeWerdenAufNeuesSchemaUmgeschrieben() {
        assertEquals("/anime/one-piece/staffel-1/episode-5", AniWorldPaths.normalize("/anime/stream/one-piece/staffel-1/episode-5"))
        assertEquals("https://aniworld.to/anime/one-piece/staffel-2", AniWorldPaths.normalize("https://aniworld.to/anime/stream/one-piece/staffel-2"))
        assertEquals("/anime/one-piece/staffel-0/episode-3", AniWorldPaths.normalize("/anime/stream/one-piece/filme/film-3"))
        assertEquals("/anime/one-piece/staffel-0", AniWorldPaths.normalize("/anime/stream/one-piece/filme"))
        // Neue Pfade und andere Quellen bleiben unverändert
        assertEquals("/anime/one-piece/staffel-1/episode-5", AniWorldPaths.normalize("/anime/one-piece/staffel-1/episode-5"))
        assertEquals("/serie/stream/the-office/staffel-1/episode-1", AniWorldPaths.normalize("/serie/stream/the-office/staffel-1/episode-1"))
        assertEquals("sto_/serie/x", AniWorldPaths.normalize("sto_/serie/x"))
    }

    @Test
    fun gespeicherteFolgenUeberlebenDieUmstellung() {
        val store = MemoryStore()
        val oldPath = "/anime/stream/one-piece/staffel-1/episode-5"
        val newPath = "/anime/one-piece/staffel-1/episode-5"
        store.putStringSet("watched_episodes_v1", setOf(oldPath, "/serie/stream/x/staffel-1/episode-1"))
        store.putString(
            "progress_v1",
            Gson().toJson(
                listOf(
                    WatchProgressEntry(
                        animeSlug = "one-piece", animeTitle = "One Piece", coverUrl = "", seasonLabel = "1",
                        episodeNumber = 6, episodeTitle = "", episodePath = "/anime/stream/one-piece/staffel-1/episode-6",
                        preferredLangKey = 1, positionMs = 60_000, durationMs = 1_400_000, updatedAt = 1
                    )
                )
            )
        )

        LocalStorage.init(store)

        assertTrue(LocalStorage.isEpisodeWatched(newPath))
        assertTrue(LocalStorage.isEpisodeWatched(oldPath))
        assertTrue(newPath in LocalStorage.watchedEpisodesFlow.value)
        assertFalse(oldPath in store.getStringSet("watched_episodes_v1", emptySet()))
        assertTrue("/serie/stream/x/staffel-1/episode-1" in store.getStringSet("watched_episodes_v1", emptySet()))
        assertEquals(60_000, LocalStorage.getSavedPositionForEpisode("/anime/one-piece/staffel-1/episode-6"))
        assertEquals("/anime/one-piece/staffel-1/episode-6", LocalStorage.progressFlow.value.single().episodePath)
        assertTrue(store.getString("progress_v1", null)!!.contains("/anime/one-piece/staffel-1/episode-6"))

        // Neu gespeicherte Einträge mit altem Pfad landen ebenfalls im neuen Schema
        LocalStorage.markEpisodeWatched("/anime/stream/one-piece/staffel-1/episode-7")
        assertTrue("/anime/one-piece/staffel-1/episode-7" in LocalStorage.watchedEpisodesFlow.value)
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
