import Foundation
import Combine

public protocol KeyValueStore: AnyObject {
    func getString(_ key: String, default defaultValue: String?) -> String?
    func putString(_ key: String, value: String)
    func getInt(_ key: String, default defaultValue: Int) -> Int
    func putInt(_ key: String, value: Int)
    func getLong(_ key: String, default defaultValue: Int64) -> Int64
    func putLong(_ key: String, value: Int64)
    func getStringSet(_ key: String, default defaultValue: Set<String>) -> Set<String>
    func putStringSet(_ key: String, value: Set<String>)
}

public final class UserDefaultsStore: KeyValueStore {
    private let defaults: UserDefaults

    public init(suiteName: String = LocalStorage.prefsName) {
        self.defaults = UserDefaults(suiteName: suiteName) ?? .standard
    }

    public func getString(_ key: String, default defaultValue: String?) -> String? {
        defaults.string(forKey: key) ?? defaultValue
    }

    public func putString(_ key: String, value: String) {
        defaults.set(value, forKey: key)
    }

    public func getInt(_ key: String, default defaultValue: Int) -> Int {
        guard defaults.object(forKey: key) != nil else { return defaultValue }
        return defaults.integer(forKey: key)
    }

    public func putInt(_ key: String, value: Int) {
        defaults.set(value, forKey: key)
    }

    public func getLong(_ key: String, default defaultValue: Int64) -> Int64 {
        guard let num = defaults.object(forKey: key) as? NSNumber else { return defaultValue }
        return num.int64Value
    }

    public func putLong(_ key: String, value: Int64) {
        defaults.set(NSNumber(value: value), forKey: key)
    }

    public func getStringSet(_ key: String, default defaultValue: Set<String>) -> Set<String> {
        guard let arr = defaults.stringArray(forKey: key) else { return defaultValue }
        return Set(arr)
    }

    public func putStringSet(_ key: String, value: Set<String>) {
        defaults.set(Array(value), forKey: key)
    }
}

public final class InMemoryKeyValueStore: KeyValueStore {
    private var storage: [String: Any] = [:]

    public init() {}

    public func getString(_ key: String, default defaultValue: String?) -> String? {
        (storage[key] as? String) ?? defaultValue
    }

    public func putString(_ key: String, value: String) {
        storage[key] = value
    }

    public func getInt(_ key: String, default defaultValue: Int) -> Int {
        (storage[key] as? Int) ?? defaultValue
    }

    public func putInt(_ key: String, value: Int) {
        storage[key] = value
    }

    public func getLong(_ key: String, default defaultValue: Int64) -> Int64 {
        (storage[key] as? Int64) ?? defaultValue
    }

    public func putLong(_ key: String, value: Int64) {
        storage[key] = value
    }

    public func getStringSet(_ key: String, default defaultValue: Set<String>) -> Set<String> {
        (storage[key] as? Set<String>) ?? defaultValue
    }

    public func putStringSet(_ key: String, value: Set<String>) {
        storage[key] = value
    }
}

/// Lokaler Speicher für Merkliste, Wiedergabefortschritt, gesehene Folgen und Einstellungen.
/// Entspricht 1:1 `LocalStorage.kt` aus `:shared`.
public final class LocalStorage: ObservableObject {
    public static let shared = LocalStorage()

    public static let prefsName = "aniworld_tv_prefs"
    private static let keyWatchlist = "watchlist_v1"
    private static let keyProgress = "progress_v1"
    private static let keyWatchedEps = "watched_episodes_v1"
    private static let keyPreferredLang = "preferred_lang_key"
    private static let keyGithubRepo = "github_repo_slug"
    private static let keyIgnoredUpdateTag = "ignored_update_tag"
    private static let keyUpdateSnoozedUntil = "update_snoozed_until"
    private static let keyCustomM3uUrl = "custom_m3u_url_v1"
    private static let keyM3uFolderBookmark = "m3u_folder_bookmark_v1"
    private static let keyM3uFolderName = "m3u_folder_name_v1"
    private static let keyLetterboxdUsers = "letterboxd_users_v1"
    // Für den Abgleich mit dem Sync-Gerät: wann ein Titel auf die Merkliste kam bzw. entfernt wurde
    private static let keyWatchlistAdded = "watchlist_added_v1"
    private static let keyWatchlistRemoved = "watchlist_removed_v1"
    private static let keyProgressRemoved = "progress_removed_v1"

    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()
    private var store: KeyValueStore

