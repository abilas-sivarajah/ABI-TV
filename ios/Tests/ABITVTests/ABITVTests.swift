import XCTest
import Combine
@testable import ABITVCore

final class ABITVTests: XCTestCase {

    // MARK: - Models & Slugs

    func testAnimeCardCleanSlugAndContentType() {
        let anime = AnimeCard(
            slug: "/anime/stream/solo-leveling/staffel-1/episode-2",
            title: "Solo Leveling",
            coverUrl: ""
        )
        XCTAssertEqual(anime.cleanSlug, "solo-leveling")
        XCTAssertFalse(anime.isFilmpalast)
        XCTAssertFalse(anime.isSto)
        XCTAssertFalse(anime.isHdFilme)

        let movie = AnimeCard(
            slug: "filmpalast:/stream/dune-part-two",
            title: "Dune: Part Two",
            coverUrl: ""
        )
        XCTAssertEqual(movie.cleanSlug, "filmpalast:/stream/dune-part-two")
        XCTAssertTrue(movie.isFilmpalast)

        let series = AnimeCard(
            slug: "sto:breaking-bad",
            title: "Breaking Bad",
            coverUrl: ""
        )
        XCTAssertEqual(series.cleanSlug, "sto:breaking-bad")
        XCTAssertTrue(series.isSto)

        let hdMovie = AnimeCard(
            slug: "hdfilme:/filme/interstellar-123.html",
            title: "Interstellar",
            coverUrl: ""
        )
        XCTAssertEqual(hdMovie.cleanSlug, "hdfilme:/filme/interstellar-123.html")
        XCTAssertTrue(hdMovie.isHdFilme)
    }

    func testSerienStreamRefParsing() {
        XCTAssertTrue(SerienStreamRef.matches("sto:the-rookie"))
        XCTAssertEqual(SerienStreamRef.bareSlug("sto:the-rookie"), "the-rookie")

        XCTAssertTrue(SerienStreamRef.matches("https://s.to/serie/dark/staffel-1"))
        XCTAssertEqual(SerienStreamRef.bareSlug("https://s.to/serie/dark/staffel-1"), "dark")

        XCTAssertTrue(SerienStreamRef.matches("/serie/the-boys/staffel-2"))
        XCTAssertEqual(SerienStreamRef.bareSlug("/serie/the-boys/staffel-2"), "the-boys")
    }

    // MARK: - HtmlParser

    func testHtmlParserDecodeEntitiesAndStripTags() {
        let raw = "<div>Ich &amp; Du &ndash; &#x27;Test&#39; &quot;Anime&quot;</div>"
        let stripped = HtmlParser.stripTagsAndDecode(raw)
        XCTAssertEqual(stripped, "Ich & Du – 'Test' \"Anime\"")
    }

    func testHtmlParserAttrAndBlocks() {
        let html = """
        <article class="liste"><a href="/stream/test" title="Test &amp; Co">Link</a></article>
        """
        let blocks = HtmlParser.blocks(in: html, tag: "article")
        XCTAssertEqual(blocks.count, 1)
        XCTAssertEqual(HtmlParser.attr(blocks[0], "title"), "Test & Co")
    }

    // MARK: - AniWorld Scraper HTML Parsing

    func testAniWorldParseDetailAndEpisodeHosters() {
        let sampleHtml = """
        <html>
        <div class="seriesCoverBox"><img data-src="/public/img/cover/solo-leveling.jpg" /></div>
        <div class="series-title"><h1><span>Solo Leveling</span></h1></div>
        <p class="seri_des" data-full-description="Jinwoo Sung wird zum stärksten Hunter."></p>
        <div class="genres"><ul><li><a href="/genre/action">Action</a></li></ul></div>
        <div id="stream">
            <ul>
                <li><a class="active" href="/anime/stream/solo-leveling/staffel-1">1</a></li>
                <li><a href="/anime/stream/solo-leveling/staffel-2">2</a></li>
            </ul>
        </div>
        <table class="seasonEpisodesList">
            <tbody>
                <tr data-episode-season-id="1">
                    <td class="seasonEpisodeTitle">
                        <a href="/anime/stream/solo-leveling/staffel-1/episode-1">
                            <strong>Der schwächste Jäger</strong>
                            <span>The Weakest Hunter</span>
                        </a>
                    </td>
                    <td class="editFunctions">
                        <img src="/public/img/german.svg" />
                        <img src="/public/img/japanese-german.svg" />
                    </td>
                </tr>
            </tbody>
        </table>
        </html>
        """
        let detail = AniWorldScraper.parseAnimeDetail(
            slug: "solo-leveling",
            currentPath: "/anime/stream/solo-leveling/staffel-1",
            html: sampleHtml
        )
        XCTAssertEqual(detail.title, "Solo Leveling")
        XCTAssertEqual(detail.coverUrl, "https://aniworld.to/public/img/cover/solo-leveling.jpg")
        XCTAssertEqual(detail.description, "Jinwoo Sung wird zum stärksten Hunter.")
        XCTAssertEqual(detail.genres, ["Action"])
        XCTAssertEqual(detail.seasons.count, 2)
        XCTAssertEqual(detail.episodes.count, 1)
        XCTAssertEqual(detail.episodes.first?.titleDe, "Der schwächste Jäger")
        XCTAssertEqual(detail.episodes.first?.languages, [.gerDub, .gerSub])

        let episodeHtml = """
        <li class="col-md-3" data-lang-key="1" data-link-target="/redirect/998877">
            <h4>VOE</h4>
        </li>
        <li class="col-md-3" data-lang-key="3" data-link-target="/redirect/112233">
            <h4>Vidmoly</h4>
        </li>
        """
        let links = AniWorldScraper.parseEpisodeHosters(episodeHtml)
        XCTAssertEqual(links.count, 2)
        XCTAssertEqual(links[0].hosterName, "VOE")
        XCTAssertEqual(links[0].language, .gerDub)
        XCTAssertEqual(links[0].redirectPath, "/redirect/998877")
        XCTAssertEqual(links[1].language, .gerSub)
    }

