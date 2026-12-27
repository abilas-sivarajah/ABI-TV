package de.aniworld.tv.data.model

/**
 * Letzter Druck auf "Intro überspringen" (gemeinsame Regeln für TV, Handy und PC).
 * Danach verschwindet der Knopf; wer wieder zurückspult, bekommt ihn erneut angeboten.
 */
data class IntroSkip(val episodePath: String?, val targetMs: Long, val pressedAt: Long) {

    companion object {
        /** Der Knopf erscheint in den ersten Minuten einer Folge. */
        const val WINDOW_MS = 5 * 60_000L
        /** So weit springt er vor. */
        const val SKIP_MS = 85_000L
        private const val MIN_POSITION_MS = 5_000L
        /** Player springen oft nur zum Keyframe kurz vor dem Ziel: Das zählt noch nicht als Zurückspulen. */
        private const val REWIND_TOLERANCE_MS = 15_000L
        /** Direkt nach dem Sprung melden Player manchmal noch die alte Stelle. */
        private const val SETTLE_MS = 3_000L

        fun isOffered(last: IntroSkip?, episodePath: String?, positionMs: Long, now: Long = System.currentTimeMillis()): Boolean {
            if (positionMs !in MIN_POSITION_MS..WINDOW_MS) return false
            if (last == null || last.episodePath != episodePath) return true
            return now - last.pressedAt > SETTLE_MS && positionMs < last.targetMs - REWIND_TOLERANCE_MS
        }
    }
}
