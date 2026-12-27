package de.aniworld.tv.data.remote

import java.util.concurrent.ConcurrentHashMap

/**
 * Zwischenspeicher, dessen Einträge nach [ttlMs] verfallen: Mehrfaches Öffnen lädt nicht jedes Mal neu,
 * neue Folgen erscheinen aber ohne Neustart der App.
 */
class TtlCache<V : Any>(
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val now: () -> Long = System::currentTimeMillis
) {
    private class Entry<V>(val value: V, val storedAt: Long)

    private val entries = ConcurrentHashMap<String, Entry<V>>()

    operator fun get(key: String): V? {
        val entry = entries[key] ?: return null
        // Auch bei zurückgestellter Uhr verfallen lassen, statt den Eintrag ewig zu behalten
        if (now() - entry.storedAt in 0 until ttlMs) return entry.value
        entries.remove(key, entry)
        return null
    }

    operator fun set(key: String, value: V) {
        entries[key] = Entry(value, now())
    }

    companion object {
        const val DEFAULT_TTL_MS = 15 * 60 * 1000L
    }
}
