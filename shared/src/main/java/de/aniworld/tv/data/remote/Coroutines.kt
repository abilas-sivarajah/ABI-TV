package de.aniworld.tv.data.remote

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Wie [runCatching], aber für ladenden Code: Wurde die Coroutine inzwischen abgebrochen (z. B. weil eine
 * andere Kategorie gewählt ist), endet sie hier. [runCatching] würde den Abbruch als normalen Fehler
 * behandeln, und das leere Ergebnis überschriebe dann die Daten der neuen Auswahl.
 */
suspend inline fun <T> catchingUnlessCancelled(block: () -> T): Result<T> {
    val result = runCatching(block)
    currentCoroutineContext().ensureActive()
    return result
}
