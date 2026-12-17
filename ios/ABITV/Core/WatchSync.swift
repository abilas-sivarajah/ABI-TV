import Foundation

/// Eintrag der Merkliste mit dem Zeitpunkt, zu dem er hinzugefügt wurde (0 = vor dem Abgleich, unbekannt).
/// Entspricht `SyncWatchlistItem` in `WatchSync.kt`.
public struct SyncWatchlistItem: Codable, Equatable, Sendable {
    public var slug: String
    public var title: String
    public var coverUrl: String
    public var genreOrSubtitle: String
    public var rating: String
    public var addedAt: Int64

    enum CodingKeys: String, CodingKey {
        case slug, title, coverUrl, genreOrSubtitle, rating, addedAt
    }

    public init(
        slug: String,
        title: String = "",
        coverUrl: String = "",
        genreOrSubtitle: String = "",
        rating: String = "",
        addedAt: Int64 = 0
    ) {
        self.slug = slug
        self.title = title
        self.coverUrl = coverUrl
        self.genreOrSubtitle = genreOrSubtitle
        self.rating = rating
        self.addedAt = addedAt
    }

    /// Fehlende Felder werden leer statt die ganze Antwort zu verwerfen.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        slug = (try? c.decodeIfPresent(String.self, forKey: .slug)) ?? ""
        title = (try? c.decodeIfPresent(String.self, forKey: .title)) ?? ""
        coverUrl = (try? c.decodeIfPresent(String.self, forKey: .coverUrl)) ?? ""
        genreOrSubtitle = (try? c.decodeIfPresent(String.self, forKey: .genreOrSubtitle)) ?? ""
        rating = (try? c.decodeIfPresent(String.self, forKey: .rating)) ?? ""
        addedAt = (try? c.decodeIfPresent(Int64.self, forKey: .addedAt)) ?? 0
    }

    public func toCard() -> AnimeCard {
        AnimeCard(slug: slug, title: title, coverUrl: coverUrl, genreOrSubtitle: genreOrSubtitle, rating: rating)
    }

    public static func from(_ card: AnimeCard, addedAt: Int64) -> SyncWatchlistItem {
        SyncWatchlistItem(
            slug: card.slug,
            title: card.title,
            coverUrl: card.coverUrl,
            genreOrSubtitle: card.genreOrSubtitle,
            rating: card.rating,
            addedAt: addedAt
        )
    }
}

/// Stand, den das iPhone mit seinem Sync-Gerät (PC oder Fernseher) austauscht: gesehene Folgen,
/// "Weiterschauen" und Merkliste. Gleiches JSON-Format wie `SyncState` in `WatchSync.kt`.
public struct SyncState: Codable, Equatable, Sendable {
    public var version: Int
    /// Pfade der gesehenen Folgen.
    public var watched: [String]
    /// "Weiterschauen": je Titel die zuletzt geschaute Folge mit Stelle.
    public var progress: [WatchProgressEntry]
    /// Aus "Weiterschauen" entfernte Titel (Slug -> Zeitpunkt in ms).
    public var progressRemoved: [String: Int64]
    public var watchlist: [SyncWatchlistItem]
    /// Von der Merkliste entfernte Titel (Slug -> Zeitpunkt in ms).
    public var watchlistRemoved: [String: Int64]

    enum CodingKeys: String, CodingKey {
        case version, watched, progress, progressRemoved, watchlist, watchlistRemoved
    }

    public init(
        watched: [String] = [],
        progress: [WatchProgressEntry] = [],
        progressRemoved: [String: Int64] = [:],
        watchlist: [SyncWatchlistItem] = [],
        watchlistRemoved: [String: Int64] = [:]
    ) {
        self.version = WatchSync.formatVersion
        self.watched = watched
        self.progress = progress
        self.progressRemoved = progressRemoved
        self.watchlist = watchlist
        self.watchlistRemoved = watchlistRemoved
    }

    /// Verträgt fehlende Felder und einzelne kaputte Einträge (andere App-Versionen, alte Daten).
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = (try? c.decodeIfPresent(Int.self, forKey: .version)) ?? WatchSync.formatVersion
        watched = ((try? c.decodeIfPresent([String?].self, forKey: .watched)) ?? []).compactMap { $0 }
        progress = ((try? c.decodeIfPresent([LossyProgressEntry].self, forKey: .progress)) ?? []).compactMap { $0.entry }
        progressRemoved = (try? c.decodeIfPresent([String: Int64].self, forKey: .progressRemoved)) ?? [:]
        watchlist = ((try? c.decodeIfPresent([LossyWatchlistItem].self, forKey: .watchlist)) ?? []).compactMap { $0.item }
        watchlistRemoved = (try? c.decodeIfPresent([String: Int64].self, forKey: .watchlistRemoved)) ?? [:]
    }
}