    func testAniWorldV2Parsing() {
        let homeHtml = """
        <ul class="v2-shelf__track" aria-label="Angesagt – Aktuell">
            <li class="v2-shelf__item">
                <a href="/anime/overgeared" class="v2-poster v2-poster--ranked">
                    <img src="/media/images/channel/mobile/overgeared?format=jpg" alt="">
                    <span class="v2-poster__title" title="Overgeared"><span class="visually-hidden">1. </span>Overgeared</span>
                </a>
            </li>
        </ul>
        <ul class="v2-shelf__track" aria-label="Angesagt – Heute">
            <li><a href="/anime/skip-me" class="v2-poster"><img src="/media/images/channel/mobile/x?format=jpg"><span class="v2-poster__title" title="Skip">Skip</span></a></li>
        </ul>
        <ul class="v2-shelf__track" aria-label="Neu auf AniWorld">
            <li>
                <a href="/anime/false-memory" class="v2-poster">
                    <img data-src="/media/images/channel/desktop/false-memory?format=jpg" src="data:image/gif;base64,R0lGODlhAQABAIAAAP///wAAACH5BAEAAAAALAAAAAABAAEAAAICRAEAOw==" alt="False Memory">
                    <span class="v2-poster__title" title="False Memory">False Memory</span>
                    <span class="v2-poster__sub">Actiondrama</span>
                </a>
            </li>
        </ul>
        """
        let sections = AniWorldScraper.parseHomeSections(homeHtml)
        XCTAssertEqual(sections.map(\.title), ["🔥 Angesagt", "✨ Neu auf AniWorld"])
        XCTAssertEqual(sections[0].items.first?.slug, "overgeared")
        XCTAssertEqual(sections[0].items.first?.title, "Overgeared")
        XCTAssertEqual(sections[1].items.first?.coverUrl, "https://aniworld.to/media/images/channel/desktop/false-memory?format=jpg")
        XCTAssertEqual(sections[1].items.first?.genreOrSubtitle, "Actiondrama")

        let detailHtml = """
        <html>
        <head><meta property="og:image" content="https://aniworld.to/media/images/backdrop/orig/one-piece"></head>
        <body>
        <img data-src="/media/images/channel/desktop/one-piece?format=jpg" src="data:image/gif;base64,AAA" alt="One Piece">
        <h1 class="series-hero__title fw-bold">One Piece</h1>
        <p class="series-hero__meta"><a href="/jahr/1999">1999</a> – <a href="/jahr/2026">2026</a> · FSK 16</p>
        <span class="series-hero__likes"><span aria-hidden="true">95 % (28.887)</span></span>
        <div class="series-hero__genres"><a href="/genre/action">Action</a><a href="/genre/abenteuer">Abenteuer</a></div>
        <p class="series-desc"><span data-desc-body>Reichtum, Macht und Ruhm.</span></p>
        <a href="/anime/one-piece/staffel-0" data-season-pill="0">Filme</a>
        <a href="/anime/one-piece/staffel-1" class="is-current" aria-current="page" data-season-pill="1">1</a>
        <table><tbody>
            <tr class="episode-row" onclick="window.location='/anime/one-piece/staffel-1/episode-1'">
                <th class="episode-number-cell">1</th>
                <td><strong class="episode-title-ger">Hier kommt Ruffy!</strong><span class="episode-title-eng">I'm Luffy!</span></td>
                <td class="episode-language-cell">
                    <span class="lang-chip lang-chip--dub"><svg title="Deutsch"><use href="#icon-flag-german"></use></svg><span class="lang-chip__txt">DUB</span></span>
                    <span class="lang-chip lang-chip--sub"><svg title="Deutsch"><use href="#icon-flag-german"></use></svg><span class="lang-chip__txt">SUB</span></span>
                    <span class="lang-chip lang-chip--sub"><svg title="Englisch"><use href="#icon-flag-english"></use></svg><span class="lang-chip__txt">SUB</span></span>
                </td>
            </tr>
        </tbody></table>
        </body></html>
        """
        let detail = AniWorldScraper.parseAnimeDetail(slug: "one-piece", currentPath: "/anime/one-piece", html: detailHtml)
        XCTAssertEqual(detail.title, "One Piece")
        XCTAssertEqual(detail.coverUrl, "https://aniworld.to/media/images/channel/desktop/one-piece?format=jpg")
        XCTAssertEqual(detail.backdropUrl, "https://aniworld.to/media/images/backdrop/orig/one-piece")
        XCTAssertEqual(detail.years, "1999 – 2026")
        XCTAssertEqual(detail.ageRating, "FSK 16")
        XCTAssertEqual(detail.rating, "95 % (28.887)")
        XCTAssertEqual(detail.genres, ["Action", "Abenteuer"])
        XCTAssertEqual(detail.seasons.count, 2)
        XCTAssertTrue(detail.seasons[0].isMovies)
        XCTAssertEqual(detail.episodes.count, 1)
        XCTAssertEqual(detail.episodes[0].path, "/anime/one-piece/staffel-1/episode-1")
        XCTAssertEqual(detail.episodes[0].languages, [.gerDub, .gerSub, .engSub])

        let v2EpisodeHtml = """
        <button type="button" class="link-box" data-play-url="/r?t=abc" data-provider-name="Filemoon" data-language-id="3"></button>
        <button type="button" class="link-box" data-play-url="/r?t=xyz" data-provider-name="VOE" data-language-id="1"></button>
        """
        let v2Hosters = AniWorldScraper.parseEpisodeHosters(v2EpisodeHtml)
        XCTAssertEqual(v2Hosters.count, 2)
        XCTAssertEqual(v2Hosters[0].hosterName, "VOE")
        XCTAssertEqual(v2Hosters[0].language, .gerDub)
        XCTAssertEqual(v2Hosters[0].redirectPath, "/r?t=xyz")
        XCTAssertEqual(v2Hosters[1].hosterName, "Filemoon")
        XCTAssertEqual(v2Hosters[1].language, .gerSub)
    }

    func testAniWorldV2SeasonsAndHostersLikeKotlin() {
        // Staffel-Knöpfe auch ohne passenden href-Aufbau, Staffel-Links mit "/" am Ende bzw. voller Adresse
        let detailHtml = """
        <h1 class="series-hero__title">Naruto</h1>
        <a href="/anime/naruto/staffel-1/" data-season-pill="1" class="is-current">1</a>
        <a href="https://aniworld.to/anime/naruto/staffel-2?ref=x">2</a>
        <a href="/anime/naruto/staffel-2/episode-3">Folge 3</a>
        """
        let detail = AniWorldScraper.parseAnimeDetail(slug: "naruto", currentPath: "/anime/naruto", html: detailHtml)
        XCTAssertEqual(detail.seasons.map(\.label), ["1", "2"])
        XCTAssertEqual(detail.seasons.map(\.path), ["/anime/naruto/staffel-1/", "https://aniworld.to/anime/naruto/staffel-2?ref=x"])

        // Hoster auch als <a> mit data-provider-name, Name notfalls aus .hb-item__text
        let hosterHtml = """
        <button type="button" class="link-box" data-play-url="/r?t=abc" data-provider-name="Filemoon" data-language-id="3"></button>
        <a class="hb-item" data-play-url="/r?t=vid&amp;x=1" data-provider-name="" data-language-id="2"><span class="hb-item__text">Vidmoly</span></a>
        <div data-play-url="/r?t=ohne-namen" data-language-id="1"></div>
        """
        let hosters = AniWorldScraper.parseEpisodeHosters(hosterHtml)
        XCTAssertEqual(hosters.map(\.hosterName), ["Vidmoly", "Filemoon"])
        XCTAssertEqual(hosters[0].redirectPath, "/r?t=vid&x=1")
        XCTAssertEqual(hosters[0].language, .engSub)
    }

