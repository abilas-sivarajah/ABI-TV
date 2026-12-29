package de.aniworld.tv.data.remote

import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException

/** Verständlicher Text zu einem fehlgeschlagenen Laden – statt "Failed to connect to /[2606:…]:443". */
fun loadErrorMessage(error: Throwable): String {
    val causes = generateSequence(error) { it.cause }.take(5).toList()
    val status = causes.filterIsInstance<HttpStatusException>().firstOrNull()
    return when {
        status != null && status.code == 404 -> "Diese Seite gibt es nicht mehr (HTTP 404)."
        status != null -> "Die Seite ist gerade nicht erreichbar (HTTP ${status.code})."
        // InterruptedIOException: Zeitüberschreitung beim Verbinden oder Lesen
        causes.any { it is InterruptedIOException } -> "Die Seite antwortet nicht. Versuche es gleich nochmal."
        causes.any { it is UnknownHostException || it is SocketException } ->
            "Keine Verbindung. Prüfe die Internetverbindung und versuche es nochmal."
        else -> "Laden fehlgeschlagen. Versuche es gleich nochmal."
    }
}

/**
 * Für Seiten, bei denen 404 "hier ist nichts" heißt (hinter der letzten Seite, Suche ohne Treffer). Jeder
 * andere Fehler ist ein Ausfall und geht weiter, statt wie eine leere Liste auszusehen.
 */
internal inline fun <T> emptyOn404(load: () -> List<T>): List<T> = try {
    load()
} catch (e: HttpStatusException) {
    if (e.code == 404) emptyList() else throw e
}

/**
 * Ergebnisse mehrerer Quellen, die unabhängig voneinander ausfallen dürfen. Nur wenn gar nichts da ist und
 * mindestens eine Quelle ausgefallen ist, kommt deren Fehler weiter: Dann ist "nichts gefunden" nicht sicher.
 */
fun <T> List<Result<List<T>>>.orThrowIfNothingLoaded(): List<List<T>> {
    val lists = map { it.getOrDefault(emptyList()) }
    if (lists.all { it.isEmpty() }) firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
    return lists
}