/// Liest einen Eintrag aus "Weiterschauen"; fehlt Slug oder Folge, wird er übersprungen statt alles zu verwerfen.
private struct LossyProgressEntry: Decodable {
    let entry: WatchProgressEntry?

    enum CodingKeys: String, CodingKey {
        case animeSlug, animeTitle, coverUrl, seasonLabel, episodeNumber, episodeTitle
        case episodePath, preferredLangKey, positionMs, durationMs, updatedAt
    }

    init(from decoder: Decoder) throws {
        guard let c = try? decoder.container(keyedBy: CodingKeys.self) else {
            entry = nil
            return
        }
        let slug = (try? c.decodeIfPresent(String.self, forKey: .animeSlug)) ?? ""
        let path = (try? c.decodeIfPresent(String.self, forKey: .episodePath)) ?? ""
        guard !slug.isEmpty, !path.isEmpty else {
            entry = nil
            return
        }
        entry = WatchProgressEntry(
            animeSlug: slug,
            animeTitle: (try? c.decodeIfPresent(String.self, forKey: .animeTitle)) ?? "",
            coverUrl: (try? c.decodeIfPresent(String.self, forKey: .coverUrl)) ?? "",
            seasonLabel: (try? c.decodeIfPresent(String.self, forKey: .seasonLabel)) ?? "",
            episodeNumber: (try? c.decodeIfPresent(Int.self, forKey: .episodeNumber)) ?? 0,
            episodeTitle: (try? c.decodeIfPresent(String.self, forKey: .episodeTitle)) ?? "",
            episodePath: path,
            preferredLangKey: (try? c.decodeIfPresent(Int.self, forKey: .preferredLangKey)) ?? 0,
            positionMs: (try? c.decodeIfPresent(Int64.self, forKey: .positionMs)) ?? 0,
            durationMs: (try? c.decodeIfPresent(Int64.self, forKey: .durationMs)) ?? 0,
            updatedAt: (try? c.decodeIfPresent(Int64.self, forKey: .updatedAt)) ?? 0
        )
    }
}

private struct LossyWatchlistItem: Decodable {
    let item: SyncWatchlistItem?

    init(from decoder: Decoder) throws {
        let decoded = try? SyncWatchlistItem(from: decoder)
        item = (decoded?.slug.isEmpty ?? true) ? nil : decoded
    }
}

/// Regeln zum Zusammenführen zweier Stände – 1:1 wie `WatchSync.kt`, damit iPhone, Android, PC und
/// Fernseher zum selben Ergebnis kommen.
public enum WatchSync {
    public static let formatVersion = 1
    /// Gleiche Grenze wie die Liste "Weiterschauen" im Speicher.
    public static let maxProgress = 40
    /// Entfernt-Vermerke je Liste; ältere fallen weg, damit der Stand nicht endlos wächst.
    public static let maxRemoved = 1000

    /// Führt zwei Stände zusammen:
    /// - Gesehene Folgen: was auf einem Gerät gesehen ist, gilt überall als gesehen.
    /// - Weiterschauen: je Titel gewinnt der zuletzt gespeicherte Eintrag; entfernt bleibt entfernt,
    ///   bis danach wieder geschaut wird.
    /// - Merkliste: je Titel gewinnt die letzte Aktion (hinzugefügt oder entfernt).
    public static func merge(_ local: SyncState, _ remote: SyncState) -> SyncState {
        let a = sanitize(local)
        let b = sanitize(remote)

        let watched = Array(Set(a.watched + b.watched)).sorted()

        let progressRemoved = mergeRemoved(a.progressRemoved, b.progressRemoved)
        var progressKeys: [String] = []
        var newestProgress: [String: WatchProgressEntry] = [:]
        for entry in a.progress + b.progress {
            let key = cleanSlug(entry.animeSlug)
            if let current = newestProgress[key] {
                if isNewer(entry, than: current) { newestProgress[key] = entry }
            } else {
                progressKeys.append(key)
                newestProgress[key] = entry
            }
        }
        let progress = stableSortedDescending(
            progressKeys.compactMap { key -> WatchProgressEntry? in
                guard let entry = newestProgress[key] else { return nil }
                if let removedAt = progressRemoved[key], entry.updatedAt <= removedAt { return nil }
                return entry
            },
            by: { $0.updatedAt }
        )
        let trimmedProgress = Array(progress.prefix(maxProgress))

        let watchlistRemoved = mergeRemoved(a.watchlistRemoved, b.watchlistRemoved)
        var cardKeys: [String] = []
        var newestCards: [String: SyncWatchlistItem] = [:]
        for item in a.watchlist + b.watchlist {
            let key = cleanSlug(item.slug)
            if let current = newestCards[key] {
                if item.addedAt > current.addedAt { newestCards[key] = item }
            } else {
                cardKeys.append(key)
                newestCards[key] = item
            }
        }
        // Stabile Sortierung: Einträge ohne Zeitpunkt (von vor dem Abgleich) behalten ihre Reihenfolge
        let watchlist = stableSortedDescending(
            cardKeys.compactMap { key -> SyncWatchlistItem? in
                guard let item = newestCards[key] else { return nil }
                if let removedAt = watchlistRemoved[key], item.addedAt <= removedAt { return nil }
                return item
            },
            by: { $0.addedAt }
        )

        return SyncState(
            watched: watched,
            progress: trimmedProgress,
            progressRemoved: progressRemoved,
            watchlist: watchlist,
            watchlistRemoved: watchlistRemoved
        )
    }

