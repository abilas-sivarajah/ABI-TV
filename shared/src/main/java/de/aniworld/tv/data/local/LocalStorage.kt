package de.aniworld.tv.data.local

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import de.aniworld.tv.data.model.AniWorldPaths
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.platform.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object LocalStorage {

    /** Name der SharedPreferences auf Android bzw. der Datei am PC – nicht ändern, sonst sind Merkliste & Verlauf weg. */
    const val PREFS_NAME = "aniworld_tv_prefs"
    private const val KEY_WATCHLIST = "watchlist_v1"
    private const val KEY_PROGRESS = "progress_v1"
    private const val KEY_WATCHED_EPS = "watched_episodes_v1"
    private const val KEY_PREFERRED_LANG = "preferred_lang_key"
    private const val KEY_GITHUB_REPO = "github_repo_slug"
    private const val KEY_IGNORED_UPDATE_TAG = "ignored_update_tag"
    private const val KEY_UPDATE_SNOOZED_UNTIL = "update_snoozed_until"
    private const val KEY_CUSTOM_M3U_URL = "custom_m3u_url_v1"
    private const val KEY_M3U_FOLDER = "m3u_folder_v1"
    private const val KEY_M3U_FOLDER_NAME = "m3u_folder_name_v1"
    private const val KEY_FAVORITE_CHANNELS = "live_favorite_channels_v1"
    private const val KEY_LETTERBOXD_USERS = "letterboxd_users_v1"

    private val gson = Gson()

    @Volatile
    private var storeRef: KeyValueStore? = null
    private val prefs: KeyValueStore
        get() = storeRef ?: error("LocalStorage.init() wurde beim App-Start nicht aufgerufen.")

    // Erst in init() befüllen: Beim Laden des Objekts gibt es noch keinen Speicher, und eine
    // leer gelesene Merkliste würde beim nächsten Speichern die echte überschreiben
    private val _favoriteChannelsFlow = MutableStateFlow<Set<String>>(emptySet())
    /** Favorisierte Live-Sender (Stream-Adressen); stehen in jedem Ordner ganz oben. */
    val favoriteChannelsFlow: StateFlow<Set<String>> = _favoriteChannelsFlow.asStateFlow()

    private val _watchlistFlow = MutableStateFlow<List<AnimeCard>>(emptyList())
    val watchlistFlow: StateFlow<List<AnimeCard>> = _watchlistFlow.asStateFlow()

    private val _progressFlow = MutableStateFlow<List<WatchProgressEntry>>(emptyList())
    val progressFlow: StateFlow<List<WatchProgressEntry>> = _progressFlow.asStateFlow()

    private val _watchedEpisodesFlow = MutableStateFlow<Set<String>>(emptySet())
    val watchedEpisodesFlow: StateFlow<Set<String>> = _watchedEpisodesFlow.asStateFlow()

    private val _letterboxdUsersFlow = MutableStateFlow<List<String>>(emptyList())
    /** Letterboxd-Benutzer, deren Watchlists im Reiter "Watchlist" erscheinen (Handy und TV). */
    val letterboxdUsersFlow: StateFlow<List<String>> = _letterboxdUsersFlow.asStateFlow()

    /** Muss beim App-Start vor dem ersten Zugriff aufgerufen werden. */
    fun init(store: KeyValueStore) {
        storeRef = store
        _favoriteChannelsFlow.value = prefs.getStringSet(KEY_FAVORITE_CHANNELS, emptySet())
        _watchlistFlow.value = readWatchlist()
        _progressFlow.value = readProgressList()
        _watchedEpisodesFlow.value = readWatchedEpisodes()
        migrateLegacyEpisodePaths()
        _letterboxdUsersFlow.value = runCatching {
            gson.fromJson<List<String>>(prefs.getString(KEY_LETTERBOXD_USERS, "[]") ?: "[]", object : TypeToken<List<String>>() {}.type)
        }.getOrNull().orEmpty()
    }

    // ------------------- Favorisierte Sender -------------------

    fun isFavoriteChannel(streamUrl: String): Boolean = streamUrl in _favoriteChannelsFlow.value

    /** Sender favorisieren bzw. entfernen; true = jetzt Favorit. */
    fun toggleFavoriteChannel(streamUrl: String): Boolean {
        val current = _favoriteChannelsFlow.value
        val updated = if (streamUrl in current) current - streamUrl else current + streamUrl
        prefs.putStringSet(KEY_FAVORITE_CHANNELS, updated)
        _favoriteChannelsFlow.value = updated
        return streamUrl in updated
    }

    // ------------------- Letterboxd-Benutzer -------------------

    fun addLetterboxdUser(name: String) {
        if (name in _letterboxdUsersFlow.value) return
        saveLetterboxdUsers(_letterboxdUsersFlow.value + name)
    }

    fun removeLetterboxdUser(name: String) = saveLetterboxdUsers(_letterboxdUsersFlow.value - name)

    private fun saveLetterboxdUsers(list: List<String>) {
        _letterboxdUsersFlow.value = list
        prefs.putString(KEY_LETTERBOXD_USERS, gson.toJson(list))
    }

    // ------------------- Bevorzugte Sprache -------------------

    var preferredLanguage: LanguageOption
        get() {
            val key = prefs.getInt(KEY_PREFERRED_LANG, LanguageOption.GER_DUB.langKey)
            return LanguageOption.fromKey(key) ?: LanguageOption.GER_DUB
        }
        set(value) {
            prefs.putInt(KEY_PREFERRED_LANG, value.langKey)
        }

    // ------------------- GitHub Auto-Update -------------------

    var githubRepo: String
        get() = prefs.getString(KEY_GITHUB_REPO, "abilas-sivarajah/ABI-TV") ?: "abilas-sivarajah/ABI-TV"
        set(value) = prefs.putString(KEY_GITHUB_REPO, value)

    var ignoredUpdateTag: String
        get() = prefs.getString(KEY_IGNORED_UPDATE_TAG, "") ?: ""
        set(value) = prefs.putString(KEY_IGNORED_UPDATE_TAG, value)

    var updateSnoozedUntil: Long
        get() = prefs.getLong(KEY_UPDATE_SNOOZED_UNTIL, 0L)
        set(value) = prefs.putLong(KEY_UPDATE_SNOOZED_UNTIL, value)

    // ------------------- Live TV / M3U -------------------

    /** Verschlüsselt den Link zur eigenen Liste auf der Platte (PC); null = Klartext. */
    @Volatile
    var secretCodec: de.aniworld.tv.platform.SecretCodec? = null

    private const val SECRET_PREFIX = "enc:"

    var customM3uUrl: String
        get() {
            val raw = prefs.getString(KEY_CUSTOM_M3U_URL, "") ?: ""
            if (!raw.startsWith(SECRET_PREFIX)) return raw
            return secretCodec?.decrypt(raw.removePrefix(SECRET_PREFIX)).orEmpty()
        }
        set(value) {
            val codec = secretCodec
            val stored = if (value.isBlank() || codec == null) value else runCatching { SECRET_PREFIX + codec.encrypt(value) }.getOrDefault(value)
            prefs.putString(KEY_CUSTOM_M3U_URL, stored)
        }

    /** Link aus älteren Versionen (noch Klartext) verschlüsseln; nach dem Setzen von [secretCodec] aufrufen. */
    fun encryptStoredSecrets() {
        if (secretCodec == null) return
        val raw = prefs.getString(KEY_CUSTOM_M3U_URL, "") ?: ""
        if (raw.isNotBlank() && !raw.startsWith(SECRET_PREFIX)) customM3uUrl = raw
    }

    /** Eigener Ordner mit M3U-Dateien (PC: Pfad, Android: Ordner-Freigabe content://…); leer = keiner. */
    var m3uFolder: String
        get() = prefs.getString(KEY_M3U_FOLDER, "") ?: ""
        set(value) = prefs.putString(KEY_M3U_FOLDER, value)

    /** Anzeigename des Ordners (z. B. "IPTV"). */
    var m3uFolderName: String
        get() = prefs.getString(KEY_M3U_FOLDER_NAME, "") ?: ""
        set(value) = prefs.putString(KEY_M3U_FOLDER_NAME, value)

    // ------------------- Merkliste (Watchlist) -------------------

    fun isInWatchlist(slug: String): Boolean {
        val clean = cleanSlug(slug)
        return _watchlistFlow.value.any { it.cleanSlug == clean }
    }

    fun toggleWatchlist(card: AnimeCard): Boolean {
        val current = _watchlistFlow.value.toMutableList()
        val clean = card.cleanSlug
        val existingIdx = current.indexOfFirst { it.cleanSlug == clean }
        val added = if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            false
        } else {
            current.add(0, card.copy(slug = clean))
            true
        }
        prefs.putString(KEY_WATCHLIST, gson.toJson(current))
        _watchlistFlow.value = current
        return added
    }

    private fun readWatchlist(): List<AnimeCard> = runCatching {
        val raw = prefs.getString(KEY_WATCHLIST, null) ?: return emptyList()
        val type = object : TypeToken<List<AnimeCard>>() {}.type
        gson.fromJson<List<AnimeCard>>(raw, type) ?: emptyList()
    }.getOrDefault(emptyList())

    // ------------------- Weiterschauen & Episoden-Fortschritt -------------------

    /**
     * Fortschritt sichern. Ist die Folge praktisch zu Ende (Abspann), zeigt "Weiterschauen" ab jetzt
     * [nextEpisode] von vorn – sonst startete ein Klick die eben gesehene Folge noch einmal. Ein zu Ende
     * geschauter Film ohne Fortsetzung fällt aus "Weiterschauen" heraus.
     */
    fun saveWatchProgress(rawEntry: WatchProgressEntry, nextEpisode: EpisodeItem? = null) {
        val entry = rawEntry.withNormalizedPath()
        if (entry.isFinished) {
            markEpisodeWatched(entry.episodePath)
            when {
                nextEpisode != null -> {
                    storeProgress(
                        entry.copy(
                            seasonLabel = nextEpisode.seasonLabel,
                            episodeNumber = nextEpisode.number,
                            episodeTitle = nextEpisode.displayTitle,
                            episodePath = AniWorldPaths.normalize(nextEpisode.path),
                            positionMs = 0L,
                            durationMs = 0L
                        )
                    )
                    return
                }
                entry.seasonLabel.equals("Film", ignoreCase = true) -> {
                    removeFromContinueWatching(entry.animeSlug)
                    return
                }
            }
        }
        storeProgress(entry)

        // Ab 85 % Fortschritt Folge automatisch als gesehen markieren
        if (entry.durationMs > 0 && entry.positionMs.toFloat() / entry.durationMs >= 0.85f) {
            markEpisodeWatched(entry.episodePath)
        }
    }

    private fun storeProgress(entry: WatchProgressEntry) {
        val current = _progressFlow.value.toMutableList()
        current.removeAll { it.animeSlug == entry.animeSlug }
        current.add(0, entry)
        val trimmed = current.take(40)
        prefs.putString(KEY_PROGRESS, gson.toJson(trimmed))
        _progressFlow.value = trimmed
    }

    fun getProgressForAnime(slug: String): WatchProgressEntry? {
        val clean = cleanSlug(slug)
        return _progressFlow.value.firstOrNull { it.animeSlug == clean }
    }

    fun getSavedPositionForEpisode(episodePath: String): Long {
        val key = AniWorldPaths.normalize(episodePath)
        val entry = _progressFlow.value.firstOrNull { it.episodePath == key } ?: return 0L
        // Wenn bereits zu Ende geschaut, wieder von vorne starten
        if (entry.isFinished) return 0L
        return entry.positionMs
    }

    fun removeFromContinueWatching(slug: String) {
        val clean = cleanSlug(slug)
        val updated = _progressFlow.value.filterNot { it.animeSlug == clean }
        prefs.putString(KEY_PROGRESS, gson.toJson(updated))
        _progressFlow.value = updated
    }

    private fun readProgressList(): List<WatchProgressEntry> = runCatching {
        val raw = prefs.getString(KEY_PROGRESS, null) ?: return emptyList()
        val type = object : TypeToken<List<WatchProgressEntry>>() {}.type
        gson.fromJson<List<WatchProgressEntry>>(raw, type) ?: emptyList()
    }.getOrDefault(emptyList())

    // ------------------- Gesehene Folgen -------------------

    fun markEpisodeWatched(episodePath: String) {
        val updated = _watchedEpisodesFlow.value.toMutableSet()
        if (updated.add(AniWorldPaths.normalize(episodePath))) {
            prefs.putStringSet(KEY_WATCHED_EPS, updated)
            _watchedEpisodesFlow.value = updated
        }
    }

    fun isEpisodeWatched(episodePath: String): Boolean =
        AniWorldPaths.normalize(episodePath) in _watchedEpisodesFlow.value

    private fun readWatchedEpisodes(): Set<String> =
        prefs.getStringSet(KEY_WATCHED_EPS, emptySet()).toSet()

    // ------------------- Umstellung auf AniWorld v2 -------------------

    /**
     * AniWorld hat beim Redesign die Pfade geändert ("/anime/stream/…" -> "/anime/…"). Gesehene Folgen und
     * Fortschritt sind über den Pfad verknüpft und werden deshalb einmalig umgeschrieben.
     */
    private fun migrateLegacyEpisodePaths() {
        val watched = _watchedEpisodesFlow.value
        val migratedWatched = watched.mapTo(LinkedHashSet()) { AniWorldPaths.normalize(it) }
        if (migratedWatched != watched) {
            prefs.putStringSet(KEY_WATCHED_EPS, migratedWatched)
            _watchedEpisodesFlow.value = migratedWatched
        }

        val progress = _progressFlow.value
        val migratedProgress = progress.map { it.withNormalizedPath() }
        if (migratedProgress != progress) {
            prefs.putString(KEY_PROGRESS, gson.toJson(migratedProgress))
            _progressFlow.value = migratedProgress
        }
    }

    private fun WatchProgressEntry.withNormalizedPath(): WatchProgressEntry {
        // Gson kann bei alten Einträgen null in Nicht-null-Feldern hinterlassen
        @Suppress("SENSELESS_COMPARISON")
        if (episodePath == null) return this
        val normalized = AniWorldPaths.normalize(episodePath)
        return if (normalized == episodePath) this else copy(episodePath = normalized)
    }

    // Gleiche Regeln wie die Karten selbst – eine eigene Kopie hatte Filmpalast-Slugs zu "filmpalast:" gekürzt
    private fun cleanSlug(raw: String): String = AnimeCard(slug = raw, title = "", coverUrl = "").cleanSlug
}
