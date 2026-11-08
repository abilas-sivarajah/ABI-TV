package de.aniworld.tv.youtube

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Abos, Verlauf, Empfehlungen und Einstellungen des YouTube-Reiters.
 * Liegt nur auf dem Fernseher (eigene SharedPreferences), wie bei GX Tube ohne Anmeldung.
 */
object YtLibrary {
    private const val PREFS = "youtube_tv"
    private const val MAX_HISTORY = 300
    private const val MAX_RECOMMENDATIONS = 150

    private val gson = Gson()
    private var prefs: SharedPreferences? = null

    private val _subscriptions = MutableStateFlow<List<YtSubscription>>(emptyList())
    val subscriptions: StateFlow<List<YtSubscription>> = _subscriptions.asStateFlow()

    private val _history = MutableStateFlow<List<YtHistoryEntry>>(emptyList())
    val history: StateFlow<List<YtHistoryEntry>> = _history.asStateFlow()

    /** Ähnliche Videos zu dem, was geschaut wurde (für "Für dich" auf der Startseite). */
    private val _recommendations = MutableStateFlow<List<YtVideo>>(emptyList())
    val recommendations: StateFlow<List<YtVideo>> = _recommendations.asStateFlow()

    /** Höchste Qualität (Bildhöhe), die der Player wählt. */
    var maxHeight: Int
        get() = prefs?.getInt("max_height", 1080) ?: 1080
        set(value) { prefs?.edit()?.putInt("max_height", value)?.apply() }

    /** Gesponserte Abschnitte überspringen (SponsorBlock). */
    var sponsorBlock: Boolean
        get() = prefs?.getBoolean("sponsorblock", true) ?: true
        set(value) { prefs?.edit()?.putBoolean("sponsorblock", value)?.apply() }

    /** Nach dem Video automatisch das nächste ähnliche Video abspielen. */
    var autoplay: Boolean
        get() = prefs?.getBoolean("autoplay", true) ?: true
        set(value) { prefs?.edit()?.putBoolean("autoplay", value)?.apply() }

    val sponsorCategories = setOf("sponsor", "selfpromo", "interaction")

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _subscriptions.value = read(p, "subscriptions", object : TypeToken<List<YtSubscription>>() {})
        _history.value = read(p, "history", object : TypeToken<List<YtHistoryEntry>>() {})
        _recommendations.value = read(p, "recommendations", object : TypeToken<List<YtVideo>>() {})
    }

    private fun <T> read(p: SharedPreferences, key: String, type: TypeToken<List<T>>): List<T> =
        runCatching { gson.fromJson<List<T>>(p.getString(key, null) ?: return emptyList(), type.type) }
            .getOrNull()
            // Gson kann bei fehlenden Feldern null in Nicht-Null-Felder schreiben: solche Einträge verwerfen
            ?.filterNotNull()
            .orEmpty()

    private fun write(key: String, value: Any) {
        prefs?.edit()?.putString(key, gson.toJson(value))?.apply()
    }

    // ------------------------------------------------------------ Abos

    fun isSubscribed(channelUrl: String?): Boolean {
        val key = ytChannelKey(channelUrl)
        return key.isNotEmpty() && _subscriptions.value.any { ytChannelKey(it.url) == key }
    }

    fun toggleSubscription(url: String, name: String, avatar: String?) {
        val key = ytChannelKey(url)
        val current = _subscriptions.value
        _subscriptions.value = if (current.any { ytChannelKey(it.url) == key }) {
            current.filterNot { ytChannelKey(it.url) == key }
        } else {
            (current + YtSubscription(url, name, avatar)).sortedBy { it.name.lowercase() }
        }
        write("subscriptions", _subscriptions.value)
    }

    fun setSubscriptionAvatar(url: String, avatar: String) {
        val key = ytChannelKey(url)
        _subscriptions.value = _subscriptions.value.map {
            if (ytChannelKey(it.url) == key && it.avatar == null) it.copy(avatar = avatar) else it
        }
        write("subscriptions", _subscriptions.value)
    }

    // ------------------------------------------------------------ Verlauf

    fun positionOf(videoId: String): Long =
        _history.value.firstOrNull { it.video.id == videoId }?.takeIf { it.unfinished }?.positionMs ?: 0L

    fun saveProgress(video: YtVideo, positionMs: Long, durationMs: Long) {
        if (video.isLive) {
            // Live-Streams ohne Position merken
            val entry = YtHistoryEntry(video, 0, 0, System.currentTimeMillis())
            _history.value = (listOf(entry) + _history.value.filterNot { it.video.id == video.id }).take(MAX_HISTORY)
        } else {
            val entry = YtHistoryEntry(video, positionMs, durationMs, System.currentTimeMillis())
            _history.value = (listOf(entry) + _history.value.filterNot { it.video.id == video.id }).take(MAX_HISTORY)
        }
        write("history", _history.value)
    }

    fun removeFromHistory(videoId: String) {
        _history.value = _history.value.filterNot { it.video.id == videoId }
        write("history", _history.value)
    }

    fun clearHistory() {
        _history.value = emptyList()
        _recommendations.value = emptyList()
        write("history", _history.value)
        write("recommendations", _recommendations.value)
    }

    /** Die ersten ähnlichen Videos eines geschauten Videos vorne einreihen. */
    fun addRecommendations(related: List<YtVideo>) {
        val fresh = related.filterNot { it.looksLikeShort || it.isLive }.take(12)
        if (fresh.isEmpty()) return
        val ids = fresh.map { it.id }.toSet()
        _recommendations.value = (fresh + _recommendations.value.filterNot { it.id in ids }).take(MAX_RECOMMENDATIONS)
        write("recommendations", _recommendations.value)
    }
}