    public static func toJson(_ state: SyncState) -> Data? {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.withoutEscapingSlashes]
        return try? encoder.encode(sanitize(state))
    }

    /// Liest einen Stand; nil, wenn das JSON kaputt ist. Fehlende Felder werden leer.
    public static func fromJson(_ data: Data) -> SyncState? {
        guard let state = try? JSONDecoder().decode(SyncState.self, from: data) else { return nil }
        return sanitize(state)
    }

    /// Leere Einträge entfernen, alte AniWorld-Pfade umschreiben, Slugs der Entfernt-Vermerke bereinigen.
    public static func sanitize(_ state: SyncState) -> SyncState {
        let watched = state.watched
            .filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
            .map { AniWorldPaths.normalize($0) }
        let progress = state.progress
            .filter { !$0.animeSlug.trimmingCharacters(in: .whitespaces).isEmpty && !$0.episodePath.trimmingCharacters(in: .whitespaces).isEmpty }
            .map { entry -> WatchProgressEntry in
                let path = AniWorldPaths.normalize(entry.episodePath)
                guard path != entry.episodePath else { return entry }
                return WatchProgressEntry(
                    animeSlug: entry.animeSlug,
                    animeTitle: entry.animeTitle,
                    coverUrl: entry.coverUrl,
                    seasonLabel: entry.seasonLabel,
                    episodeNumber: entry.episodeNumber,
                    episodeTitle: entry.episodeTitle,
                    episodePath: path,
                    preferredLangKey: entry.preferredLangKey,
                    positionMs: entry.positionMs,
                    durationMs: entry.durationMs,
                    updatedAt: entry.updatedAt
                )
            }
        let watchlist = state.watchlist.filter { !$0.slug.trimmingCharacters(in: .whitespaces).isEmpty }
        return SyncState(
            watched: watched,
            progress: progress,
            progressRemoved: cleanRemoved(state.progressRemoved),
            watchlist: watchlist,
            watchlistRemoved: cleanRemoved(state.watchlistRemoved)
        )
    }

    /// Gleiche Regeln wie die Karten selbst (z. B. "/anime/stream/x/staffel-1" -> "x").
    public static func cleanSlug(_ raw: String) -> String {
        AnimeCard(slug: raw, title: "", coverUrl: "").cleanSlug
    }

    private static func isNewer(_ candidate: WatchProgressEntry, than current: WatchProgressEntry) -> Bool {
        if candidate.updatedAt != current.updatedAt { return candidate.updatedAt > current.updatedAt }
        // Gleicher Zeitpunkt: fest nach Folge und Stelle entscheiden, damit beide Geräte dasselbe wählen
        if candidate.episodePath != current.episodePath { return candidate.episodePath > current.episodePath }
        return candidate.positionMs > current.positionMs
    }

    private static func mergeRemoved(_ a: [String: Int64], _ b: [String: Int64]) -> [String: Int64] {
        var merged = a
        for (key, at) in b { merged[key] = max(merged[key] ?? Int64.min, at) }
        let kept = merged
            .sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }
            .prefix(maxRemoved)
        return Dictionary(uniqueKeysWithValues: kept.map { ($0.key, $0.value) })
    }

    private static func cleanRemoved(_ raw: [String: Int64]) -> [String: Int64] {
        var result: [String: Int64] = [:]
        for (key, at) in raw where !key.trimmingCharacters(in: .whitespaces).isEmpty {
            let clean = cleanSlug(key)
            result[clean] = max(result[clean] ?? Int64.min, at)
        }
        return result
    }

    /// Absteigend sortieren; bei Gleichstand bleibt die bisherige Reihenfolge (Swift garantiert das sonst nicht).
    private static func stableSortedDescending<T>(_ items: [T], by key: (T) -> Int64) -> [T] {
        items.enumerated()
            .sorted { lhs, rhs in
                let l = key(lhs.element), r = key(rhs.element)
                return l != r ? l > r : lhs.offset < rhs.offset
            }
            .map { $0.element }
    }
}
