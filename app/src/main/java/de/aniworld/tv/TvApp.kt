package de.aniworld.tv

import de.aniworld.tv.cast.TvCastManager

class TvApp : AniWorldApp() {
    override fun onCreate() {
        super.onCreate()
        TvCastManager.start(this)
        // Abos/Verlauf des YouTube-Reiters
        de.aniworld.tv.youtube.YtLibrary.init(this)
    }

    override fun onTerminate() {
        TvCastManager.stop(this)
        super.onTerminate()
    }
}
