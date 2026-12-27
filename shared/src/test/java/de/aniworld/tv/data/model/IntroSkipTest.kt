package de.aniworld.tv.data.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IntroSkipTest {

    private val skip = IntroSkip("folge-1", targetMs = 145_000, pressedAt = 1_000_000)
    private fun offered(last: IntroSkip?, path: String, position: Long, afterMs: Long = 10_000) =
        IntroSkip.isOffered(last, path, position, now = 1_000_000 + afterMs)

    @Test
    fun nurInDenErstenMinuten() {
        assertFalse(offered(null, "folge-1", 2_000))
        assertTrue(offered(null, "folge-1", 60_000))
        assertFalse(offered(null, "folge-1", 301_000))
    }

    @Test
    fun verschwindetNachDemSprung() {
        // Player landet oft auf dem Keyframe kurz vor dem Ziel oder meldet kurz noch die alte Stelle
        assertFalse(offered(skip, "folge-1", 145_000))
        assertFalse(offered(skip, "folge-1", 138_000))
        assertFalse(offered(skip, "folge-1", 60_000, afterMs = 500))
    }

    @Test
    fun kommtNachZurueckspulenUndInDerNaechstenFolgeWieder() {
        assertTrue(offered(skip, "folge-1", 60_000))
        assertTrue(offered(skip, "folge-2", 200_000))
    }
}