    func testAniWorldLegacyPathsAreMigrated() {
        XCTAssertEqual(AniWorldPaths.normalize("/anime/stream/one-piece/staffel-1/episode-5"), "/anime/one-piece/staffel-1/episode-5")
        XCTAssertEqual(AniWorldPaths.normalize("https://aniworld.to/anime/stream/one-piece/staffel-2"), "https://aniworld.to/anime/one-piece/staffel-2")
        XCTAssertEqual(AniWorldPaths.normalize("/anime/stream/one-piece/filme/film-3"), "/anime/one-piece/staffel-0/episode-3")
        XCTAssertEqual(AniWorldPaths.normalize("/anime/stream/one-piece/filme"), "/anime/one-piece/staffel-0")
        XCTAssertEqual(AniWorldPaths.normalize("/anime/one-piece/staffel-1/episode-5"), "/anime/one-piece/staffel-1/episode-5")
        XCTAssertEqual(AniWorldPaths.normalize("/serie/stream/the-office/staffel-1/episode-1"), "/serie/stream/the-office/staffel-1/episode-1")

        // Gespeicherte Daten aus der Zeit vor dem Redesign
        let store = InMemoryKeyValueStore()
        store.putStringSet("watched_episodes_v1", value: ["/anime/stream/one-piece/staffel-1/episode-5", "/serie/stream/x/staffel-1/episode-1"])
        let oldEntry = WatchProgressEntry(
            animeSlug: "one-piece", animeTitle: "One Piece", coverUrl: "", seasonLabel: "1",
            episodeNumber: 6, episodeTitle: "", episodePath: "/anime/stream/one-piece/staffel-1/episode-6",
            preferredLangKey: 1, positionMs: 60_000, durationMs: 1_400_000, updatedAt: 1
        )
        let json = String(data: try! JSONEncoder().encode([oldEntry]), encoding: .utf8)!
        store.putString("progress_v1", value: json)

        let storage = LocalStorage(store: store)
        XCTAssertTrue(storage.watchedEpisodes.contains("/anime/one-piece/staffel-1/episode-5"))
        XCTAssertTrue(storage.isEpisodeWatched("/anime/stream/one-piece/staffel-1/episode-5"))
        XCTAssertTrue(store.getStringSet("watched_episodes_v1", default: []).contains("/serie/stream/x/staffel-1/episode-1"))
        XCTAssertFalse(store.getStringSet("watched_episodes_v1", default: []).contains("/anime/stream/one-piece/staffel-1/episode-5"))
        XCTAssertEqual(storage.progressList.first?.episodePath, "/anime/one-piece/staffel-1/episode-6")
        XCTAssertEqual(storage.getSavedPositionForEpisode("/anime/one-piece/staffel-1/episode-6"), 60_000)
        XCTAssertTrue(store.getString("progress_v1", default: nil)?.contains("anime\\/one-piece\\/staffel-1\\/episode-6") == true
            || store.getString("progress_v1", default: nil)?.contains("anime/one-piece/staffel-1/episode-6") == true)
    }

    // MARK: - Filmpalast Parsing

    func testFilmpalastParseArticlesAndStreamLinks() {
        let html = """
        <article class="liste">
            <a href="https://filmpalast.to/stream/gladiator-ii" title="Gladiator II">
                <img src="/files/movies/gladiator2.jpg" />
            </a>
        </article>
        """
        let articles = FilmpalastScraper.parseArticles(html)
        XCTAssertEqual(articles.count, 1)
        XCTAssertEqual(articles.first?.slug, "filmpalast:/stream/gladiator-ii")

        let detailLinksHtml = """
        <ul class="currentStreamLinks">
            <li>
                <p class="hostName">VOE HD</p>
                <a class="iconPlay" data-player-url="https://voe.sx/e/abc123xyz">Stream</a>
            </li>
        </ul>
        """
        let hosters = FilmpalastScraper.parseStreamLinks(detailLinksHtml)
        XCTAssertEqual(hosters.count, 1)
        XCTAssertEqual(hosters.first?.hosterName, "VOE")
        XCTAssertEqual(hosters.first?.redirectPath, "https://voe.sx/e/abc123xyz")
    }

    // MARK: - Live TV M3U Parser

    func testLiveTvParseM3u() {
        let m3u = """
        #EXTM3U
        #EXTINF:-1 tvg-id="ARD.de" tvg-logo="https://ard.de/logo.png",Das Erste HD
        #EXTVLCOPT:http-user-agent=CustomAgent/1.0
        #EXTVLCOPT:http-referrer=https://ard.de/
        https://mcdn.daserste.de/daserste/de/master.m3u8
        """
        let channels = LiveTvRepository.parseM3u(m3u)
        XCTAssertEqual(channels.count, 1)
        XCTAssertEqual(channels.first?.name, "Das Erste HD")
        XCTAssertEqual(channels.first?.headers["User-Agent"], "CustomAgent/1.0")
        XCTAssertEqual(channels.first?.headers["Referer"], "https://ard.de/")
    }

    // MARK: - StreamResolver Decoders

    func testStreamResolverVoeDecodeAndJsUnpack() {
        // Build a synthetic VOE JSON array payload:
        // Decode order in StreamResolver.decodeVoePayload:
        // JSON ["<encoded>"] -> rot13 -> strip junk -> base64Decode -> shift -3 -> reverse -> base64Decode -> {"source": "..."}
        let rawJson = #"{"source":"https://cdn.voe.sx/hls/master.m3u8"}"#
        let step1Base64 = Data(rawJson.utf8).base64EncodedString()
        let step2Reversed = String(step1Base64.reversed())
        let step3Shifted = String(step2Reversed.unicodeScalars.map { Character(UnicodeScalar($0.value + 3)!) })
        let step4Base64 = Data(step3Shifted.utf8).base64EncodedString()
        let step5Rot13 = StreamResolver.rot13(step4Base64)
        let jsonArrayStr = "[\"\(step5Rot13)\"]"

        let decoded = StreamResolver.decodeVoePayload(jsonArrayStr)
        XCTAssertEqual(decoded, "https://cdn.voe.sx/hls/master.m3u8")

        // JS unpacker test
        let unpacked = StreamResolver.unpackJs(
            p: #"file:"https://0.1.2/3.m3u8""#,
            radix: 10,
            count: 4,
            keywords: ["cdn", "vidmoly", "to", "master"]
        )
        XCTAssertTrue(unpacked.contains("https://cdn.vidmoly.to/master.m3u8"))
    }

