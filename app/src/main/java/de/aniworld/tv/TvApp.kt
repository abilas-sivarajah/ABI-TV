package de.aniworld.tv

import de.aniworld.tv.cast.TvCastManager

class TvApp : AniWorldApp() {
    override fun onCreate() {
        super.onCreate()
        TvCastManager.watchVisibility(this)
        TvCastManager.start(this)
    }

    override fun onTerminate() {
        TvCastManager.stop(this)
        super.onTerminate()
    }
}
