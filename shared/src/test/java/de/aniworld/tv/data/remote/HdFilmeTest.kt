package de.aniworld.tv.data.remote

import de.aniworld.tv.data.model.AnimeCard
import org.jsoup.Jsoup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Prüft den Scraper gegen Ausschnitte der neuen HD-Filme-Seite (hd-filme.stream). */
class HdFilmeTest {

    private fun doc(html: String) = Jsoup.parse(html, HdFilmeScraper.BASE_URL)

    @Test
    fun kartenVonFilmenUndSerien() {
        val cards = HdFilmeScraper.parseCards(
            doc(
                """
                <a class="iconbtn" href="/filme1">Filme</a>
                <a href="/filme1/603-matrix-stream">Weiter</a>
                <div class="grid">
                    <a class="cv" href="/filme1/603-matrix-stream" title="Matrix" data-id="4736">
                        <div class="cv-art"><img src="https://img.hd-filme.stream/t/p/w342/m.jpg" alt="Matrix"/><span class="rate">★ <!-- -->8,7</span></div>
                        <div class="cv-t">Matrix</div><div class="cv-m">1999</div>
                    </a>
                    <a class="cv" href="/serie/1396-breaking-bad-stream" title="Breaking Bad" data-id="36966">
                        <div class="cv-art"><img src="/t/p/w342/b.jpg" alt="Breaking Bad"/><span class="tag-serie">Serie</span></div>
                        <div class="cv-t">Breaking Bad</div><div class="cv-m">Serie</div>
                    </a>
                    <a class="cv" href="/filme1/603-matrix-stream" title="Matrix"><div class="cv-t">Matrix</div></a>
                </div>
                """
            )
        )
        assertEquals(listOf("hdfilme:/filme1/603-matrix-stream", "hdfilme:/serie/1396-breaking-bad-stream"), cards.map { it.slug })
        assertEquals("Matrix", cards[0].title)
        assertEquals("1999 • Deutsch", cards[0].genreOrSubtitle)
        assertEquals("https://img.hd-filme.stream/t/p/w342/m.jpg", cards[0].coverUrl)
        assertEquals("https://hd-filme.stream/t/p/w342/b.jpg", cards[1].coverUrl)
    }

    private fun titlePage(type: String, title: String, player: String) = HdFilmeScraper.parseTitlePage(
        """
        <html><head><title>$title (1999) Kostenlos Stream Online | HDfilme</title>
        <meta property="og:image" content="https://img.hd-filme.stream/t/p/w1280/gross.jpg">
        <script type="application/ld+json">{"@type":"BreadcrumbList","itemListElement":[]}</script>
        <script type="application/ld+json">{"@type":"$type","name":"$title","description":"Worum es geht.","image":"https://img.hd-filme.stream/t/p/w500/cover.jpg"}</script>
        </head><body>
        <a href="/genre/horror">Horror</a>
        <h1 class="dh1">$title</h1>
        <p class="dmeta"><a href="/genre/action">Action</a> <a href="/genre/science-fiction">Science Fiction</a><a href="/land/usa">USA</a></p>
        <script>self.__next_f.push([1,"$player"])</script>
        </body></html>
        """
    )

    @Test
    fun filmseiteLiefertPlayerUndAngaben() {
        val page = titlePage(
            "Movie", "1984 (Remake)",
            """{\"src\":\"https://devideosrc.co/custom/movie/tt0133093\",\"titolo\":\"x\"}],{\"imdb\":\"tt0133093\"}"""
        )
        assertEquals("https://devideosrc.co/custom/movie/tt0133093", page.movieEmbed)
        assertNull(page.seriesImdb, "Auch Filmseiten nennen die IMDb-Nummer")
        assertEquals("1984 (Remake)", page.title)
        assertEquals("1999", page.year)
        assertEquals("Worum es geht.", page.description)
        assertEquals(listOf("Action", "Science Fiction"), page.genres)
        assertEquals("https://img.hd-filme.stream/t/p/w500/cover.jpg", page.coverUrl)
        assertEquals("https://img.hd-filme.stream/t/p/w1280/gross.jpg", page.backdropUrl)
    }

    @Test
    fun serienseiteLiefertDieImdbNummer() {
        val page = titlePage("TVSeries", "Breaking Bad", """{\"iniziale\":{\"mediaId\":36966,\"imdb\":\"tt0903747\",\"base\":\"/serie/x\"}}""")
        assertEquals("tt0903747", page.seriesImdb)
        assertNull(page.movieEmbed)
    }

    @Test
    fun nochNichtErschieneneFolgenFehlen() {
        val serial = doc(
            """
            <div class="_grp active" data-season="1">
                <div class="_ep active " data-season="1" data-episode="1"><div class="_ept">Der Anfang</div><div class="_epd">Es geht los.</div></div>
                <div class="_ep  " data-season="1" data-episode="2"><div class="_ept"></div></div>
                <div class="_ep  no-link" data-season="1" data-episode="3"><div class="_ept">Folge 3</div></div>
            </div>
            <div class="_grp" data-season="2"><div class="_ep  " data-season="2" data-episode="1"><div class="_ept">Weiter</div></div></div>
            """
        )
        val first = HdFilmeScraper.parseSeriesEpisodes(serial, "tt1", "1")
        assertEquals(listOf("hdfilme_tv:tt1:1:1", "hdfilme_tv:tt1:1:2"), first.map { it.path })
        assertEquals(listOf("Der Anfang", "Folge 2"), first.map { it.titleDe })
        assertEquals(listOf("hdfilme_tv:tt1:2:1"), HdFilmeScraper.parseSeriesEpisodes(serial, "tt1", "2").map { it.path })
    }

    /** Gespeicherte Titel behalten ihren Slug, egal unter welcher Adresse die Seite gerade läuft. */
    @Test
    fun adressenAllerDomainsGebenDenselbenSlug() {
        val slug = "hdfilme:/filme1/39122-batman-stream.html"
        for (address in listOf(slug, "https://hd-filme.one/filme1/39122-batman-stream.html", "https://hd-filme.stream/filme1/39122-batman-stream.html")) {
            val card = AnimeCard(slug = address, title = "Batman", coverUrl = "")
            assertTrue(card.isHdFilme, address)
            assertEquals(slug, card.cleanSlug)
        }
        assertFalse(HdFilmeScraper.isHdFilmeSlug("/anime/stream/hd-filme-x"))
        assertFalse(HdFilmeScraper.isHdFilmeSlug("filmpalast:/stream/matrix"))
    }
}