    @Published public private(set) var watchlist: [AnimeCard] = []
    @Published public private(set) var progressList: [WatchProgressEntry] = []
    @Published public private(set) var watchedEpisodes: Set<String> = []
    /// Letterboxd-Benutzer, deren Watchlists im Reiter "Watchlist" erscheinen.
    @Published public private(set) var letterboxdUsers: [String] = []

    /// Meldet Änderungen auf diesem Gerät (nicht die aus dem Abgleich), damit danach abgeglichen wird.
    public let localEdits = PassthroughSubject<Void, Never>()

    private var watchlistAdded: [String: Int64] = [:]
    private var watchlistRemoved: [String: Int64] = [:]
    private var progressRemoved: [String: Int64] = [:]

    public init(store: KeyValueStore = UserDefaultsStore()) {
        self.store = store
        reloadFromStore()
    }

    public func configure(store: KeyValueStore) {
        self.store = store
        reloadFromStore()
    }

    private func reloadFromStore() {
        watchlist = readWatchlist()
        progressList = readProgressList()
        watchedEpisodes = readWatchedEpisodes()
        migrateLegacyEpisodePaths()
        watchlistAdded = readLongMap(Self.keyWatchlistAdded)
        watchlistRemoved = readLongMap(Self.keyWatchlistRemoved)
        progressRemoved = readLongMap(Self.keyProgressRemoved)
        letterboxdUsers = (store.getString(Self.keyLetterboxdUsers, default: "[]")?.data(using: .utf8))
            .flatMap { try? decoder.decode([String].self, from: $0) } ?? []
    }

    // ------------------- Letterboxd-Benutzer -------------------

    public func addLetterboxdUser(_ name: String) {
        guard !letterboxdUsers.contains(name) else { return }
        saveLetterboxdUsers(letterboxdUsers + [name])
    }

    public func removeLetterboxdUser(_ name: String) {
        saveLetterboxdUsers(letterboxdUsers.filter { $0 != name })
    }

    private func saveLetterboxdUsers(_ list: [String]) {
        letterboxdUsers = list
        if let data = try? encoder.encode(list), let text = String(data: data, encoding: .utf8) {
            store.putString(Self.keyLetterboxdUsers, value: text)
        }
    }

    // ------------------- Bevorzugte Sprache -------------------

    public var preferredLanguage: LanguageOption {
        get {
            let key = store.getInt(Self.keyPreferredLang, default: LanguageOption.gerDub.langKey)
            return LanguageOption.fromKey(key) ?? .gerDub
        }
        set {
            store.putInt(Self.keyPreferredLang, value: newValue.langKey)
            objectWillChange.send()
        }
    }

    // ------------------- GitHub Auto-Update -------------------

    public var githubRepo: String {
        get { store.getString(Self.keyGithubRepo, default: "abilas-sivarajah/ABI-TV") ?? "abilas-sivarajah/ABI-TV" }
        set { store.putString(Self.keyGithubRepo, value: newValue) }
    }

    public var ignoredUpdateTag: String {
        get { store.getString(Self.keyIgnoredUpdateTag, default: "") ?? "" }
        set { store.putString(Self.keyIgnoredUpdateTag, value: newValue) }
    }

    public var updateSnoozedUntil: Int64 {
        get { store.getLong(Self.keyUpdateSnoozedUntil, default: 0) }
        set { store.putLong(Self.keyUpdateSnoozedUntil, value: newValue) }
    }

    // ------------------- Live TV / M3U -------------------

