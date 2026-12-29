package de.aniworld.tv.cast

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.AnimeCard
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.data.sync.SyncState
import de.aniworld.tv.data.sync.WatchSync
import de.aniworld.tv.platform.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.ServerSocket
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Abgleich über echtes HTTP: Handy koppelt sich mit dem PC und schickt seinen Stand an /sync. */
class CastServerSyncTest {

    private val json = "application/json".toMediaType()
    private val client = OkHttpClient()

    private object FakeHost : CastHost {
        override val deviceName = "PC (Test)"
        override val deviceModel = "Linux PC"
        override val castStatus: StateFlow<CastStatus> = MutableStateFlow(CastStatus())
        /** Kann das Gerät den Player gerade zeigen? */
        var isVisible = true
        override fun handlePlayCommand(cmd: PlayCommand) = isVisible
        override fun handleLiveCommand(channelName: String, streamUrl: String, logoUrl: String, headers: Map<String, String>) = isVisible
        override fun handleControlCommand(action: String, arg: Long) = false
    }

    @AfterTest
    fun stopServer() {
        CastServer.stop()
        FakeHost.isVisible = true
    }

    @Test
    fun meldetWennDerTitelNichtGezeigtWerdenKann() {
        LocalStorage.init(MemoryStore())
        CastPairing.init(MemoryStore())
        CastServer.start(freePort(), freePort(), FakeHost)
        val base = "http://127.0.0.1:${CastServer.boundHttpPort}"
        post("$base/pair/start", """{"clientName":"Test-Handy"}""", token = null)
        val code = (CastPairing.notice.value as PairingNotice.ShowCode).code
        val paired = post("$base/pair", """{"code":"$code","clientName":"Test-Handy"}""", token = null)
        val token = JsonParser.parseString(paired.second).asJsonObject.get("token").asString

        val title = """{"animeSlug":"dune","animeTitle":"Dune","episodePath":"/anime/dune/staffel-1/episode-1"}"""
        val live = """{"type":"live","channelName":"Sender","streamUrl":"http://example.org/live.m3u8"}"""
        assertEquals(200, post("$base/play", title, token).first)
        assertEquals(200, post("$base/play", live, token).first)

        // ABI TV im Hintergrund: Das Handy darf nicht "wird abgespielt" anzeigen
        FakeHost.isVisible = false
        assertEquals(503, post("$base/play", title, token).first)
        assertEquals(503, post("$base/play", live, token).first)
    }

    @Test
    fun handyGleichtMitGekoppeltemPcAb() {
        // PC: bis Folge 7 geschaut
        LocalStorage.init(MemoryStore())
        CastPairing.init(MemoryStore())
        LocalStorage.saveWatchProgress(entry("solo-leveling", 7, updatedAt = 2_000))
        LocalStorage.toggleWatchlist(AnimeCard(slug = "dune", title = "Dune", coverUrl = ""))

        val httpPort = freePort()
        CastServer.start(httpPort, freePort(), FakeHost)
        val base = "http://127.0.0.1:${CastServer.boundHttpPort}"

        val ping = get("$base/ping", token = null)
        assertEquals(4, ping.get("version").asInt)
        val tvId = ping.get("tvId").asString

        // Handy-Stand: großer Verlauf (mehr als die 64 KB, die andere Befehle dürfen)
        val phone = SyncState(
            watched = (1..3000).map { "/anime/one-piece/staffel-1/episode-$it" },
            progress = listOf(entry("solo-leveling", 5, updatedAt = 1_000))
        )
        val body = WatchSync.toJson(phone)
        assertTrue(body.length > 64 * 1024)

        // Ohne Kopplung kein Abgleich
        val refused = post("$base/sync", body, token = null)
        assertEquals(401, refused.first)

        // Koppeln wie am Handy: Code anfordern, den am PC angezeigten Code eingeben
        assertEquals(200, post("$base/pair/start", """{"clientName":"Test-Handy"}""", token = null).first)
        val code = (CastPairing.notice.value as PairingNotice.ShowCode).code
        val paired = post("$base/pair", """{"code":"$code","clientName":"Test-Handy"}""", token = null)
        assertEquals(200, paired.first)
        val pairObj = JsonParser.parseString(paired.second).asJsonObject
        assertEquals(tvId, pairObj.get("tvId").asString)
        val token = pairObj.get("token").asString

        val (status, response) = post("$base/sync", body, token)
        assertEquals(200, status)
        val merged = assertNotNull(WatchSync.fromJson(response))

        // Antwort und PC-Speicher haben beide Stände: neuere Folge vom PC, Verlauf vom Handy
        assertEquals(7, merged.progress.single().episodeNumber)
        assertEquals(3000, merged.watched.count { it.startsWith("/anime/one-piece/") })
        assertEquals(listOf("dune"), merged.watchlist.map { it.slug })
        assertTrue(LocalStorage.isEpisodeWatched("/anime/one-piece/staffel-1/episode-3000"))
        assertEquals(7, LocalStorage.getProgressForAnime("solo-leveling")?.episodeNumber)
    }

    private fun entry(slug: String, episode: Int, updatedAt: Long) = WatchProgressEntry(
        animeSlug = slug, animeTitle = slug, coverUrl = "", seasonLabel = "1", episodeNumber = episode,
        episodeTitle = "", episodePath = "/anime/$slug/staffel-1/episode-$episode", preferredLangKey = 1,
        positionMs = 600_000, durationMs = 1_400_000, updatedAt = updatedAt
    )

    private fun get(url: String, token: String?): JsonObject {
        val req = Request.Builder().url(url).apply { token?.let { header("Authorization", "Bearer $it") } }.build()
        client.newCall(req).execute().use { return JsonParser.parseString(it.body!!.string()).asJsonObject }
    }

    private fun post(url: String, body: String, token: String?): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .post(body.toRequestBody(json))
            .apply { token?.let { header("Authorization", "Bearer $it") } }
            .build()
        client.newCall(req).execute().use { return it.code to it.body!!.string() }
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private class MemoryStore : KeyValueStore {
        private val values = HashMap<String, Any>()
        override fun getString(key: String, default: String?) = values[key] as? String ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
        override fun putInt(key: String, value: Int) { values[key] = value }
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun putLong(key: String, value: Long) { values[key] = value }
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, default: Set<String>) = values[key] as? Set<String> ?: default
        override fun putStringSet(key: String, value: Set<String>) { values[key] = value.toSet() }
    }
}