    func testStreamResolverDeadLinkDetection() {
        XCTAssertTrue(StreamResolver.isDeadLinkPage("<html><title>404 - File was deleted</title></html>"))
        XCTAssertFalse(StreamResolver.isDeadLinkPage("<html><title>VOE Player</title><video src='https://cdn.site/video.mp4'></video></html>"))
    }

    // MARK: - UpdateUtils Version & Changelog

    func testUpdateUtilsVersionComparisonAndChangelog() {
        XCTAssertTrue(UpdateUtils.isNewerVersion(remote: "1.22.0", current: "1.21.9"))
        XCTAssertFalse(UpdateUtils.isNewerVersion(remote: "1.22.0", current: "1.22.0"))
        XCTAssertFalse(UpdateUtils.isNewerVersion(remote: "1.20.5", current: "1.22.0"))

        let rawNotes = """
        ## What's Changed
        * Fix VOE stream extractor by @abi in https://github.com/abi/pull/12
        * Add iOS support

        **Full Changelog**: https://github.com/abi/compare/v1.21.0...v1.22.0
        """
        let cleaned = UpdateUtils.cleanChangelog(rawNotes)
        XCTAssertTrue(cleaned.contains("• Fix VOE stream extractor"))
        XCTAssertTrue(cleaned.contains("• Add iOS support"))
        XCTAssertFalse(cleaned.contains("Full Changelog"))
    }

    // MARK: - LocalStorage Watchlist & Progress

    func testLocalStorageWatchlistAndProgress() {
        let storage = LocalStorage(store: InMemoryKeyValueStore())

        let card = AnimeCard(slug: "one-piece", title: "One Piece", coverUrl: "https://aniworld.to/op.jpg")
        XCTAssertFalse(storage.isInWatchlist("one-piece"))

        let added = storage.toggleWatchlist(card)
        XCTAssertTrue(added)
        XCTAssertTrue(storage.isInWatchlist("one-piece"))
        XCTAssertEqual(storage.watchlist.count, 1)

        let epPath = "/anime/stream/one-piece/staffel-1/episode-5"
        let entryHalf = WatchProgressEntry(
            animeSlug: "one-piece",
            animeTitle: "One Piece",
            coverUrl: "https://aniworld.to/op.jpg",
            seasonLabel: "1",
            episodeNumber: 5,
            episodeTitle: "König der Piraten",
            episodePath: epPath,
            preferredLangKey: 1,
            positionMs: 600_000,
            durationMs: 1_200_000,
            updatedAt: 1_000
        )
        storage.saveWatchProgress(entryHalf)
        XCTAssertEqual(storage.progressList.count, 1)
        XCTAssertEqual(storage.getSavedPositionForEpisode(epPath), 600_000)
        XCTAssertFalse(storage.isEpisodeWatched(epPath))

        let entryDone = WatchProgressEntry(
            animeSlug: "one-piece",
            animeTitle: "One Piece",
            coverUrl: "https://aniworld.to/op.jpg",
            seasonLabel: "1",
            episodeNumber: 5,
            episodeTitle: "König der Piraten",
            episodePath: epPath,
            preferredLangKey: 1,
            positionMs: 1_150_000,
            durationMs: 1_200_000,
            updatedAt: 2_000
        )
        storage.saveWatchProgress(entryDone)
        XCTAssertTrue(storage.isEpisodeWatched(epPath))
        // >93% progress resets saved resume position to 0 so re-watching starts from the beginning
        XCTAssertEqual(storage.getSavedPositionForEpisode(epPath), 0)
    }

    // MARK: - HttpClient URL Rewriting

    func testHttpClientDroploadUrlRewrite() {
        let rewritten = HttpClient.rewriteUrl("https://dropload.io/e/abc123xyz")
        XCTAssertEqual(rewritten?.absoluteString, "https://dr0pstream.com/e/abc123xyz")

        let rewrittenWww = HttpClient.rewriteUrl("https://www.dropload.io/embed-9876543210.html")
        XCTAssertEqual(rewrittenWww?.absoluteString, "https://dr0pstream.com/embed-9876543210.html")
    }

    // MARK: - SerienStream (S.to) Detail & Hoster Parsing

    func testSerienStreamParseDetailAndEpisodeHosters() {
        let html = """
        <html>
        <h1>The Rookie</h1>
        <p class="series-description">John Nolan fängt als ältester Rookie beim LAPD an.</p>
        <img data-src="/media/images/channel/the-rookie.jpg" />
        <a href="/serie/the-rookie/staffel-1">1</a>
        <a href="/serie/the-rookie/staffel-2">2</a>
        <tr class="episode-row" onclick="window.location='/serie/the-rookie/staffel-1/episode-1'">
            <td class="episode-number-cell">1</td>
            <td class="episode-title-ger">Pilot</td>
            <td class="episode-title-eng">Pilot Episode</td>
        </tr>
        </html>
        """
        let detail = SerienStreamScraper.parseDetail(
            cleanSlug: "the-rookie",
            currentUrl: "https://s.to/serie/the-rookie/staffel-1",
            html: html
        )
        XCTAssertEqual(detail.slug, "sto:the-rookie")
        XCTAssertEqual(detail.title, "The Rookie")
        XCTAssertEqual(detail.seasons.count, 2)
        XCTAssertEqual(detail.episodes.count, 1)
        XCTAssertEqual(detail.episodes.first?.titleDe, "Pilot")
        XCTAssertEqual(detail.episodes.first?.path, "sto_the-rookie_s1_e1_/serie/the-rookie/staffel-1/episode-1")

        let hosterHtml = """
        <button class="link-box" data-play-url="/redirect/554433" data-provider-name="VOE" data-language-id="1"></button>
        <button class="link-box" data-play-url="/redirect/667788" data-provider-name="Vidmoly" data-language-id="2"></button>
        """
        let hosters = SerienStreamScraper.parseEpisodeHosters(hosterHtml)
        XCTAssertEqual(hosters.count, 2)
        XCTAssertEqual(hosters[0].hosterName, "VOE")
        XCTAssertEqual(hosters[0].language, .gerDub)
        XCTAssertEqual(hosters[1].language, .engSub)
    }

    // MARK: - HdFilme DeVideoSRC Multi-Season Series Parsing