    /// Link zur eigenen Liste: enthält bei IPTV Benutzername und Passwort, darum im Schlüsselbund
    /// (Keychain) statt in den normalen Einstellungen. Ein alter Eintrag wird beim ersten Lesen umgezogen.
    public var customM3uUrl: String {
        get {
            if let secret = SecretStore.read(Self.keyCustomM3uUrl) { return secret }
            let legacy = store.getString(Self.keyCustomM3uUrl, default: "") ?? ""
            if !legacy.isEmpty, SecretStore.write(Self.keyCustomM3uUrl, legacy) {
                store.putString(Self.keyCustomM3uUrl, value: "")
            }
            return legacy
        }
        set {
            if newValue.isEmpty {
                SecretStore.delete(Self.keyCustomM3uUrl)
                store.putString(Self.keyCustomM3uUrl, value: "")
            } else if SecretStore.write(Self.keyCustomM3uUrl, newValue) {
                store.putString(Self.keyCustomM3uUrl, value: "")
            } else {
                store.putString(Self.keyCustomM3uUrl, value: newValue)
            }
        }
    }

    /// Eigener Ordner mit M3U-Dateien als Lesezeichen (Base64), damit die App ihn nach Neustarts weiter lesen darf.
    public var m3uFolderBookmark: String {
        get { store.getString(Self.keyM3uFolderBookmark, default: "") ?? "" }
        set { store.putString(Self.keyM3uFolderBookmark, value: newValue) }
    }

    /// Anzeigename des Ordners (z. B. "IPTV").
    public var m3uFolderName: String {
        get { store.getString(Self.keyM3uFolderName, default: "") ?? "" }
        set { store.putString(Self.keyM3uFolderName, value: newValue) }
    }

    // ------------------- Merkliste (Watchlist) -------------------

    public func isInWatchlist(_ slug: String) -> Bool {
        let clean = cleanSlug(slug)
        return watchlist.contains { $0.cleanSlug == clean }
    }

    @discardableResult
    public func toggleWatchlist(_ card: AnimeCard) -> Bool {
        var current = watchlist
        let clean = card.cleanSlug
        let added: Bool
        let now = Self.nowMs()
        if let idx = current.firstIndex(where: { $0.cleanSlug == clean }) {
            current.remove(at: idx)
            added = false
            var removed = watchlistRemoved
            removed[clean] = now
            var addedStamps = watchlistAdded
            addedStamps[clean] = nil
            saveWatchlistStamps(added: addedStamps, removed: removed)
        } else {
            current.insert(
                AnimeCard(
                    slug: clean,
                    title: card.title,
                    coverUrl: card.coverUrl,
                    genreOrSubtitle: card.genreOrSubtitle,
                    rating: card.rating
                ),
                at: 0
            )
            added = true
            var addedStamps = watchlistAdded
            addedStamps[clean] = now
            var removed = watchlistRemoved
            removed[clean] = nil
            saveWatchlistStamps(added: addedStamps, removed: removed)
        }
        if let data = try? encoder.encode(current),
           let json = String(data: data, encoding: .utf8) {
            store.putString(Self.keyWatchlist, value: json)
        }
        watchlist = current
        localEdits.send(())
        return added
    }

    private func saveWatchlistStamps(added: [String: Int64], removed: [String: Int64]) {
        if added != watchlistAdded {
            watchlistAdded = added
            writeLongMap(Self.keyWatchlistAdded, added)
        }
        if removed != watchlistRemoved {
            watchlistRemoved = removed
            writeLongMap(Self.keyWatchlistRemoved, removed)
        }
    }

    private func readWatchlist() -> [AnimeCard] {
        guard let raw = store.getString(Self.keyWatchlist, default: nil),
              let data = raw.data(using: .utf8),
              let list = try? decoder.decode([AnimeCard].self, from: data) else {
            return []
        }
        return list
    }

    // ------------------- Weiterschauen & Episoden-Fortschritt -------------------

