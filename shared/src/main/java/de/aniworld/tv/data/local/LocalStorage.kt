package de.aniworld.tv.data.local

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import de.aniworld.tv.data.model.AniWorldPaths
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.EpisodeItem
import de.aniworld.tv.data.model.LanguageOption
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.data.sync.SyncState
import de.aniworld.tv.data.sync.SyncWatchlistItem
import de.aniworld.tv.data.sync.WatchSync
import de.aniworld.tv.platform.KeyValueStore
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    /** Favoriten im Klartext (ältere Versionen oder wenn das Gerät nicht verschlüsseln kann). */
    private const val KEY_FAVORITE_CHANNELS = "live_favorite_channels_v1"
    private const val KEY_FAVORITE_CHANNELS_ENCRYPTED = "live_favorite_channels_v2"
    /** Verschlüsselte Listen, die beim Speichern nicht lesbar waren; siehe [saveFavoriteChannels]. */
    private const val KEY_FAVORITE_CHANNELS_UNREADABLE = "live_favorite_channels_unreadable_v1"
    private const val KEY_LETTERBOXD_USERS = "letterboxd_users_v1"
    // Für den Abgleich mit dem Sync-Gerät: wann ein Titel auf die Merkliste kam bzw. entfernt wurde
    private const val KEY_WATCHLIST_ADDED = "watchlist_added_v1"
    private const val KEY_WATCHLIST_REMOVED = "watchlist_removed_v1"
    private const val KEY_PROGRESS_REMOVED = "progress_removed_v1"

    private val gson = Gson()
    private val longMapType = object : TypeToken<Map<String, Long>>() {}.type

    // Merkliste, Verlauf und gesehene Folgen werden vom Player, der Oberfläche und dem Abgleich
    // (anderer Thread) geändert: Lesen-Ändern-Schreiben immer unter dieser Sperre
    private val lock = Any()

    private var watchlistAdded: Map<String, Long> = emptyMap()
    private var watchlistRemoved: Map<String, Long> = emptyMap()
    private var progressRemoved: Map<String, Long> = emptyMap()

    private val _localEdits = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Meldet Änderungen auf diesem Gerät (nicht die aus dem Abgleich), damit das Handy danach abgleicht. */
    val localEdits: SharedFlow<Unit> = _localEdits.asSharedFlow()

    private val _watchlistAdditions = MutableSharedFlow<AnimeCard>(extraBufferCapacity = 16)
    /** Titel, die auf diesem Gerät auf die Merkliste gesetzt wurden – nicht die, die per Abgleich dazukamen. */
    val watchlistAdditions: SharedFlow<AnimeCard> = _watchlistAdditions.asSharedFlow()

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
    /** Letterboxd-Benutzer, deren Watchlists im Reiter "Merkliste" erscheinen (Handy und TV). */
    val letterboxdUsersFlow: StateFlow<List<String>> = _letterboxdUsersFlow.asStateFlow()

    /** Muss beim App-Start vor dem ersten Zugriff aufgerufen werden. */
    fun init(store: KeyValueStore) {
        storeRef = store
        _favoriteChannelsFlow.value = prefs.getStringSet(KEY_FAVORITE_CHANNELS, emptySet())
        _watchlistFlow.value = readWatchlist()
        _progressFlow.value = readProgressList()
        _watchedEpisodesFlow.value = readWatchedEpisodes()
        _preferredLanguageFlow.value = preferredLanguage
        migrateLegacyEpisodePaths()
        watchlistAdded = readLongMap(KEY_WATCHLIST_ADDED)
        watchlistRemoved = readLongMap(KEY_WATCHLIST_REMOVED)
        progressRemoved = readLongMap(KEY_PROGRESS_REMOVED)
        _letterboxdUsersFlow.value = runCatching {
            gson.fromJson<List<String>>(prefs.getString(KEY_LETTERBOXD_USERS, "[]") ?: "[]", object : TypeToken<List<String>>() {}.type)
        }.getOrNull().orEmpty()
    }

    // ------------------- Favorisierte Sender -------------------

    fun isFavoriteChannel(streamUrl: String): Boolean = streamUrl in _favoriteChannelsFlow.value

    /** Sender favorisieren bzw. entfernen; true = jetzt Favorit. */
    fun toggleFavoriteChannel(streamUrl: String): Boolean {
        // Ging beim Start das Entschlüsseln nicht, jetzt noch einmal versuchen
        val current = _favoriteChannelsFlow.value + if (favoritesIncomplete) loadFavoriteChannels() else emptySet()
        val updated = if (streamUrl in current) current - streamUrl else current + streamUrl
        saveFavoriteChannels(updated)
        _favoriteChannelsFlow.value = updated
        return streamUrl in updated
    }

    /**
     * Senderadressen von IPTV-Anbietern enthalten Benutzername und Passwort, deshalb nur verschlüsselt
     * ablegen. Ohne [secretCodec] bleibt es wie bei [customM3uUrl] beim Klartext.
     *
     * Eine gespeicherte Liste, die sich gerade nicht entschlüsseln lässt (der Android-Keystore fällt manchmal
     * kurz aus), wird nicht überschrieben, sondern aufgehoben: Ist sie wieder lesbar, sind die Favoriten zurück.
     */
    private fun saveFavoriteChannels(channels: Set<String>) {
        val encrypted = secretCodec?.let { codec ->
            runCatching { SECRET_PREFIX + codec.encrypt(gson.toJson(channels)) }.getOrNull()
        }
        if (encrypted == null) {
            prefs.putStringSet(KEY_FAVORITE_CHANNELS, channels)
            return
        }
        val unreadable = storedFavoriteLists().filterTo(HashSet()) { decryptFavorites(it) == null }
        if (unreadable != prefs.getStringSet(KEY_FAVORITE_CHANNELS_UNREADABLE, emptySet())) {
            prefs.putStringSet(KEY_FAVORITE_CHANNELS_UNREADABLE, unreadable)
        }
        prefs.putString(KEY_FAVORITE_CHANNELS_ENCRYPTED, encrypted)
        if (prefs.getStringSet(KEY_FAVORITE_CHANNELS, emptySet()).isNotEmpty()) {
            prefs.putStringSet(KEY_FAVORITE_CHANNELS, emptySet())
        }
    }

    /** Mindestens eine gespeicherte Liste ließ sich beim letzten Lesen nicht entschlüsseln. */
    @Volatile
    private var favoritesIncomplete = false

    private fun loadFavoriteChannels(): Set<String> {
        val lists = storedFavoriteLists().map { decryptFavorites(it) }
        favoritesIncomplete = lists.any { it == null }
        return lists.filterNotNull().flatten().toSet() + prefs.getStringSet(KEY_FAVORITE_CHANNELS, emptySet())
    }

    private fun storedFavoriteLists(): Set<String> =
        (prefs.getStringSet(KEY_FAVORITE_CHANNELS_UNREADABLE, emptySet()) + prefs.getString(KEY_FAVORITE_CHANNELS_ENCRYPTED, "").orEmpty())
            .filterTo(LinkedHashSet()) { it.startsWith(SECRET_PREFIX) }

    /** Null = gerade nicht lesbar (nicht dasselbe wie "keine Favoriten"). */
    private fun decryptFavorites(stored: String): Set<String>? = runCatching {
        secretCodec?.decrypt(stored.removePrefix(SECRET_PREFIX))
            ?.let { gson.fromJson<Set<String>>(it, object : TypeToken<Set<String>>() {}.type) }
    }.getOrNull()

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

    private val _preferredLanguageFlow = MutableStateFlow(LanguageOption.GER_DUB)
    /** Für Bildschirme, die offen bleiben, während im Player die Sprache gewechselt wird. */
    val preferredLanguageFlow: StateFlow<LanguageOption> = _preferredLanguageFlow.asStateFlow()

    var preferredLanguage: LanguageOption
        get() {
            val key = prefs.getInt(KEY_PREFERRED_LANG, LanguageOption.GER_DUB.langKey)
            return LanguageOption.fromKey(key) ?: LanguageOption.GER_DUB
        }
        set(value) {
            prefs.putInt(KEY_PREFERRED_LANG, value.langKey)
            _preferredLanguageFlow.value = value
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

    /**
     * Verschlüsselte Favoriten lesen und Klartext aus älteren Versionen (Link zur Liste, Favoriten)
     * verschlüsseln; nach dem Setzen von [secretCodec] aufrufen.
     */
    fun encryptStoredSecrets() {
        if (secretCodec == null) return
        val raw = prefs.getString(KEY_CUSTOM_M3U_URL, "") ?: ""
        if (raw.isNotBlank() && !raw.startsWith(SECRET_PREFIX)) customM3uUrl = raw

        val favorites = loadFavoriteChannels()
        if (prefs.getStringSet(KEY_FAVORITE_CHANNELS, emptySet()).isNotEmpty()) saveFavoriteChannels(favorites)
        _favoriteChannelsFlow.value = favorites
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
        val added = synchronized(lock) {
            val current = _watchlistFlow.value.toMutableList()
            val clean = card.cleanSlug
            val existingIdx = current.indexOfFirst { it.cleanSlug == clean }
            val now = System.currentTimeMillis()
            val added = if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                saveWatchlistStamps(added = watchlistAdded - clean, removed = watchlistRemoved + (clean to now))
                false
            } else {
                current.add(0, card.copy(slug = clean))
                saveWatchlistStamps(added = watchlistAdded + (clean to now), removed = watchlistRemoved - clean)
                true
            }
            prefs.putString(KEY_WATCHLIST, gson.toJson(current))
            _watchlistFlow.value = current
            added
        }
        if (added) _watchlistAdditions.tryEmit(card.copy(slug = card.cleanSlug))
        _localEdits.tryEmit(Unit)
        return added
    }

    private fun saveWatchlistStamps(added: Map<String, Long>, removed: Map<String, Long>) {
        if (added != watchlistAdded) {
            watchlistAdded = added
            prefs.putString(KEY_WATCHLIST_ADDED, gson.toJson(added))
        }
        if (removed != watchlistRemoved) {
            watchlistRemoved = removed
            prefs.putString(KEY_WATCHLIST_REMOVED, gson.toJson(removed))
        }
    }

    private fun readWatchlist(): List<AnimeCard> = runCatching {
        val raw = prefs.getString(KEY_WATCHLIST, null) ?: return emptyList()
        val type = object : TypeToken<List<AnimeCard>>() {}.type
        gson.fromJson<List<AnimeCard>>(raw, type) ?: emptyList()
    }.getOrDefault(emptyList())

    // ------------------- Weiterschauen & Episoden-Fortschritt -------------------

    /**
     * Merkt sich die Stelle in einer Folge. Ist sie zu Ende geschaut, zeigt "Weiterschauen" gleich auf den
     * Anfang der Folge [next]; [isLast] = es gibt sicher keine weitere Folge.
     */
    fun saveWatchProgress(rawEntry: WatchProgressEntry, next: EpisodeItem? = null, isLast: Boolean = false) {
        val entry = rawEntry.withNormalizedPath()
        val stored = when {
            !entry.isFinished -> entry
            next != null -> entry.movedTo(next).withNormalizedPath()
            else -> entry.copy(completed = isLast)
        }
        synchronized(lock) {
            val current = _progressFlow.value.toMutableList()
            current.removeAll { it.animeSlug == entry.animeSlug }
            current.add(0, stored)
            val trimmed = current.take(WatchSync.MAX_PROGRESS)
            prefs.putString(KEY_PROGRESS, gson.toJson(trimmed))
            _progressFlow.value = trimmed

            // Ab 85 % Fortschritt Folge automatisch als gesehen markieren
            if (entry.durationMs > 0 && entry.positionMs.toFloat() / entry.durationMs >= 0.85f) {
                markEpisodeWatched(entry.episodePath)
            }
        }
        _localEdits.tryEmit(Unit)
    }

    fun getProgressForAnime(slug: String): WatchProgressEntry? {
        val clean = cleanSlug(slug)
        return _progressFlow.value.firstOrNull { it.animeSlug == clean }
    }

    /** Nach der gespeicherten Folge gibt es keine weitere: aus "Weiterschauen" nehmen, die Stelle aber behalten. */
    fun markCompleted(entry: WatchProgressEntry) {
        synchronized(lock) {
            val updated = _progressFlow.value.map {
                if (it.animeSlug == entry.animeSlug && it.episodePath == entry.episodePath) it.copy(completed = true) else it
            }
            if (updated == _progressFlow.value) return
            prefs.putString(KEY_PROGRESS, gson.toJson(updated))
            _progressFlow.value = updated
        }
        _localEdits.tryEmit(Unit)
    }

    fun getSavedPositionForEpisode(episodePath: String): Long {
        val key = AniWorldPaths.normalize(episodePath)
        val entry = _progressFlow.value.firstOrNull { it.episodePath == key } ?: return 0L
        // Schon zu Ende geschaut: wieder von vorne starten
        return if (entry.isFinished) 0L else entry.positionMs
    }

    fun removeFromContinueWatching(slug: String) {
        val clean = cleanSlug(slug)
        synchronized(lock) {
            val updated = _progressFlow.value.filterNot { it.animeSlug == clean }
            prefs.putString(KEY_PROGRESS, gson.toJson(updated))
            _progressFlow.value = updated
            progressRemoved = progressRemoved + (clean to System.currentTimeMillis())
            prefs.putString(KEY_PROGRESS_REMOVED, gson.toJson(progressRemoved))
        }
        _localEdits.tryEmit(Unit)
    }

    private fun readProgressList(): List<WatchProgressEntry> = runCatching {
        val raw = prefs.getString(KEY_PROGRESS, null) ?: return emptyList()
        val type = object : TypeToken<List<WatchProgressEntry>>() {}.type
        gson.fromJson<List<WatchProgressEntry>>(raw, type) ?: emptyList()
    }.getOrDefault(emptyList())

    // ------------------- Gesehene Folgen -------------------

    fun markEpisodeWatched(episodePath: String) {
        val changed = synchronized(lock) {
            val updated = _watchedEpisodesFlow.value.toMutableSet()
            if (updated.add(AniWorldPaths.normalize(episodePath))) {
                prefs.putStringSet(KEY_WATCHED_EPS, updated)
                _watchedEpisodesFlow.value = updated
                true
            } else {
                false
            }
        }
        if (changed) _localEdits.tryEmit(Unit)
    }

    fun isEpisodeWatched(episodePath: String): Boolean =
        AniWorldPaths.normalize(episodePath) in _watchedEpisodesFlow.value

    private fun readWatchedEpisodes(): Set<String> =
        prefs.getStringSet(KEY_WATCHED_EPS, emptySet()).toSet()

    // ------------------- Abgleich mit dem Sync-Gerät -------------------

    /** Aktueller Stand für den Abgleich (gesehene Folgen, Weiterschauen, Merkliste). */
    fun exportSyncState(): SyncState = synchronized(lock) {
        SyncState(
            watched = _watchedEpisodesFlow.value.toList(),
            progress = _progressFlow.value,
            progressRemoved = progressRemoved,
            watchlist = _watchlistFlow.value.map { SyncWatchlistItem.from(it, watchlistAdded[it.cleanSlug] ?: 0L) },
            watchlistRemoved = watchlistRemoved
        )
    }

    /**
     * Führt den Stand eines anderen Geräts mit dem eigenen zusammen und speichert das Ergebnis.
     * Gibt den zusammengeführten Stand zurück (den bekommt das andere Gerät als Antwort).
     */
    fun applySyncState(remote: SyncState): SyncState = synchronized(lock) {
        val merged = WatchSync.merge(exportSyncState(), remote)

        val watched = merged.watched.toSet()
        if (watched != _watchedEpisodesFlow.value) {
            prefs.putStringSet(KEY_WATCHED_EPS, watched)
            _watchedEpisodesFlow.value = watched
        }

        if (merged.progress != _progressFlow.value) {
            prefs.putString(KEY_PROGRESS, gson.toJson(merged.progress))
            _progressFlow.value = merged.progress
        }
        if (merged.progressRemoved != progressRemoved) {
            progressRemoved = merged.progressRemoved
            prefs.putString(KEY_PROGRESS_REMOVED, gson.toJson(progressRemoved))
        }

        // Wie beim Hinzufügen: auf der Merkliste steht immer der bereinigte Slug
        val cards = merged.watchlist.map { item -> item.toCard().let { it.copy(slug = it.cleanSlug) } }
        if (cards != _watchlistFlow.value) {
            prefs.putString(KEY_WATCHLIST, gson.toJson(cards))
            _watchlistFlow.value = cards
        }
        saveWatchlistStamps(
            added = merged.watchlist.filter { it.addedAt > 0L }.associate { WatchSync.cleanSlug(it.slug) to it.addedAt },
            removed = merged.watchlistRemoved
        )
        merged
    }

    private fun readLongMap(key: String): Map<String, Long> = runCatching {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        gson.fromJson<Map<String, Long>>(raw, longMapType).orEmpty()
    }.getOrDefault(emptyMap())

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