    func testHdFilmeDeVideoSrcMultiSeasonIsolation() {
        let serialHtml = """
        <div class="_stab" data-season="1">Staffel 1</div>
        <div class="_stab" data-season="2">Staffel 2</div>
        <div class="_grp" data-season="1">
            <div class="_ep" data-episode="1">
                <div class="_ept">Folge Eins</div>
                <div class="_epd">Beschreibung S1E1</div>
            </div>
            <div class="_ep" data-episode="2">
                <div class="_ept">Folge Zwei</div>
                <div class="_epd">Beschreibung S1E2</div>
            </div>
        </div>
        <div class="_grp" data-season="2">
            <div class="_ep" data-episode="1">
                <div class="_ept">Staffel 2 Start</div>
                <div class="_epd">Beschreibung S2E1</div>
            </div>
        </div>
        """
        let season1 = HdFilmeScraper.parseDeVideoSrcSeriesHtml(
            slug: "hdfilme:/serien/test-serie.html",
            title: "Test Serie",
            desc: "Test",
            coverUrl: "",
            backdropUrl: "",
            imdbId: "tt1234567",
            fallbackEmbed: nil,
            selectedSeasonStr: "1",
            serialHtml: serialHtml
        )
        XCTAssertEqual(season1.seasons.count, 2)
        XCTAssertEqual(season1.episodes.count, 2)
        XCTAssertEqual(season1.episodes[0].titleDe, "Folge Eins")
        XCTAssertEqual(season1.episodes[0].titleEn, "Beschreibung S1E1")
        XCTAssertEqual(season1.episodes[1].titleDe, "Folge Zwei")

        let season2 = HdFilmeScraper.parseDeVideoSrcSeriesHtml(
            slug: "hdfilme:/serien/test-serie.html",
            title: "Test Serie",
            desc: "Test",
            coverUrl: "",
            backdropUrl: "",
            imdbId: "tt1234567",
            fallbackEmbed: nil,
            selectedSeasonStr: "2",
            serialHtml: serialHtml
        )
        XCTAssertEqual(season2.episodes.count, 1)
        XCTAssertEqual(season2.episodes[0].titleDe, "Staffel 2 Start")
        XCTAssertEqual(season2.episodes[0].titleEn, "Beschreibung S2E1")
        XCTAssertEqual(season2.episodes[0].path, "hdfilme_tv:tt1234567:2:1")
    }

    func testHdFilmeEpisodeWithExtraClassesAndNestedMarkup() {
        let serialHtml = """
        <style>._grp{display:none} ._ep{color:red} ._ept{font-weight:bold}</style>
        <div class="_stab active" data-season="1">Staffel 1</div>
        <div class="box _grp" data-season="1">
            <div class="_ep is-new" data-episode="7">
                <div><div class="_ept"><span>Mit</span> Span</div></div>
                <div class="_epd">Text</div>
            </div>
        </div>
        """
        let detail = HdFilmeScraper.parseDeVideoSrcSeriesHtml(
            slug: "hdfilme:/serien/x.html",
            title: "X",
            desc: "",
            coverUrl: "",
            backdropUrl: "",
            imdbId: "tt1",
            fallbackEmbed: nil,
            selectedSeasonStr: nil,
            serialHtml: serialHtml,
            genres: ["Drama"]
        )
        XCTAssertEqual(detail.genres, ["Drama"])
        XCTAssertEqual(detail.currentSeasonPath, "1")
        XCTAssertEqual(detail.episodes.count, 1)
        XCTAssertEqual(detail.episodes.first?.number, 7)
        XCTAssertEqual(detail.episodes.first?.titleDe, "Mit Span")
        XCTAssertEqual(detail.episodes.first?.titleEn, "Text")
    }

    func testHdFilmeCategoryUrlKeepsLeadingSlashOnLaterPages() {
        XCTAssertEqual(HdFilmeScraper.categoryUrl("/action", page: 1), "https://hd-filme.one/action/")
        XCTAssertEqual(HdFilmeScraper.categoryUrl("/action", page: 2), "https://hd-filme.one/action/page/2/")
        XCTAssertEqual(HdFilmeScraper.categoryUrl("action/", page: 3), "https://hd-filme.one/action/page/3/")
    }

    func testHdFilmeParseMovieCardsFindsLinkInsideAndBesidePoster() {
        let html = """
        <div class="card"><a href="https://hd-filme.one/filme/interstellar-1.html" title="Interstellar"><img data-src="/uploads/thumb/300x450/a.jpg"></a></div>
        <div class="card"><div class="poster"><img data-src="/uploads/thumb/300x450/b.jpg" alt="Dune hdfilme stream online poster"></div><a href="/serien/dune-2.html">Dune</a></div>
        <a href="/filme/platzhalter.html"><img src="/templates/default-poster.svg" class="default-poster"></a>
        <a href="/filme/logo.html"><img src="/templates/logo.png"></a>
        <img data-src="/uploads/thumb/300x450/ohne-link.jpg">
        """
        let cards = HdFilmeScraper.parseMovieCards(html)
        XCTAssertEqual(cards.map(\.slug), ["hdfilme:/filme/interstellar-1.html", "hdfilme:/serien/dune-2.html"])
        XCTAssertEqual(cards.map(\.title), ["Interstellar", "Dune"])
        XCTAssertEqual(cards.first?.coverUrl, "https://hd-filme.one/uploads/thumb/300x450/a.jpg")
    }

    // MARK: - Regressionen HTML-Parser

