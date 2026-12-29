package de.aniworld.tv.data.remote

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jsoup.Jsoup
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LoadingTest {

    @Test
    fun abgebrochenesLadenSchreibtKeinErgebnisMehr() = runBlocking {
        var wrote = false
        val never = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            catchingUnlessCancelled { never.await() }
            wrote = true
        }
        job.cancel()
        job.join()
        assertFalse(wrote)
    }

    @Test
    fun fehlerUndZeitueberschreitungBleibenEinErgebnis() = runBlocking {
        assertTrue(catchingUnlessCancelled { throw IOException("x") }.isFailure)
        val timedOut = catchingUnlessCancelled { withTimeout(20) { delay(5_000) } }
        assertTrue(timedOut.exceptionOrNull() is TimeoutCancellationException)
        assertEquals(1, catchingUnlessCancelled { 1 }.getOrNull())
    }

    @Test
    fun ausfaelleSehenNichtWieLeereListenAus() {
        assertEquals(emptyList(), emptyOn404<Int> { throw HttpStatusException(404, "https://x") })
        assertEquals(503, assertFailsWith<HttpStatusException> { emptyOn404<Int> { throw HttpStatusException(503, "https://x") } }.code)

        val offline = Result.failure<List<Int>>(IOException("offline"))
        // Eine Quelle reicht; ohne Treffer und mit einem Ausfall ist "nichts gefunden" aber nicht sicher
        assertEquals(listOf(listOf(1), emptyList()), listOf(Result.success(listOf(1)), offline).orThrowIfNothingLoaded())
        assertEquals(listOf(emptyList(), emptyList()), listOf(Result.success(emptyList<Int>()), Result.success(emptyList())).orThrowIfNothingLoaded())
        assertFailsWith<IOException> { listOf(Result.success(emptyList()), offline).orThrowIfNothingLoaded() }
    }

    @Test
    fun fehlertexteNennenKeineAdressen() {
        val connect = ConnectException("Failed to connect to /[2606:4700::1]:443")
        assertEquals("Keine Verbindung. Prüfe die Internetverbindung und versuche es nochmal.", loadErrorMessage(connect))
        assertEquals(loadErrorMessage(connect), loadErrorMessage(IOException("außen", UnknownHostException("aniworld.to"))))
        assertEquals("Die Seite antwortet nicht. Versuche es gleich nochmal.", loadErrorMessage(SocketTimeoutException()))
        assertEquals("Die Seite ist gerade nicht erreichbar (HTTP 503).", loadErrorMessage(HttpStatusException(503, "https://aniworld.to/x")))
    }

    @Test
    fun listenzeilenDerStartseiteBekommenTitelUndGenre() {
        val html = """
            <ul class="v2-shelf__track" aria-label="Neu auf AniWorld"><li>
                <a href="/anime/cosmic-princess-kaguya" class="v2-row">
                    <picture><img src="/media/images/channel/mobile/cosmic?format=jpg" alt=""></picture>
                    <span class="v2-row__title">Cosmic Princess Kaguya!</span>
                    <span class="v2-row__meta">Abenteuer</span>
                </a>
            </li></ul>
        """.trimIndent()
        val card = AniWorldScraper.parseHomeSections(Jsoup.parse(html, HttpClient.BASE_URL)).single().items.single()
        assertEquals("Cosmic Princess Kaguya!", card.title)
        assertEquals("Abenteuer", card.genreOrSubtitle)
    }

    @Test
    fun dramaUntertitelSindDeutschUndKurz() {
        assertEquals("Folge 12", KissAsianScraper.cardSubtitle("Drama", "Ep 12"))
        assertEquals("Abgeschlossen", KissAsianScraper.cardSubtitle("Drama", "Completed"))
        assertEquals("Film • Abgeschlossen", KissAsianScraper.cardSubtitle("Movie", "Completed"))
        assertEquals("Drama", KissAsianScraper.cardSubtitle("", ""))
    }
}