    public func saveWatchProgress(_ entry: WatchProgressEntry) {
        var current = progressList
        let cleanEntrySlug = cleanSlug(entry.animeSlug)
        let normalizedEntry = WatchProgressEntry(
            animeSlug: cleanEntrySlug,
            animeTitle: entry.animeTitle,
            coverUrl: entry.coverUrl,
            seasonLabel: entry.seasonLabel,
            episodeNumber: entry.episodeNumber,
            episodeTitle: entry.episodeTitle,
            episodePath: AniWorldPaths.normalize(entry.episodePath),
            preferredLangKey: entry.preferredLangKey,
            positionMs: entry.positionMs,
            durationMs: entry.durationMs,
            updatedAt: entry.updatedAt
        )
        current.removeAll { cleanSlug($0.animeSlug) == cleanEntrySlug }
        current.insert(normalizedEntry, at: 0)
        let trimmed = Array(current.prefix(40))
        if let data = try? encoder.encode(trimmed),
           let json = String(data: data, encoding: .utf8) {
            store.putString(Self.keyProgress, value: json)
        }
        progressList = trimmed

        // Ab 85 % Fortschritt Folge automatisch als gesehen markieren
        if entry.durationMs > 0 && Double(entry.positionMs) / Double(entry.durationMs) >= 0.85 {
            markEpisodeWatched(entry.episodePath)
        }
        localEdits.send(())
    }

    public func getProgressForAnime(_ slug: String) -> WatchProgressEntry? {
        let clean = cleanSlug(slug)
        return progressList.first { cleanSlug($0.animeSlug) == clean }
    }

    public func getSavedPositionForEpisode(_ episodePath: String) -> Int64 {
        let key = AniWorldPaths.normalize(episodePath)
        guard let entry = progressList.first(where: { $0.episodePath == key }) else {
            return 0
        }
        // Wenn bereits zu > 93 % beendet, wieder von vorne starten
        if entry.durationMs > 0 && Double(entry.positionMs) / Double(entry.durationMs) >= 0.93 {
            return 0
        }
        return entry.positionMs
    }

    public func removeFromContinueWatching(_ slug: String) {
        let clean = cleanSlug(slug)
        let updated = progressList.filter { cleanSlug($0.animeSlug) != clean }
        if let data = try? encoder.encode(updated),
           let json = String(data: data, encoding: .utf8) {
            store.putString(Self.keyProgress, value: json)
        }
        progressList = updated
        // Merken, damit der Titel nicht beim nächsten Abgleich vom PC zurückkommt
        progressRemoved[clean] = Self.nowMs()
        writeLongMap(Self.keyProgressRemoved, progressRemoved)
        localEdits.send(())
    }

    private func readProgressList() -> [WatchProgressEntry] {
        guard let raw = store.getString(Self.keyProgress, default: nil),
              let data = raw.data(using: .utf8),
              let list = try? decoder.decode([WatchProgressEntry].self, from: data) else {
            return []
        }
        return list
    }

    // ------------------- Gesehene Folgen -------------------

    public func markEpisodeWatched(_ episodePath: String) {
        var updated = watchedEpisodes
        if updated.insert(AniWorldPaths.normalize(episodePath)).inserted {
            store.putStringSet(Self.keyWatchedEps, value: updated)
            watchedEpisodes = updated
            localEdits.send(())
        }
    }

    public func isEpisodeWatched(_ episodePath: String) -> Bool {
        watchedEpisodes.contains(AniWorldPaths.normalize(episodePath))
    }

    private func readWatchedEpisodes() -> Set<String> {
        store.getStringSet(Self.keyWatchedEps, default: [])
    }

    // ------------------- Abgleich mit dem Sync-Gerät -------------------

    /// Aktueller Stand für den Abgleich (gesehene Folgen, Weiterschauen, Merkliste).
    public func exportSyncState() -> SyncState {
        SyncState(
            watched: Array(watchedEpisodes),
            progress: progressList,
            progressRemoved: progressRemoved,
            watchlist: watchlist.map { SyncWatchlistItem.from($0, addedAt: watchlistAdded[$0.cleanSlug] ?? 0) },
            watchlistRemoved: watchlistRemoved
        )
    }