    func testHtmlParserAttrDoesNotMatchPrefixedAttributes() {
        let tag = #"<img data-src="/lazy.jpg" src="/real.jpg" data-title="falsch" title="richtig">"#
        XCTAssertEqual(HtmlParser.attr(tag, "src"), "/real.jpg")
        XCTAssertEqual(HtmlParser.attr(tag, "title"), "richtig")
        XCTAssertEqual(HtmlParser.attr(#"<img data-src="/lazy.jpg">"#, "src"), "")
        XCTAssertEqual(HtmlParser.attr("<div data-season=3 class=x>", "data-season"), "3")
    }

    func testHtmlParserDecodesAmpersandOnlyOnce() {
        XCTAssertEqual(HtmlParser.decodeEntities("&amp;lt;b&amp;gt;"), "&lt;b&gt;")
        XCTAssertEqual(HtmlParser.decodeEntities("Tom &amp; Jerry &#39;s"), "Tom & Jerry 's")
    }

    func testHtmlParserElementsMatchExactClassWithNestedTags() {
        let html = """
        <div class="row"><div class="_ep"><div><div class="_ept">Titel</div></div></div><div class='a _ep b'>Zwei</div></div>
        <img class="_ep" src="/x.png"><p class="_epd">Nein</p>
        """
        let found = HtmlParser.elements(in: html, withClass: "_ep")
        XCTAssertEqual(found.count, 3)
        XCTAssertEqual(found[0].text, "Titel")
        XCTAssertEqual(found[1].text, "Zwei")
        XCTAssertEqual(found[2].html, #"<img class="_ep" src="/x.png">"#)
    }

    // MARK: - Regressionen Scraper

    func testAniWorldHomeSectionsStayInsideTheirElements() {
        let html = """
        <div class="carousel animeCarousel"><h2>Neu</h2><div><a href="/anime/stream/a"><img data-src="/a.jpg"><h3>A</h3></a></div></div>
        <div class="carousel"><h2>Beliebt</h2><a href="/anime/stream/b"><img data-src="/b.jpg"><h3>B</h3></a></div>
        <div class="seriesListContainer"><a href="/anime/stream/c"><img data-src="/c.jpg"><h3>C</h3></a></div>
        <footer><a href="/anime/stream/d"><img data-src="/d.jpg"><h3>D</h3></a></footer>
        """
        let sections = AniWorldScraper.parseHomeSections(html)
        XCTAssertEqual(sections.map(\.title), ["Neu", "Beliebt", "👀 Das sehen andere Nutzer gerade"])
        XCTAssertEqual(sections.map { $0.items.map(\.slug) }, [["a"], ["b"], ["c"]])
    }

    func testSerienStreamRowsKeepTheirOwnPathWhenOnclickPrecedesClass() {
        let html = """
        <h1>X</h1>
        <table>
        <tr onclick="window.location='/serie/x/staffel-1/episode-1'" class="episode-row"><td class="episode-number-cell">1</td></tr>
        <tr onclick="window.location='/serie/x/staffel-1/episode-2'" class="episode-row aktiv"><td class="episode-number-cell">2</td></tr>
        </table>
        """
        let detail = SerienStreamScraper.parseDetail(
            cleanSlug: "x",
            currentUrl: "https://serienstream.to/serie/x/staffel-1",
            html: html
        )
        XCTAssertEqual(detail.episodes.map(\.path), [
            "sto_x_s1_e1_/serie/x/staffel-1/episode-1",
            "sto_x_s1_e2_/serie/x/staffel-1/episode-2"
        ])
    }

    func testFilmpalastDetailReadsOnlyTheMoviesGenresAndYear() {
        let html = """
        <ul class="menu"><li><a href="/search/genre/Horror">Horror</a></li></ul>
        <em itemprop="name">Dune</em>
        <ul>
            <li><p>Kategorien, Genre</p><a href="/search/genre/Action">Action</a><a href="/search/genre/Englisch">Englisch</a><a href="/search/genre/Sci-Fi">Sci-Fi</a></li>
            <li><p>Ver&ouml;ffentlicht: <b>2021</b></p></li>
        </ul>
        """
        let detail = FilmpalastScraper.parseDetail(path: "/stream/dune", html: html)
        XCTAssertEqual(detail.title, "Dune")
        XCTAssertEqual(detail.genres, ["Action", "Sci-Fi"])
        XCTAssertEqual(detail.years, "2021")
    }

    func testFilmpalastArticlesAreDeduplicated() {
        let article = #"<article><a href="/stream/x" title="X"><img src="/files/movies/x.jpg"></a></article>"#
        XCTAssertEqual(FilmpalastScraper.parseArticles(article + article).count, 1)
    }

    // MARK: - Regressionen Hilfsfunktionen

    func testEpisodeShortLabelHasNoSeasonForMovies() {
        XCTAssertEqual(EpisodeItem.shortLabel(season: "2", number: 5), "S2 E5")
        XCTAssertEqual(EpisodeItem.shortLabel(season: "Film", number: 1), "Film")
        XCTAssertEqual(EpisodeItem.shortLabel(season: "Filme", number: 3), "Film")
    }

    func testPercentEncodeStrictEncodesUmlautsAndPathSeparators() {
        XCTAssertEqual(HttpClient.percentEncodeStrict("AC/DC & Köln"), "AC%2FDC%20%26%20K%C3%B6ln")
    }

    func testHttpClientRewriteUrlAcceptsUnencodedAddresses() {
        XCTAssertNotNil(HttpClient.rewriteUrl("https://example.com/Köln Film.html"))
    }

    // MARK: - Eigener M3U-Ordner

    func testM3uFolderBecomesTabsPerSubfolder() throws {
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent("abi-m3u-\(UUID().uuidString)/IPTV")
        try fm.createDirectory(at: root.appendingPathComponent("Sport/DAZN"), withIntermediateDirectories: true)
        try fm.createDirectory(at: root.appendingPathComponent(".hidden"), withIntermediateDirectories: true)
        try "#EXTM3U\n#EXTINF:-1,Das Erste\nhttps://a/1.m3u8\n".write(to: root.appendingPathComponent("Haupt.m3u"), atomically: true, encoding: .utf8)
        try "#EXTINF:-1,Red Bull TV\nhttps://a/2.m3u8\n#EXTINF:-1,DF1\nhttps://a/3.m3u8\n".write(to: root.appendingPathComponent("Sport/sport.m3u"), atomically: true, encoding: .utf8)
        try "https://a/4.m3u8\n".write(to: root.appendingPathComponent("Sport/DAZN/Combat.m3u8"), atomically: true, encoding: .utf8)
        try "#EXTINF:-1,Versteckt\nhttps://a/5.m3u8\n".write(to: root.appendingPathComponent(".hidden/x.m3u"), atomically: true, encoding: .utf8)
        try "nix".write(to: root.appendingPathComponent("readme.txt"), atomically: true, encoding: .utf8)

        let files = try LiveTvRepository.readFolder(root)
        XCTAssertEqual(files.map(\.dir), ["", "Sport", "Sport/DAZN"])
        let result = LiveTvRepository.buildFolderChannels(rootName: "IPTV", files: files)
        XCTAssertEqual(result.categories.map(\.title), ["IPTV", "Sport", "Sport › DAZN"])
        XCTAssertEqual(result.channels.map(\.name), ["Das Erste", "Red Bull TV", "DF1", "Combat"])
        XCTAssertEqual(result.channels.last?.category, "folder:Sport/DAZN")
        XCTAssertEqual(Set(result.channels.map(\.id)).count, 4)
    }

    func testIptvLiveUrlsGetHlsCandidateAndMkvIsFlagged() {
        XCTAssertEqual(LiveTvRepository.playbackCandidates("http://srv.example:8080/user1/pass1/12345"),
                       ["http://srv.example:8080/live/user1/pass1/12345.m3u8", "http://srv.example:8080/user1/pass1/12345"])
        XCTAssertEqual(LiveTvRepository.playbackCandidates("http://srv.example:8080/live/u/p/7.ts").first,
                       "http://srv.example:8080/live/u/p/7.m3u8")
        XCTAssertEqual(LiveTvRepository.playbackCandidates("https://a.example/hls/master.m3u8"), ["https://a.example/hls/master.m3u8"])
        XCTAssertEqual(LiveTvRepository.playbackCandidates("http://srv.example:8080/movie/u/p/99.mkv").count, 1)
        XCTAssertEqual(LiveTvRepository.unsupportedOnIos("http://srv.example:8080/movie/u/p/99.mkv"), "MKV")
        XCTAssertNil(LiveTvRepository.unsupportedOnIos("http://srv.example:8080/movie/u/p/99.mp4"))
    }

    func testIptvListBecomesCountryTabsWithSubTabs() {
        let m3u = """
        #EXTM3U
        #EXTINF:-1 tvg-name="DE: Das Erste" tvg-logo="https://l/1.png" group-title="DE DEUTSCHLAND",----- DEUTSCHLAND -----
        http://srv.example:8080/u/p/1
        #EXTINF:-1 tvg-logo="" group-title="DE DEUTSCHLAND",DE: DAS ERSTE HD
        http://srv.example:8080/u/p/2
        #EXTINF:-1 group-title="TR SPOR",TR: TRT SPOR
        http://srv.example:8080/u/p/3
        #EXTINF:-1 group-title="(V|TR) Yerli Film",(TR-) Film A - 2024
        http://srv.example:8080/movie/u/p/4.mkv
        #EXTINF:-1 group-title="(S|DE) Deutsche Serien",(DE-) Dark S01 E02
        http://srv.example:8080/series/u/p/5.mkv
        #EXTINF:-1 group-title="(S|DE) Deutsche Serien",(DE-) Dark S01 E01
        http://srv.example:8080/series/u/p/6.mkv
        #EXTINF:-1 group-title="(S|DE) Deutsche Serien",(DE-) Dark S02 E01
        http://srv.example:8080/series/u/p/7.mkv
        """
        let channels = LiveTvRepository.parseM3u(m3u)
        XCTAssertEqual(channels.count, 7)
        XCTAssertEqual(channels[1].group, "DE DEUTSCHLAND")
        XCTAssertEqual(channels[0].logoUrl, "https://l/1.png")
        XCTAssertTrue(LiveTvTree.hasGroups(channels))
        let trees = LiveTvTree.buildGrouped(channels, idPrefix: "iptv:")
        XCTAssertEqual(trees.map(\.title), ["Türkiye", "Deutsch"])
        XCTAssertEqual(trees[0].children.map(\.title), ["TR SPOR", "Filme (VOD)"])
        XCTAssertEqual(trees[0].children[0].channels.first?.name, "TRT SPOR")
        XCTAssertEqual(trees[1].children.map(\.title), ["DE DEUTSCHLAND", "Serien"])
        XCTAssertEqual(trees[1].children[0].channels.map(\.name), ["DAS ERSTE HD"])
        let dark = trees[1].children[1].children[0].children[0]
        XCTAssertEqual(dark.title, "Dark")
        XCTAssertEqual(dark.children.map(\.title), ["Staffel 1", "Staffel 2"])
        XCTAssertEqual(dark.children[0].channels.map(\.name), ["S01 E01", "S01 E02"])
        XCTAssertTrue(LiveTvTree.isVod("http://srv.example:8080/movie/u/p/4.mkv"))
        XCTAssertFalse(LiveTvTree.isVod("http://srv.example:8080/u/p/1"))
    }

    func testIptvFilesAreNotOpenedAsHls() {
        XCTAssertFalse(LiveTvRepository.isLikelyHls("http://srv.example:8080/movie/u/p/4.avi"))
        XCTAssertFalse(LiveTvRepository.isLikelyHls("http://srv.example:8080/movie/u/p/4"))
        XCTAssertFalse(LiveTvRepository.isLikelyHls("http://srv.example:8080/series/u/p/5.mov"))
        XCTAssertTrue(LiveTvRepository.isLikelyHls("http://srv.example:8080/movie/u/p/4.m3u8"))
        XCTAssertTrue(LiveTvRepository.isLikelyHls("https://cdn.example/live/channel/index"))
    }

    func testM3uWithWindowsLineEndingsIsParsed() {
        // Viele IPTV-Server liefern CRLF; "\r\n" ist in Swift ein einziges Zeichen
        let m3u = "#EXTM3U\r\n" +
            "#EXTINF:-1 tvg-logo=\"http://logo.example/a.png\" group-title=\"TR SPOR\",TR: Kanal A\r\n" +
            "http://srv.example:8080/u/p/1\r\n" +
            "#EXTINF:-1 group-title=\"DE SPORT\",DE: Kanal B\r\n" +
            "http://srv.example:8080/u/p/2\r\n"
        let channels = LiveTvRepository.parseM3u(m3u)
        XCTAssertEqual(channels.count, 2)
        XCTAssertEqual(channels.first?.streamUrl, "http://srv.example:8080/u/p/1")
        XCTAssertEqual(channels.first?.group, "TR SPOR")
        XCTAssertEqual(channels.last?.streamUrl, "http://srv.example:8080/u/p/2")
    }

    // MARK: - Abgleich mit dem Sync-Gerät (gleiche Fälle wie WatchSyncTest.kt)

    private func syncProgress(_ slug: String, _ episode: Int, updatedAt: Int64, positionMs: Int64 = 600_000) -> WatchProgressEntry {
        WatchProgressEntry(
            animeSlug: slug, animeTitle: slug, coverUrl: "", seasonLabel: "1", episodeNumber: episode,
            episodeTitle: "Folge \(episode)", episodePath: "/anime/\(slug)/staffel-1/episode-\(episode)",
            preferredLangKey: 1, positionMs: positionMs, durationMs: 1_400_000, updatedAt: updatedAt
        )
    }

    func testWatchSyncNewerEpisodeFromPcWins() {
        let phone = SyncState(
            watched: (1...4).map { "/anime/solo-leveling/staffel-1/episode-\($0)" },
            progress: [syncProgress("solo-leveling", 5, updatedAt: 1_000)]
        )
        let pc = SyncState(
            watched: (1...6).map { "/anime/solo-leveling/staffel-1/episode-\($0)" },
            progress: [syncProgress("solo-leveling", 7, updatedAt: 2_000)]
        )
        let merged = WatchSync.merge(phone, pc)
        XCTAssertEqual(merged.progress.map(\.episodeNumber), [7])
        XCTAssertEqual(Set(merged.watched), Set((1...6).map { "/anime/solo-leveling/staffel-1/episode-\($0)" }))
    }

    func testWatchSyncIsStableAndOrderIndependent() {
        let a = SyncState(
            watched: ["/anime/a/staffel-1/episode-1"],
            progress: [syncProgress("a", 1, updatedAt: 10), syncProgress("b", 3, updatedAt: 30)],
            watchlist: [SyncWatchlistItem(slug: "x", addedAt: 5), SyncWatchlistItem(slug: "y", addedAt: 0)],
            watchlistRemoved: ["z": 7]
        )
        let b = SyncState(
            watched: ["/anime/b/staffel-1/episode-2"],
            progress: [syncProgress("a", 2, updatedAt: 20)],
            progressRemoved: ["b": 25],
            watchlist: [SyncWatchlistItem(slug: "z", addedAt: 3), SyncWatchlistItem(slug: "w", addedAt: 9)]
        )
        let ab = WatchSync.merge(a, b)
        let ba = WatchSync.merge(b, a)
        XCTAssertEqual(ab.watched, ba.watched)
        XCTAssertEqual(ab.progress, ba.progress)
        XCTAssertEqual(ab.progressRemoved, ba.progressRemoved)
        XCTAssertEqual(ab.watchlistRemoved, ba.watchlistRemoved)
        XCTAssertEqual(Set(ab.watchlist.map(\.slug)), Set(ba.watchlist.map(\.slug)))
        XCTAssertEqual(ab.watchlist.map(\.slug), ["w", "x", "y"])
        XCTAssertEqual(ab, WatchSync.merge(ab, b))
        XCTAssertEqual(ab, WatchSync.merge(ab, ab))
    }

    func testWatchSyncWatchlistLastActionWins() {
        let phone = SyncState(watchlistRemoved: ["frieren": 50])
        XCTAssertTrue(WatchSync.merge(phone, SyncState(watchlist: [SyncWatchlistItem(slug: "frieren", addedAt: 10)])).watchlist.isEmpty)
        XCTAssertEqual(
            WatchSync.merge(phone, SyncState(watchlist: [SyncWatchlistItem(slug: "frieren", addedAt: 60)])).watchlist.map(\.slug),
            ["frieren"]
        )
        let oldPhone = SyncState(watchlist: [SyncWatchlistItem(slug: "a"), SyncWatchlistItem(slug: "b")])
        let oldPc = SyncState(watchlist: [SyncWatchlistItem(slug: "b"), SyncWatchlistItem(slug: "c")], watchlistRemoved: ["a": 1])
        XCTAssertEqual(WatchSync.merge(oldPhone, oldPc).watchlist.map(\.slug), ["b", "c"])
    }

    func testWatchSyncRemovedFromContinueWatchingStaysRemoved() {
        let iphone = SyncState(progressRemoved: ["one-piece": 100])
        XCTAssertTrue(WatchSync.merge(iphone, SyncState(progress: [syncProgress("one-piece", 3, updatedAt: 90)])).progress.isEmpty)
        XCTAssertEqual(
            WatchSync.merge(iphone, SyncState(progress: [syncProgress("one-piece", 4, updatedAt: 110)])).progress.map(\.episodeNumber),
            [4]
        )
    }

    func testWatchSyncJsonToleratesMissingFieldsAndOldPaths() throws {
        let json = """
        {"watched":["/anime/stream/one-piece/staffel-1/episode-5", null, ""],
         "progress":[{"animeSlug":"one-piece","episodePath":"/anime/stream/one-piece/staffel-1/episode-6","positionMs":5,"updatedAt":9},
                     {"animeTitle":"ohne Slug"}],
         "watchlist":[{"slug":"frieren"},{"title":"ohne Slug"}],
         "watchlistRemoved":{"x":3}}
        """
        let state = try XCTUnwrap(WatchSync.fromJson(Data(json.utf8)))
        XCTAssertEqual(state.watched, ["/anime/one-piece/staffel-1/episode-5"])
        XCTAssertEqual(state.progress.map(\.episodePath), ["/anime/one-piece/staffel-1/episode-6"])
        XCTAssertEqual(state.progress.first?.animeTitle, "")
        XCTAssertEqual(state.watchlist.map(\.slug), ["frieren"])
        XCTAssertEqual(state.watchlistRemoved, ["x": 3])
        let roundTrip = try XCTUnwrap(WatchSync.toJson(state).flatMap { WatchSync.fromJson($0) })
        XCTAssertEqual(roundTrip, state)
    }

    func testWatchSyncTwoDevicesEndUpEqual() {
        var edits = 0
        let phone = LocalStorage(store: InMemoryKeyValueStore())
        phone.toggleWatchlist(AnimeCard(slug: "frieren", title: "Frieren", coverUrl: ""))
        phone.saveWatchProgress(syncProgress("solo-leveling", 5, updatedAt: 1_000))

        let pc = LocalStorage(store: InMemoryKeyValueStore())
        pc.toggleWatchlist(AnimeCard(slug: "dune", title: "Dune", coverUrl: ""))
        pc.saveWatchProgress(syncProgress("solo-leveling", 7, updatedAt: 2_000, positionMs: 1_300_000))

        // Der Abgleich selbst darf keinen neuen Abgleich auslösen
        let subscription = pc.localEdits.sink { edits += 1 }
        let merged = pc.applySyncState(phone.exportSyncState())
        subscription.cancel()
        XCTAssertEqual(edits, 0)
        XCTAssertEqual(pc.getProgressForAnime("solo-leveling")?.episodeNumber, 7)
        XCTAssertTrue(pc.isEpisodeWatched("/anime/solo-leveling/staffel-1/episode-7"))
        XCTAssertEqual(Set(pc.watchlist.map(\.slug)), ["frieren", "dune"])

        let phoneAfter = phone.applySyncState(merged)
        XCTAssertEqual(phoneAfter.watched, merged.watched)
        XCTAssertEqual(phoneAfter.progress, merged.progress)
        XCTAssertEqual(phone.getProgressForAnime("solo-leveling")?.episodeNumber, 7)

        // Am iPhone entfernen und erneut abgleichen: auch am PC weg
        phone.toggleWatchlist(AnimeCard(slug: "dune", title: "Dune", coverUrl: ""))
        pc.applySyncState(phone.exportSyncState())
        XCTAssertEqual(pc.watchlist.map(\.slug), ["frieren"])

        // Aus "Weiterschauen" entfernt: kommt beim nächsten Abgleich nicht vom PC zurück
        phone.removeFromContinueWatching("solo-leveling")
        phone.applySyncState(pc.exportSyncState())
        XCTAssertNil(phone.getProgressForAnime("solo-leveling"))
    }
}
