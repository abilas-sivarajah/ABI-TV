import Foundation

/// Vollständiger Scraper für https://aniworld.to (entspricht `AniWorldScraper.kt` aus `:shared`).
public enum AniWorldScraper {

    private struct CatalogEntry: Sendable {
        let card: AnimeCard
        let alternativeTitles: [String]
    }

    private static let lock = NSLock()
    private static var detailCache: [String: AnimeDetail] = [:]
    private static var coverCache: [String: String] = [:]
    private static var atoZCatalog: [CatalogEntry]?
    /// Startseite kurz merken: "Neu" liest dasselbe Regal und soll die Seite nicht ein zweites Mal laden.
    private static var homeHtmlCache: (loadedAt: Date, html: String)?
    private static let homeCacheSeconds: TimeInterval = 120

    public static let genreCategories: [(String, String)] = [
        ("beliebt", "🔥 Beliebte Animes"),
        ("neu", "✨ Neue Animes"),
        ("action", "⚔️ Action"),
        ("abenteuer", "🗺️ Abenteuer"),
        ("fantasy", "🪄 Fantasy"),
        ("romanze", "❤️ Romanze"),
        ("komodie", "😂 Komödie"),
        ("drama", "🎭 Drama"),
        ("mystery", "🕵️ Mystery"),
        ("scifi", "🚀 Sci-Fi"),
        ("isekai", "🌌 Isekai / Andere Welt"),
        ("fighting-shounen", "🥊 Fighting-Shounen"),
        ("thriller", "🔪 Thriller"),
        ("horror", "👻 Horror"),
        ("sport", "⚽ Sport")
    ]

    private static func fetchHomeHtml(allowCached: Bool) async throws -> String {
        if allowCached, let cached = lock.withLock({ homeHtmlCache }),
           Date().timeIntervalSince(cached.loadedAt) < homeCacheSeconds {
            return cached.html
        }
        let (_, html) = try await HttpClient.getHtml(HttpClient.baseUrl, requireSuccess: true)
        lock.withLock { homeHtmlCache = (Date(), html) }
        return html
    }

    public static func fetchHomeCatalog() async throws -> [CatalogSection] {
        let html = try await fetchHomeHtml(allowCached: false)
        var sections = parseHomeSections(html)
        if sections.isEmpty {
            let popular = (try? await fetchCategoryOrGenre("beliebt")) ?? []
            if !popular.isEmpty {
                sections.append(CatalogSection(id: "popular", title: "🔥 Beliebte Animes", items: popular))
            }
        }
        return sections
    }