    /// Führt den Stand eines anderen Geräts mit dem eigenen zusammen und speichert das Ergebnis.
    /// Gibt den zusammengeführten Stand zurück.
    @discardableResult
    public func applySyncState(_ remote: SyncState) -> SyncState {
        let merged = WatchSync.merge(exportSyncState(), remote)

        let watched = Set(merged.watched)
        if watched != watchedEpisodes {
            store.putStringSet(Self.keyWatchedEps, value: watched)
            watchedEpisodes = watched
        }

        if merged.progress != progressList {
            if let data = try? encoder.encode(merged.progress),
               let json = String(data: data, encoding: .utf8) {
                store.putString(Self.keyProgress, value: json)
            }
            progressList = merged.progress
        }
        if merged.progressRemoved != progressRemoved {
            progressRemoved = merged.progressRemoved
            writeLongMap(Self.keyProgressRemoved, progressRemoved)
        }

        // Wie beim Hinzufügen: auf der Merkliste steht immer der bereinigte Slug
        let cards = merged.watchlist.map { item -> AnimeCard in
            let card = item.toCard()
            return AnimeCard(
                slug: card.cleanSlug,
                title: card.title,
                coverUrl: card.coverUrl,
                genreOrSubtitle: card.genreOrSubtitle,
                rating: card.rating
            )
        }
        if cards != watchlist {
            if let data = try? encoder.encode(cards),
               let json = String(data: data, encoding: .utf8) {
                store.putString(Self.keyWatchlist, value: json)
            }
            watchlist = cards
        }
        var addedStamps: [String: Int64] = [:]
        for item in merged.watchlist where item.addedAt > 0 {
            addedStamps[WatchSync.cleanSlug(item.slug)] = item.addedAt
        }
        saveWatchlistStamps(added: addedStamps, removed: merged.watchlistRemoved)
        return merged
    }

    private func readLongMap(_ key: String) -> [String: Int64] {
        guard let raw = store.getString(key, default: nil),
              let data = raw.data(using: .utf8),
              let map = try? decoder.decode([String: Int64].self, from: data) else {
            return [:]
        }
        return map
    }

    private func writeLongMap(_ key: String, _ map: [String: Int64]) {
        if let data = try? encoder.encode(map), let json = String(data: data, encoding: .utf8) {
            store.putString(key, value: json)
        }
    }

    private static func nowMs() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000)
    }

    // ------------------- Umstellung auf AniWorld v2 -------------------

    /// AniWorld hat beim Redesign die Pfade geändert ("/anime/stream/…" -> "/anime/…"). Gesehene Folgen und
    /// Fortschritt sind über den Pfad verknüpft und werden deshalb einmalig umgeschrieben.
    private func migrateLegacyEpisodePaths() {
        let migratedWatched = Set(watchedEpisodes.map { AniWorldPaths.normalize($0) })
        if migratedWatched != watchedEpisodes {
            store.putStringSet(Self.keyWatchedEps, value: migratedWatched)
            watchedEpisodes = migratedWatched
        }

        let migratedProgress = progressList.map { entry -> WatchProgressEntry in
            let normalized = AniWorldPaths.normalize(entry.episodePath)
            guard normalized != entry.episodePath else { return entry }
            return WatchProgressEntry(
                animeSlug: entry.animeSlug,
                animeTitle: entry.animeTitle,
                coverUrl: entry.coverUrl,
                seasonLabel: entry.seasonLabel,
                episodeNumber: entry.episodeNumber,
                episodeTitle: entry.episodeTitle,
                episodePath: normalized,
                preferredLangKey: entry.preferredLangKey,
                positionMs: entry.positionMs,
                durationMs: entry.durationMs,
                updatedAt: entry.updatedAt
            )
        }
        if migratedProgress != progressList {
            if let data = try? encoder.encode(migratedProgress),
               let json = String(data: data, encoding: .utf8) {
                store.putString(Self.keyProgress, value: json)
            }
            progressList = migratedProgress
        }
    }

    private func cleanSlug(_ raw: String) -> String {
        AnimeCard(slug: raw, title: "", coverUrl: "").cleanSlug
    }
}
