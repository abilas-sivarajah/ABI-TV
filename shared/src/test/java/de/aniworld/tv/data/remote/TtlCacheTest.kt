package de.aniworld.tv.data.remote

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TtlCacheTest {

    @Test
    fun eintragVerfaelltNachAblauf() {
        var now = 0L
        val cache = TtlCache<String>(ttlMs = 1_000) { now }
        cache["a"] = "alt"
        now = 999
        assertEquals("alt", cache["a"])
        now = 1_000
        assertNull(cache["a"])
        cache["a"] = "neu"
        assertEquals("neu", cache["a"])
    }
}