    public static func parseHomeSections(_ html: String) -> [CatalogSection] {
        var sections: [CatalogSection] = []

        // 1. Neues AniWorld-v2-Layout: horizontale Regale (ul.v2-shelf__track[aria-label])
        let skipLabels: Set<String> = ["Angesagt – Heute", "Angesagt – Woche"]
        let shelves = HtmlParser.elements(in: html, withClass: "v2-shelf__track")
        for (idx, shelf) in shelves.enumerated() {
            let rawLabel = HtmlParser.attr(shelf.openTag, "aria-label")
            if skipLabels.contains(rawLabel) { continue }
            let cards = parseCoverListItems(shelf.html)
            guard !cards.isEmpty else { continue }
            let title: String
            switch rawLabel {
            case "Angesagt – Aktuell": title = "🔥 Angesagt"
            case "Neu auf AniWorld": title = "✨ Neu auf AniWorld"
            case "Angesagt – Monat": title = "🏆 Beliebt diesen Monat"
            case "Entdecken": title = "🧭 Entdecken"
            default: title = rawLabel.isEmpty ? "Animes" : rawLabel
            }
            sections.append(CatalogSection(id: "home_shelf_\(idx)", title: title, items: cards))
        }

        // 2. Fallback für älteres Layout (.carousel & .seriesListContainer)
        if sections.isEmpty {
            for (idx, carousel) in HtmlParser.elements(in: html, withClass: "carousel").enumerated() {
                let heading = HtmlParser.firstMatch(in: carousel.html, pattern: #"<h2[^>]*>(.*?)</h2>"#)
                    .map { HtmlParser.stripTagsAndDecode($0) } ?? ""
                let cards = parseCoverListItems(carousel.html)
                if !heading.isEmpty && !cards.isEmpty {
                    sections.append(
                        CatalogSection(
                            id: "home_carousel_\(idx)",
                            title: heading,
                            items: cards
                        )
                    )
                }
            }

            if let lastContainer = HtmlParser.elements(in: html, withClass: "seriesListContainer").last {
                let watchingNow = parseCoverListItems(lastContainer.html)
                if !watchingNow.isEmpty {
                    sections.append(
                        CatalogSection(
                            id: "home_watching_now",
                            title: "👀 Das sehen andere Nutzer gerade",
                            items: watchingNow
                        )
                    )
                }
            }
        }

        if sections.isEmpty {
            let fallbackCards = parseCoverListItems(html)
            if !fallbackCards.isEmpty {
                sections.append(CatalogSection(id: "home_all", title: "🔥 Beliebte Animes", items: fallbackCards))
            }
        }
        return sections
    }

    /// Titel einer Kategorie bzw. eines Genres; Genres blättern auf AniWorld v2 mit "?page=2" …
    public static func fetchCategoryOrGenre(_ categoryKey: String, page: Int = 1) async throws -> [AnimeCard] {
        let lower = categoryKey.lowercased()
        // "/neu" liefert seit dem Redesign 404 – Neuheiten liegen im "Neu auf AniWorld"-Regal der Startseite
        if lower == "neu" || lower == "new" {
            if page > 1 { return [] }
            let html = try await fetchHomeHtml(allowCached: true)
            // Ohne das Regal lieber nichts zeigen als beliebige Titel der Startseite als "neu"
            guard let newShelf = HtmlParser.elements(in: html, withClass: "v2-shelf__track")
                .first(where: { HtmlParser.attr($0.openTag, "aria-label") == "Neu auf AniWorld" }) else {
                return []
            }
            return parseCoverListItems(newShelf.html)
        }

        let path: String
        switch lower {
        case "beliebt", "popular": path = "/beliebte-animes"
        case "isekai": path = "/genre/fantasy"
        case "komoedie": path = "/genre/komodie"
        default: path = "/genre/\(lower)"
        }
        // Nur Genres sind seitenweise; "Beliebt" ist eine einzige Liste – Seite 2 wäre wieder Seite 1
        if page > 1 && !path.hasPrefix("/genre/") { return [] }
        let pagedPath = page > 1 ? "\(path)?page=\(page)" : path
        let (_, html) = try await HttpClient.getHtml(pagedPath, requireSuccess: true)
        return parseCoverListItems(html)
    }

    public static func parseCoverListItems(_ html: String) -> [AnimeCard] {
        var seen = Set<String>()
        var result: [AnimeCard] = []

        let anchorMatches = HtmlParser.allMatches(
            in: html,
            pattern: #"(<a\b[^>]*href=["'](?:/anime/|https?://aniworld\.to/anime/)[^"']+["'][^>]*>.*?</a>)"#
        )

        for match in anchorMatches {
            guard let anchorHtml = match.first else { continue }
            let href = HtmlParser.attr(anchorHtml, "href")
            guard !href.isEmpty, !href.contains("/staffel-"), !href.contains("/episode-") else { continue }

            let cleanSlug = extractSlug(href)
            guard !cleanSlug.isEmpty, !seen.contains(cleanSlug) else { continue }

            let imgTag = HtmlParser.firstMatch(in: anchorHtml, pattern: #"(<img\b[^>]*>)"#) ?? ""
            let coverUrl = extractImageUrl(from: imgTag)
            guard !coverUrl.isEmpty else { continue }

            seen.insert(cleanSlug)
            lock.withLock { coverCache[cleanSlug] = coverUrl }

            let rawTitle = extractCardTitle(anchorHtml: anchorHtml, imgTag: imgTag, cleanSlug: cleanSlug)
            let genre = HtmlParser.elements(in: anchorHtml, withClass: "v2-poster__sub").first?.text
                ?? HtmlParser.firstMatch(in: anchorHtml, pattern: #"<small[^>]*>(.*?)</small>"#)
                    .map { HtmlParser.stripTagsAndDecode($0) }
                ?? ""

            result.append(
                AnimeCard(
                    slug: cleanSlug,
                    title: cleanTitle(rawTitle),
                    coverUrl: coverUrl,
                    genreOrSubtitle: genre
                )
            )
        }
        return result
    }

    private static func extractSlug(_ raw: String) -> String {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        for prefix in ["https://aniworld.to", "http://aniworld.to"] {
            if s.hasPrefix(prefix) { s = String(s.dropFirst(prefix.count)) }
        }
        if s.hasPrefix("/anime/stream/") {
            s = String(s.dropFirst("/anime/stream/".count))
        } else if s.hasPrefix("/anime/") {
            s = String(s.dropFirst("/anime/".count))
        }
        if let slashIdx = s.firstIndex(of: "/") {
            s = String(s[..<slashIdx])
        }
        if let qIdx = s.firstIndex(of: "?") {
            s = String(s[..<qIdx])
        }
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func normalizeAniWorldPath(_ path: String) -> String {
        AniWorldPaths.normalize(path)
    }

    private static func extractImageUrl(from imgTag: String) -> String {
        guard !imgTag.isEmpty else { return "" }
        for attrName in ["data-src", "src"] {
            let normalized = HttpClient.normalizeImageUrl(HtmlParser.attr(imgTag, attrName))
            if !normalized.isEmpty { return normalized }
        }
        return ""
    }

    private static func extractCardTitle(anchorHtml: String, imgTag: String, cleanSlug: String) -> String {
        if let posterTitle = HtmlParser.elements(in: anchorHtml, withClass: "v2-poster__title").first {
            let attrTitle = HtmlParser.attr(posterTitle.openTag, "title")
            if !attrTitle.isEmpty { return attrTitle }
            let withoutHidden = posterTitle.html.replacingOccurrences(
                of: #"<span\b[^>]*visually-hidden[^>]*>.*?</span>"#,
                with: "",
                options: [.regularExpression, .caseInsensitive]
            )
            let stripped = HtmlParser.stripTagsAndDecode(withoutHidden)
            if !stripped.isEmpty { return stripped }
        }
        if let h3 = HtmlParser.firstMatch(in: anchorHtml, pattern: #"<h3[^>]*>(.*?)</h3>"#) {
            let stripped = HtmlParser.stripTagsAndDecode(h3)
            if !stripped.isEmpty { return stripped }
        }
        let imgAlt = HtmlParser.attr(imgTag, "alt")
        if !imgAlt.isEmpty { return imgAlt }

        let anchorTitle = HtmlParser.attr(anchorHtml, "title")
            .components(separatedBy: " Stream").first?
            .components(separatedBy: " Anime").first?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !anchorTitle.isEmpty { return anchorTitle }

        return cleanSlug.replacingOccurrences(of: "-", with: " ").capitalized
    }

    // ------------------- Suche in der kompletten A–Z-Liste -------------------

    private static func loadAtoZ() async -> [CatalogEntry] {
        if let cached = lock.withLock({ atoZCatalog }), !cached.isEmpty {
            return cached
        }
        guard let (_, html) = try? await HttpClient.getHtml("/animes", requireSuccess: true) else {
            return []
        }
        let entries = parseAtoZ(html)
        if !entries.isEmpty {
            lock.withLock { atoZCatalog = entries }
        }
        return entries
    }

    private static func parseAtoZ(_ html: String) -> [CatalogEntry] {
        var seen = Set<String>()
        var entries: [CatalogEntry] = []

        // Neues Layout: <li class="series-item" data-search="..."><a href="/anime/<slug>">Titel</a></li>
        for li in HtmlParser.elements(in: html, withClass: "series-item") {
            guard let aTag = HtmlParser.firstMatch(in: li.html, pattern: #"(<a\b[^>]*href=["']/anime/[^"']+["'][^>]*>.*?</a>)"#) else {
                continue
            }
            let href = HtmlParser.attr(aTag, "href")
            guard !href.contains("/staffel-"), !href.contains("/episode-") else { continue }
            let slug = extractSlug(href)
            guard !slug.isEmpty, seen.insert(slug).inserted else { continue }
            let title = HtmlParser.stripTagsAndDecode(aTag)
                .replacingOccurrences(of: "\u{200C}", with: "")
                .replacingOccurrences(of: "\u{200B}", with: "")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard !title.isEmpty else { continue }
            let alternatives = HtmlParser.attr(li.openTag, "data-search")
                .components(separatedBy: ",")
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
            let cover = lock.withLock { coverCache[slug] ?? "" }
            entries.append(
                CatalogEntry(
                    card: AnimeCard(slug: slug, title: title, coverUrl: cover),
                    alternativeTitles: alternatives
                )
            )
        }

        if !entries.isEmpty { return entries }

        // Fallback für älteres Layout
        let matches = HtmlParser.allMatches(
            in: html,
            pattern: #"(<a\b[^>]*href=["']/anime/stream/[^"']+["'][^>]*data-alternative-title=[^>]*>.*?</a>)"#
        )
        for m in matches {
            guard let aTag = m.first else { continue }
            let slug = extractSlug(HtmlParser.attr(aTag, "href"))
            guard !slug.isEmpty, seen.insert(slug).inserted else { continue }
            let title = HtmlParser.stripTagsAndDecode(aTag)
                .replacingOccurrences(of: "\u{200C}", with: "")
                .replacingOccurrences(of: "\u{200B}", with: "")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard !title.isEmpty else { continue }
            let alternatives = HtmlParser.attr(aTag, "data-alternative-title")
                .components(separatedBy: ",")
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
            let cover = lock.withLock { coverCache[slug] ?? "" }
            entries.append(
                CatalogEntry(
                    card: AnimeCard(slug: slug, title: title, coverUrl: cover),
                    alternativeTitles: alternatives
                )
            )
        }
        return entries
    }

    public static func searchAnimes(_ query: String) async -> [AnimeCard] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return [] }

        let catalog = await loadAtoZ()
        guard !catalog.isEmpty else { return [] }

        var scored: [(CatalogEntry, Int)] = []
        for entry in catalog {
            if let pos = TitleSearch.matchPosition(title: entry.card.title, query: trimmed) {
                scored.append((entry, pos))
            } else if let altPos = entry.alternativeTitles.compactMap({ TitleSearch.matchPosition(title: $0, query: trimmed) }).min() {
                scored.append((entry, altPos + 100))
            }
        }
        scored.sort { lhs, rhs in
            lhs.1 != rhs.1 ? lhs.1 < rhs.1 : lhs.0.card.title.count < rhs.0.card.title.count
        }

        var seen = Set<String>()
        var results: [AnimeCard] = []
        for (entry, _) in scored {
            guard seen.insert(entry.card.slug).inserted else { continue }
            let cachedCover = lock.withLock { coverCache[entry.card.slug] ?? "" }
            results.append(
                AnimeCard(
                    slug: entry.card.slug,
                    title: entry.card.title,
                    coverUrl: cachedCover.isEmpty ? entry.card.coverUrl : cachedCover,
                    genreOrSubtitle: entry.card.genreOrSubtitle
                )
            )
            if results.count >= 40 { break }
        }

        // Für die ersten 14 Suchergebnisse die echten Cover parallel nachladen
        let limit = min(14, results.count)
        if limit > 0 {
            await withTaskGroup(of: (Int, String).self) { group in
                for index in 0..<limit {
                    let card = results[index]
                    if card.coverUrl.isEmpty {
                        group.addTask {
                            let cover = await fetchCoverOnly(card.cleanSlug)
                            return (index, cover)
                        }
                    }
                }
                for await (index, cover) in group {
                    if !cover.isEmpty && index < results.count {
                        let old = results[index]
                        results[index] = AnimeCard(
                            slug: old.slug,
                            title: old.title,
                            coverUrl: cover,
                            genreOrSubtitle: old.genreOrSubtitle,
                            rating: old.rating
                        )
                    }
                }
            }
        }

        return results
    }

    private static func fetchCoverOnly(_ slug: String) async -> String {
        if let existing = lock.withLock({ coverCache[slug] }), !existing.isEmpty {
            return existing
        }

        guard let (_, html) = try? await HttpClient.getHtml("/anime/\(slug)", requireSuccess: true) else {
            return ""
        }
        let url = extractDetailCover(html)
        if !url.isEmpty {
            lock.withLock { coverCache[slug] = url }
        }
        return url
    }

    private static func extractDetailCover(_ html: String) -> String {
        if let channelImg = HtmlParser.firstMatch(
            in: html,
            pattern: #"(<img\b[^>]*(?:data-src|src)=["'][^"']*/media/images/channel/[^"']*["'][^>]*>)"#
        ) {
            let url = extractImageUrl(from: channelImg)
            if !url.isEmpty { return url }
        }
        if let boxHtml = HtmlParser.firstMatch(in: html, pattern: #"class=["'][^"']*seriesCoverBox[^"']*["'][^>]*>(.*?)</div"#),
           let imgTag = HtmlParser.firstMatch(in: boxHtml, pattern: #"(<img\b[^>]*>)"#) {
            let url = extractImageUrl(from: imgTag)
            if !url.isEmpty { return url }
        }
        return ""
    }

    public static func fetchAnimeDetail(
        _ slugOrPath: String,
        seasonPathOverride: String? = nil
    ) async throws -> AnimeDetail {
        let cleanSlug = extractSlug(slugOrPath)
        let targetPath = seasonPathOverride.map { normalizeAniWorldPath($0) } ?? "/anime/\(cleanSlug)"

        if let cached = lock.withLock({ detailCache[targetPath] }) {
            return cached
        }

        let (finalUrl, html) = try await HttpClient.getHtml(targetPath, requireSuccess: true)
        let effectivePath = finalUrl.hasPrefix(HttpClient.baseUrl)
            ? String(finalUrl.dropFirst(HttpClient.baseUrl.count))
            : targetPath
        let detail = parseAnimeDetail(
            slug: cleanSlug,
            currentPath: effectivePath.isEmpty ? targetPath : effectivePath,
            html: html
        )

        // Leere Ergebnisse (z. B. Schutzseite statt Anime) nicht bis zum App-Neustart festhalten
        if !detail.episodes.isEmpty || !detail.seasons.isEmpty {
            lock.withLock { detailCache[targetPath] = detail }
        }
        return detail
    }

    public static func parseAnimeDetail(slug: String, currentPath: String, html: String) -> AnimeDetail {
        // Titel
        let heroTitle = HtmlParser.elements(in: html, withClass: "series-hero__title").first?.text ?? ""
        let titleBlock = HtmlParser.firstMatch(
            in: html,
            pattern: #"class=["'][^"']*series-title[^"']*["'][^>]*>.*?<h1[^>]*>(.*?)</h1>"#
        ) ?? ""
        let legacyTitle = HtmlParser.firstMatch(in: titleBlock, pattern: #"<span[^>]*>(.*?)</span>"#)
            .map { HtmlParser.stripTagsAndDecode($0) }
            ?? HtmlParser.stripTagsAndDecode(titleBlock)
        let h1Fallback = HtmlParser.firstMatch(in: html, pattern: #"<h1[^>]*>(.*?)</h1>"#)
            .map { HtmlParser.stripTagsAndDecode($0) } ?? ""
        let rawTitle = !heroTitle.isEmpty ? heroTitle : (!legacyTitle.isEmpty ? legacyTitle : h1Fallback)
        let title = rawTitle.isEmpty ? slug : cleanTitle(rawTitle)

        // Beschreibung
        let v2DescBody = HtmlParser.firstMatch(in: html, pattern: #"<span\b[^>]*data-desc-body[^>]*>(.*?)</span>"#)
            .map { HtmlParser.stripTagsAndDecode($0) } ?? ""
        let v2SeriesDesc = HtmlParser.elements(in: html, withClass: "series-desc").first?.text ?? ""
        let descTag = HtmlParser.firstMatch(in: html, pattern: #"(<p\b[^>]*class=["'][^"']*seri_des[^"']*["'][^>]*>.*?</p>)"#) ?? ""
        let fullDescAttr = HtmlParser.attr(descTag, "data-full-description")
        let legacyDesc = !fullDescAttr.isEmpty ? fullDescAttr : HtmlParser.stripTagsAndDecode(descTag)
        let description = !v2DescBody.isEmpty ? v2DescBody : (!v2SeriesDesc.isEmpty ? v2SeriesDesc : legacyDesc)

        // Cover & Backdrop
        let coverUrl = extractDetailCover(html)
        if !coverUrl.isEmpty {
            lock.withLock { coverCache[slug] = coverUrl }
        }

        let backdropImgTag = HtmlParser.firstMatch(
            in: html,
            pattern: #"(<img\b[^>]*(?:data-src|src)=["'][^"']*/media/images/backdrop/[^"']*["'][^>]*>)"#
        ) ?? ""
        var normalizedBackdrop = extractImageUrl(from: backdropImgTag)
        if normalizedBackdrop.isEmpty,
           let ogMeta = HtmlParser.firstMatch(in: html, pattern: #"(<meta\b[^>]*property=["']og:image["'][^>]*>)"#) {
            let content = HtmlParser.attr(ogMeta, "content")
            if content.contains("/media/images/backdrop/") {
                normalizedBackdrop = HttpClient.normalizeImageUrl(content)
            }
        }
        if normalizedBackdrop.isEmpty {
            let backdropTag = HtmlParser.firstMatch(in: html, pattern: #"(<[^>]*class=["'][^"']*seriesBackdrop[^"']*["'][^>]*>)"#) ?? ""
            let backdropStyle = HtmlParser.attr(backdropTag, "style")
            let backdropRaw = HtmlParser.firstMatch(in: backdropStyle, pattern: #"url\(['"]?([^'")]+)['"]?\)"#)
            normalizedBackdrop = HttpClient.normalizeImageUrl(backdropRaw)
        }
        let backdropUrl = normalizedBackdrop.isEmpty ? coverUrl : normalizedBackdrop

        // Jahre
        let metaBlock = HtmlParser.elements(in: html, withClass: "series-hero__meta").first?.html ?? ""
        let v2Years = HtmlParser.allMatches(in: metaBlock, pattern: #"<a\b[^>]*href=["']/jahr/[^"']*["'][^>]*>(.*?)</a>"#)
            .compactMap { $0.count > 1 ? HtmlParser.stripTagsAndDecode($0[1]) : nil }
            .filter { !$0.isEmpty }
        let startYear = v2Years.first
            ?? HtmlParser.firstMatch(in: html, pattern: #"itemprop=["']startDate["'][^>]*>.*?<a[^>]*>(.*?)</a>"#)
                .map { HtmlParser.stripTagsAndDecode($0) }
            ?? ""
        let endYear = (v2Years.count > 1 ? v2Years[1] : nil)
            ?? HtmlParser.firstMatch(in: html, pattern: #"itemprop=["']endDate["'][^>]*>.*?<a[^>]*>(.*?)</a>"#)
                .map { HtmlParser.stripTagsAndDecode($0) }
            ?? ""
        let years: String
        if !startYear.isEmpty && !endYear.isEmpty && startYear != endYear {
            years = "\(startYear) – \(endYear)"
        } else if !startYear.isEmpty {
            years = startYear
        } else {
            years = ""
        }

        // FSK
        let metaText = HtmlParser.stripTagsAndDecode(metaBlock)
        let fskVal = HtmlParser.firstMatch(in: metaText, pattern: #"\bFSK\s*(\d{1,2})\b"#)
            ?? HtmlParser.firstMatch(in: html, pattern: #"data-fsk=["'](\d+)["']"#)
            ?? ""
        let fsk = !fskVal.isEmpty ? "FSK \(fskVal)" : ""

        // Bewertung
        let likesBlock = HtmlParser.elements(in: html, withClass: "series-hero__likes").first?.html ?? ""
        let likesText = HtmlParser.firstMatch(in: likesBlock, pattern: #"<span\b[^>]*aria-hidden=["']true["'][^>]*>(.*?)</span>"#)
            .map { HtmlParser.stripTagsAndDecode($0) } ?? ""
        let ratingVal = HtmlParser.firstMatch(in: html, pattern: #"itemprop=["']ratingValue["'][^>]*>(.*?)</span>"#)
            .map { HtmlParser.stripTagsAndDecode($0) } ?? ""
        let rating: String
        if !likesText.isEmpty {
            rating = likesText
        } else if !ratingVal.isEmpty {
            rating = "\(ratingVal) / 5"
        } else {
            rating = ""
        }

        // Genres
        var genres: [String] = []
        var seenGenres = Set<String>()
        let v2GenreContainer = HtmlParser.elements(in: html, withClass: "series-hero__genres").first?.html
            ?? HtmlParser.elements(in: html, withClass: "series-hero__meta-genres").first?.html
            ?? ""
        let genreSource = !v2GenreContainer.isEmpty
            ? v2GenreContainer
            : (HtmlParser.firstMatch(in: html, pattern: #"class=["'][^"']*genres[^"']*["'][^>]*>.*?<ul[^>]*>(.*?)</ul>"#) ?? "")
        for m in HtmlParser.allMatches(in: genreSource, pattern: #"<a\b[^>]*>(.*?)</a>"#) {
            guard m.count > 1 else { continue }
            let g = HtmlParser.stripTagsAndDecode(m[1])
            guard !g.isEmpty,
                  g.caseInsensitiveCompare("Ger") != .orderedSame,
                  g.caseInsensitiveCompare("GerSub") != .orderedSame,
                  g.caseInsensitiveCompare("EngSub") != .orderedSame,
                  seenGenres.insert(g).inserted else { continue }
            genres.append(g)
        }

        // Staffeln: v2 (data-season-pill / /anime/<slug>/staffel-X) mit Fallback auf v1 (#stream ul)
        var seasons: [SeasonLink] = []
        var seenSeasons = Set<String>()
        var activeSeasonLabel: String?

        // Wie Kotlin (a[data-season-pill], a[href*="/anime/<slug>/staffel-"]): zuerst die Staffel-Knöpfe, dann
        // weitere Staffel-Links – auch mit "/" am Ende, Parametern oder voller Adresse
        let escapedSlug = NSRegularExpression.escapedPattern(for: slug)
        let pillAnchors = HtmlParser.elements(in: html, withAttribute: "data-season-pill")
            .filter { $0.openTag.range(of: #"^<a\b"#, options: [.regularExpression, .caseInsensitive]) != nil }
            .map { (openTag: $0.openTag, labelHtml: $0.html) }
        let linkAnchors = HtmlParser.allMatches(
            in: html,
            pattern: #"(<a\b[^>]*href=["'][^"']*/anime/\#(escapedSlug)/staffel-\d+[^"']*["'][^>]*>)(.*?)</a>"#
        ).compactMap { m -> (openTag: String, labelHtml: String)? in
            m.count > 2 ? (openTag: m[1], labelHtml: m[2]) : nil
        }
        for anchor in pillAnchors + linkAnchors {
            let aTag = anchor.openTag
            let href = normalizeAniWorldPath(HtmlParser.attr(aTag, "href"))
            guard !href.isEmpty, !href.contains("/episode-"), seenSeasons.insert(href).inserted else { continue }
            let pathOnly = href.components(separatedBy: "?").first ?? href
            let seasonPart = pathOnly.split(separator: "/").last.map(String.init) ?? ""
            let rawLabel = HtmlParser.stripTagsAndDecode(anchor.labelHtml)
            let label = !rawLabel.isEmpty ? rawLabel : (seasonPart == "staffel-0" ? "Filme" : seasonPart.replacingOccurrences(of: "staffel-", with: ""))
            let isMovies = label.caseInsensitiveCompare("Filme") == .orderedSame || seasonPart == "staffel-0"
            seasons.append(SeasonLink(label: label, path: href, isMovies: isMovies))
            if HtmlParser.hasClass(aTag, "is-current") || HtmlParser.hasClass(aTag, "active") || HtmlParser.attr(aTag, "aria-current") == "page" {
                activeSeasonLabel = label
            }
        }

        if seasons.isEmpty {
            let streamDiv = HtmlParser.firstMatch(in: html, pattern: #"id=["']stream["'][^>]*>.*?<ul[^>]*>(.*?)</ul>"#) ?? ""
            for m in HtmlParser.allMatches(in: streamDiv, pattern: #"(<a\b[^>]*>(.*?)</a>)"#) {
                guard m.count > 2 else { continue }
                let aTag = m[1]
                let label = HtmlParser.stripTagsAndDecode(m[2])
                let href = HtmlParser.attr(aTag, "href")
                if !label.isEmpty && !href.isEmpty && seenSeasons.insert(href).inserted {
                    seasons.append(SeasonLink(label: label, path: href))
                    if HtmlParser.attr(aTag, "class").contains("active") {
                        activeSeasonLabel = label
                    }
                }
            }
        }

        let resolvedSeasonLabel = activeSeasonLabel
            ?? seasons.first(where: { currentPath.hasSuffix($0.path) })?.label
            ?? HtmlParser.firstMatch(in: currentPath, pattern: #"staffel-([0-9]+)"#).map { $0 == "0" ? "Filme" : $0 }
            ?? "1"

        // Episoden: v2 (tr.episode-row) mit Fallback auf v1 (table.seasonEpisodesList)
        var episodes: [EpisodeItem] = []
        let v2Rows = HtmlParser.elements(in: html, withClass: "episode-row")
        if !v2Rows.isEmpty {
            let seasonNumForFallback = HtmlParser.firstMatch(in: currentPath, pattern: #"staffel-([0-9]+)"#)
                ?? (resolvedSeasonLabel.caseInsensitiveCompare("Filme") == .orderedSame ? "0" : resolvedSeasonLabel)
            for (idx, row) in v2Rows.enumerated() {
                let numText = HtmlParser.elements(in: row.html, withClass: "episode-number-cell").first?.text ?? ""
                let epNum = Int(numText) ?? (idx + 1)

                let titleDe = HtmlParser.elements(in: row.html, withClass: "episode-title-ger").first?.text ?? ""
                let titleEn = HtmlParser.elements(in: row.html, withClass: "episode-title-eng").first?.text ?? ""

                let onclick = HtmlParser.attr(row.openTag, "onclick")
                let epPath = HtmlParser.firstMatch(in: onclick, pattern: #"['"](/anime/[^'"]+/episode-[0-9]+)['"]"#)
                    ?? HtmlParser.firstMatch(in: row.html, pattern: #"href=["']([^"']+/episode-[0-9]+)["']"#)
                    ?? "/anime/\(slug)/staffel-\(seasonNumForFallback)/episode-\(epNum)"

                let langs = parseV2EpisodeLanguages(row.html)
                episodes.append(
                    EpisodeItem(
                        number: epNum,
                        seasonLabel: resolvedSeasonLabel,
                        path: normalizeAniWorldPath(epPath),
                        titleDe: titleDe,
                        titleEn: titleEn,
                        languages: langs
                    )
                )
            }
        } else {
            let tableBody = HtmlParser.firstMatch(
                in: html,
                pattern: #"table\b[^>]*seasonEpisodesList[^>]*>.*?<tbody[^>]*>(.*?)</tbody>"#
            ) ?? ""
            let trBlocks = HtmlParser.blocks(in: tableBody, tag: "tr")
            for (idx, tr) in trBlocks.enumerated() {
                guard let titleTd = HtmlParser.firstMatch(
                    in: tr,
                    pattern: #"<td\b[^>]*seasonEpisodeTitle[^>]*>(.*?)</td>"#
                ),
                let aTag = HtmlParser.firstMatch(in: titleTd, pattern: #"(<a\b[^>]*>.*?</a>)"#) else {
                    continue
                }
                let epPath = HtmlParser.attr(aTag, "href")
                guard !epPath.isEmpty else { continue }

                let metaEpNum = HtmlParser.firstMatch(in: tr, pattern: #"(<meta\b[^>]*itemprop=["']episodeNumber["'][^>]*>)"#)
                    .flatMap { Int(HtmlParser.attr($0, "content")) }
                let dataEpNum = Int(HtmlParser.attr(tr, "data-episode-season-id"))
                let epNum = metaEpNum ?? dataEpNum ?? (idx + 1)

                let titleDe = HtmlParser.firstMatch(in: aTag, pattern: #"<strong[^>]*>(.*?)</strong>"#)
                    .map { HtmlParser.stripTagsAndDecode($0) } ?? ""
                let titleEn = HtmlParser.firstMatch(in: aTag, pattern: #"<span[^>]*>(.*?)</span>"#)
                    .map { HtmlParser.stripTagsAndDecode($0) } ?? ""

                let editTd = HtmlParser.firstMatch(in: tr, pattern: #"<td\b[^>]*editFunctions[^>]*>(.*?)</td>"#) ?? tr
                var langs: [LanguageOption] = []
                for imgMatch in HtmlParser.allMatches(in: editTd, pattern: #"(<img\b[^>]*>)"#) {
                    guard let imgTag = imgMatch.first else { continue }
                    let flagInfo = "\(HtmlParser.attr(imgTag, "title")) \(HtmlParser.attr(imgTag, "src"))"
                    if let lang = LanguageOption.fromImgOrTitle(flagInfo), !langs.contains(lang) {
                        langs.append(lang)
                    }
                }

                episodes.append(
                    EpisodeItem(
                        number: epNum,
                        seasonLabel: resolvedSeasonLabel,
                        path: epPath,
                        titleDe: titleDe,
                        titleEn: titleEn,
                        languages: langs
                    )
                )
            }
        }

        return AnimeDetail(
            slug: slug,
            title: title,
            description: description,
            coverUrl: coverUrl,
            backdropUrl: backdropUrl,
            years: years,
            ageRating: fsk,
            rating: rating,
            genres: genres,
            seasons: seasons,
            currentSeasonPath: currentPath,
            episodes: episodes
        )
    }

    private static func parseV2EpisodeLanguages(_ rowHtml: String) -> [LanguageOption] {
        var langs: [LanguageOption] = []
        for chip in HtmlParser.elements(in: rowHtml, withClass: "lang-chip") {
            let isDub = HtmlParser.hasClass(chip.openTag, "lang-chip--dub") ||
                HtmlParser.elements(in: chip.html, withClass: "lang-chip__txt").first?.text
                    .caseInsensitiveCompare("DUB") == .orderedSame
            let lower = chip.html.lowercased()
            let isGerman = lower.contains("flag-german") || lower.contains("title=\"deutsch\"") || lower.contains("title='deutsch'")
            let isEnglish = lower.contains("flag-english") || lower.contains("title=\"englisch\"") || lower.contains("title='englisch'")

            let option: LanguageOption?
            if isGerman && isDub {
                option = .gerDub
            } else if isGerman {
                option = .gerSub
            } else if isEnglish {
                option = .engSub
            } else {
                option = nil
            }
            if let option, !langs.contains(option) {
                langs.append(option)
            }
        }
        return langs
    }

    public static func fetchEpisodeHosters(_ episodePath: String) async throws -> [HosterLink] {
        let normalizedPath = normalizeAniWorldPath(episodePath)
        let (_, html) = try await HttpClient.getHtml(normalizedPath, requireSuccess: true)
        return parseEpisodeHosters(html)
    }

    public static func parseEpisodeHosters(_ html: String) -> [HosterLink] {
        var hosters: [HosterLink] = []
        var seenKeys = Set<String>()

        // 1. Neues v2-Layout: button[data-play-url] oder beliebiges Element mit
        //    [data-play-url][data-provider-name] – wie in Kotlin
        for element in HtmlParser.elements(in: html, withAttribute: "data-play-url") {
            let btn = element.openTag
            let isButton = btn.range(of: #"^<button\b"#, options: [.regularExpression, .caseInsensitive]) != nil
            let hasProvider = btn.range(of: #"(?<![\w-])data-provider-name\s*="#, options: [.regularExpression, .caseInsensitive]) != nil
            guard isButton || hasProvider else { continue }
            let redirect = HtmlParser.attr(btn, "data-play-url")
            guard !redirect.isEmpty else { continue }
            guard let language = parseV2HosterLanguage(btn) else { continue }

            let provider = HtmlParser.attr(btn, "data-provider-name")
            let itemText = HtmlParser.elements(in: element.html, withClass: "hb-item__text").first?.text ?? ""
            let hosterName = !provider.isEmpty ? provider : (!itemText.isEmpty ? itemText : "Stream")
            let dedupeKey = "\(language.langKey)|\(hosterName)|\(redirect)"
            guard seenKeys.insert(dedupeKey).inserted else { continue }

            hosters.append(
                HosterLink(
                    hosterName: hosterName,
                    langKey: language.langKey,
                    language: language,
                    redirectPath: redirect
                )
            )
        }

        // 2. Fallback für älteres Layout (li[data-lang-key])
        if hosters.isEmpty {
            let liMatches = HtmlParser.allMatches(
                in: html,
                pattern: #"(<li\b[^>]*data-lang-key=["']\d+["'][^>]*>.*?</li>)"#
            )
            for m in liMatches {
                guard let li = m.first,
                      let langKey = Int(HtmlParser.attr(li, "data-lang-key")),
                      let language = LanguageOption.fromKey(langKey) else { continue }

                var redirect = HtmlParser.attr(li, "data-link-target")
                if redirect.isEmpty {
                    if let watchA = HtmlParser.firstMatch(in: li, pattern: #"(<a\b[^>]*watchEpisode[^>]*>)"#) {
                        redirect = HtmlParser.attr(watchA, "href")
                    }
                }
                guard !redirect.isEmpty else { continue }

                let h4 = HtmlParser.firstMatch(in: li, pattern: #"<h4[^>]*>(.*?)</h4>"#)
                    .map { HtmlParser.stripTagsAndDecode($0) } ?? ""
                let hosterName = h4.isEmpty ? "Stream" : h4

                hosters.append(
                    HosterLink(
                        hosterName: hosterName,
                        langKey: langKey,
                        language: language,
                        redirectPath: redirect
                    )
                )
            }
        }

        return hosters.sorted { a, b in
            let pa = hosterPriority(a.hosterName)
            let pb = hosterPriority(b.hosterName)
            if pa != pb { return pa < pb }
            return a.langKey < b.langKey
        }
    }

    private static func parseV2HosterLanguage(_ btnTag: String) -> LanguageOption? {
        if let id = Int(HtmlParser.attr(btnTag, "data-language-id")),
           let option = LanguageOption.fromKey(id) {
            return option
        }
        switch HtmlParser.attr(btnTag, "data-track-key").lowercased() {
        case "de": return .gerDub
        case "ja+de", "jp+de": return .gerSub
        case "ja+en", "jp+en", "en": return .engSub
        default: return nil
        }
    }

    private static func hosterPriority(_ name: String) -> Int {
        let lower = name.lowercased()
        if lower.contains("voe") { return 0 }
        if lower.contains("vidmoly") { return 1 }
        if lower.contains("speedfiles") || lower.contains("vidoza") { return 2 }
        if lower.contains("filemoon") { return 3 }
        if lower.contains("dood") { return 4 }
        return 5
    }

    private static func cleanTitle(_ raw: String) -> String {
        raw.replacingOccurrences(of: " Stream anschauen", with: "", options: .caseInsensitive)
            .replacingOccurrences(of: " kostenlos", with: "", options: .caseInsensitive)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
