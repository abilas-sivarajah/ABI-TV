package de.aniworld.tv.cast

import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.model.WatchProgressEntry
import de.aniworld.tv.data.sync.WatchSync
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import de.aniworld.tv.platform.AppLog
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * HTTP- und UDP-Server, über den gekoppelte Handys Fernseher bzw. PC finden und steuern.
 * Was bei "play" oder "control" passiert, entscheidet der jeweilige [CastHost].
 */
object CastServer {

    private const val TAG = "CastServer"
    // 2 = Kopplung, 3 = Live-Sender per /play, 4 = Abgleich von Verlauf und Merkliste per /sync
    private const val PROTOCOL_VERSION = 4
    private const val MAX_BODY_BYTES = 64 * 1024
    // Der ganze Verlauf (alle gesehenen Folgen) passt nicht in 64 KB; nur gekoppelte Handys dürfen so viel senden
    private const val MAX_SYNC_BODY_BYTES = 8 * 1024 * 1024
    private const val MAX_LINE_BYTES = 8 * 1024
    private const val MAX_DISCARD_MS = 5_000L

    private var serverSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private val isRunning = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private lateinit var host: CastHost

    /** Port, auf dem der HTTP-Server tatsächlich lauscht (0 = keiner). */
    @Volatile
    var boundHttpPort: Int = 0
        private set

    fun start(httpPort: Int, udpPort: Int, host: CastHost) {
        if (isRunning.getAndSet(true)) return
        this.host = host

        // 1. HTTP Server starten. Ist der Port belegt (am PC z. B. durch ein anderes Programm),
        // auf einen freien ausweichen: Das Handy übernimmt den Port aus der UDP-Antwort.
        val ss = bindHttpServer(httpPort, udpPort)
        if (ss == null) {
            AppLog.e(TAG, "Kein freier Port für den HTTP Cast-Server gefunden (ab $httpPort)")
        } else {
            serverSocket = ss
            boundHttpPort = ss.localPort
        }
        if (ss != null) executor.execute {
            try {
                AppLog.i(TAG, "HTTP Cast-Server lauscht auf Port ${ss.localPort}")

                while (isRunning.get()) {
                    try {
                        val client = ss.accept()
                        executor.execute {
                            // Ein Fehler in einem Pool-Thread würde sonst die ganze App beenden
                            // (z. B. Timeout, wenn ein Gerät im WLAN den Port öffnet und nichts sendet)
                            try {
                                handleClient(client)
                            } catch (e: Exception) {
                                AppLog.w(TAG, "Anfrage abgebrochen: ${e.javaClass.simpleName}")
                            }
                        }
                    } catch (e: Exception) {
                        if (!isRunning.get()) break
                    }
                }
            } catch (e: Exception) {
                AppLog.e(TAG, "Fehler im HTTP Server-Thread", e)
            }
        }

        // 2. UDP Discovery Listener starten (als Ausfallsicherung zu mDNS)
        executor.execute {
            try {
                val udp = DatagramSocket(null)
                udp.reuseAddress = true
                udp.bind(InetSocketAddress("0.0.0.0", udpPort))
                udpSocket = udp
                AppLog.i(TAG, "UDP Discovery-Server lauscht auf Port $udpPort")

                val buffer = ByteArray(512)
                while (isRunning.get()) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        udp.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        if (msg.startsWith("ANIWORLD_DISCOVER")) {
                            if (boundHttpPort == 0) continue
                            val respStr = "ANIWORLD_PONG:$boundHttpPort:${host.deviceName}:${host.deviceModel}"
                            val respBytes = respStr.toByteArray(Charsets.UTF_8)
                            val respPacket = DatagramPacket(
                                respBytes,
                                respBytes.size,
                                packet.address,
                                packet.port
                            )
                            udp.send(respPacket)
                            AppLog.d(TAG, "Discovery-Anfrage von ${packet.address} beantwortet")
                        }
                    } catch (e: Exception) {
                        if (!isRunning.get()) break
                    }
                }
            } catch (e: Exception) {
                AppLog.e(TAG, "Fehler im UDP Discovery-Thread", e)
            }
        }
    }

    private fun bindHttpServer(preferredPort: Int, udpPort: Int): ServerSocket? {
        val candidates = listOf(preferredPort) + (preferredPort + 2..preferredPort + 12).filter { it != udpPort }
        for (port in candidates) {
            val ss = ServerSocket()
            try {
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("0.0.0.0", port))
                if (port != preferredPort) AppLog.w(TAG, "Port $preferredPort ist belegt – weiche auf $port aus")
                return ss
            } catch (e: Exception) {
                runCatching { ss.close() }
            }
        }
        return null
    }

    fun stop() {
        isRunning.set(false)
        boundHttpPort = 0
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null

        try {
            udpSocket?.close()
        } catch (_: Exception) {}
        udpSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 8000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()

            val requestLine = readHttpLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0].uppercase()
            val path = parts[1]

            // HTTP Header lesen
            var contentLength = 0
            var token: String? = null
            while (true) {
                val line = readHttpLine(input) ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                } else if (line.startsWith("Authorization:", ignoreCase = true)) {
                    token = line.substringAfter(":").trim().removePrefix("Bearer ").trim()
                }
            }

            // Nur Suche und Kopplung sind offen; alles andere braucht ein gekoppeltes Handy
            val isPublic = path.startsWith("/ping") || path.startsWith("/pair")
            val isAuthorized = isPublic || CastPairing.isAuthorized(token)

            // Große Anfragen (ganzer Verlauf) nur von gekoppelten Handys annehmen
            val maxBody = if (isAuthorized && method == "POST" && path.startsWith("/sync")) MAX_SYNC_BODY_BYTES else MAX_BODY_BYTES
            if (contentLength !in 0..maxBody) {
                if (isAuthorized) {
                    sendJson(out, 413, "Payload Too Large", errorJson("too_large"))
                } else {
                    sendJson(out, 401, "Unauthorized", errorJson("pairing_required"))
                }
                discardBody(s, input, contentLength)
                return
            }

            // HTTP Body lesen (falls vorhanden). Content-Length zählt Bytes, nicht Zeichen:
            // als Bytes lesen, sonst blockieren Umlaute im Titel bis zum Timeout.
            val body = if (contentLength > 0) {
                val bytes = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val r = input.read(bytes, readTotal, contentLength - readTotal)
                    if (r == -1) break
                    readTotal += r
                }
                String(bytes, 0, readTotal, Charsets.UTF_8)
            } else ""

            if (!isAuthorized) {
                sendJson(out, 401, "Unauthorized", errorJson("pairing_required"))
                return
            }

            when {
                method == "GET" && path.startsWith("/ping") -> {
                    val json = JsonObject().apply {
                        addProperty("status", "ok")
                        addProperty("service", "aniworld_tv_cast")
                        addProperty("name", host.deviceName)
                        addProperty("model", host.deviceModel)
                        addProperty("version", PROTOCOL_VERSION)
                        addProperty("tvId", CastPairing.tvId)
                        addProperty("paired", CastPairing.isAuthorized(token))
                    }.toString()
                    sendJson(out, 200, "OK", json)
                }

                method == "POST" && path.startsWith("/pair/start") -> {
                    val clientName = parseObject(body)?.get("clientName")?.asString.orEmpty()
                    if (CastPairing.startPairing(clientName)) {
                        sendJson(out, 200, "OK", JsonObject().apply { addProperty("success", true) }.toString())
                    } else {
                        sendJson(out, 429, "Too Many Requests", errorJson("blocked"))
                    }
                }

                method == "POST" && path.startsWith("/pair") -> {
                    val obj = parseObject(body)
                    val code = obj?.get("code")?.asString.orEmpty()
                    val clientName = obj?.get("clientName")?.asString.orEmpty()
                    when (val result = CastPairing.completePairing(code, clientName)) {
                        is PairResult.Success -> sendJson(
                            out, 200, "OK",
                            JsonObject().apply {
                                addProperty("token", result.token)
                                addProperty("tvId", CastPairing.tvId)
                            }.toString()
                        )
                        is PairResult.WrongCode -> sendJson(
                            out, 403, "Forbidden",
                            JsonObject().apply {
                                addProperty("error", "wrong_code")
                                addProperty("attemptsLeft", result.attemptsLeft)
                            }.toString()
                        )
                        PairResult.Expired -> sendJson(out, 410, "Gone", errorJson("expired"))
                        PairResult.Blocked -> sendJson(out, 429, "Too Many Requests", errorJson("blocked"))
                    }
                }

                method == "GET" && path.startsWith("/status") -> {
                    val status = host.castStatus.value
                    val json = JsonObject().apply {
                        addProperty("isPlaying", status.isPlaying)
                        addProperty("title", status.title)
                        addProperty("episodeTitle", status.episodeTitle)
                        addProperty("seasonLabel", status.seasonLabel)
                        addProperty("episodeNumber", status.episodeNumber)
                        addProperty("positionMs", status.positionMs)
                        addProperty("durationMs", status.durationMs)
                    }.toString()
                    sendResponse(out, 200, "OK", "application/json", json)
                }

                method == "POST" && path.startsWith("/play") -> {
                    try {
                        val obj = JsonParser.parseString(body).asJsonObject
                        // Ab Protokoll 3: Live-Sender direkt per Stream-Adresse
                        if (obj.get("type")?.asString == "live") {
                            val streamUrl = obj.get("streamUrl")?.asString.orEmpty()
                            if (!streamUrl.startsWith("http://", true) && !streamUrl.startsWith("https://", true)) {
                                sendJson(out, 400, "Bad Request", errorJson("bad_stream_url"))
                                return
                            }
                            val headers = obj.getAsJsonObject("headers")?.entrySet()
                                ?.associate { (key, value) -> key to value.asString }
                                .orEmpty()
                            val started = host.handleLiveCommand(
                                channelName = obj.get("channelName")?.asString.orEmpty(),
                                streamUrl = streamUrl,
                                logoUrl = obj.get("logoUrl")?.asString.orEmpty(),
                                headers = headers
                            )
                            if (started) {
                                sendJson(out, 200, "OK", JsonObject().apply { addProperty("success", true) }.toString())
                            } else {
                                sendJson(out, 503, "Service Unavailable", errorJson("app_not_visible"))
                            }
                            return
                        }
                        val cmd = PlayCommand(
                            animeSlug = obj.get("animeSlug")?.asString.orEmpty(),
                            animeTitle = obj.get("animeTitle")?.asString.orEmpty(),
                            coverUrl = obj.get("coverUrl")?.asString.orEmpty(),
                            episodePath = obj.get("episodePath")?.asString.orEmpty(),
                            episodeNumber = obj.get("episodeNumber")?.asInt ?: 1,
                            seasonLabel = obj.get("seasonLabel")?.asString ?: "1",
                            titleDe = obj.get("titleDe")?.asString.orEmpty(),
                            preferredLangKey = obj.get("preferredLangKey")?.asInt ?: 1,
                            positionMs = obj.get("positionMs")?.asLong ?: 0L
                        )
                        // Vom Handy mitgeschickte Stelle merken: Der Player (TV und PC) setzt dort fort,
                        // wo man auf dem Handy war, statt bei seiner eigenen gespeicherten Stelle
                        if (cmd.positionMs > 5_000L && cmd.episodePath.isNotBlank()) {
                            LocalStorage.saveWatchProgress(
                                WatchProgressEntry(
                                    animeSlug = cmd.animeSlug,
                                    animeTitle = cmd.animeTitle,
                                    coverUrl = cmd.coverUrl,
                                    seasonLabel = cmd.seasonLabel,
                                    episodeNumber = cmd.episodeNumber,
                                    episodeTitle = cmd.titleDe,
                                    episodePath = cmd.episodePath,
                                    preferredLangKey = cmd.preferredLangKey,
                                    positionMs = cmd.positionMs,
                                    durationMs = obj.get("durationMs")?.asLong ?: 0L,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        }
                        if (!host.handlePlayCommand(cmd)) {
                            sendJson(out, 503, "Service Unavailable", errorJson("app_not_visible"))
                            return
                        }
                        val resp = JsonObject().apply {
                            addProperty("success", true)
                            addProperty("message", "Playback gestartet auf TV")
                        }.toString()
                        sendResponse(out, 200, "OK", "application/json", resp)
                    } catch (e: Exception) {
                        AppLog.e(TAG, "Fehler beim Verarbeiten von /play", e)
                        sendJson(out, 400, "Bad Request", errorJson("bad_request"))
                    }
                }

                method == "POST" && path.startsWith("/sync") -> {
                    // Das Handy schickt seinen Stand; beide Stände werden zusammengeführt, hier gespeichert
                    // und als Antwort zurückgeschickt, damit das Handy danach genau denselben Stand hat
                    val remote = WatchSync.fromJson(body)
                    if (remote == null) {
                        sendJson(out, 400, "Bad Request", errorJson("bad_request"))
                        return
                    }
                    val merged = LocalStorage.applySyncState(remote)
                    AppLog.i(
                        TAG,
                        "Abgleich: ${merged.watched.size} gesehene Folgen, ${merged.progress.size} in Weiterschauen, " +
                            "${merged.watchlist.size} auf der Merkliste"
                    )
                    sendJson(out, 200, "OK", WatchSync.toJson(merged))
                }

                method == "POST" && path.startsWith("/control") -> {
                    try {
                        val obj = JsonParser.parseString(body).asJsonObject
                        val action = obj.get("action")?.asString.orEmpty()
                        val arg = obj.get("arg")?.asLong ?: 0L
                        val handled = host.handleControlCommand(action, arg)
                        val resp = JsonObject().apply {
                            addProperty("success", handled)
                            addProperty("action", action)
                        }.toString()
                        sendResponse(out, 200, "OK", "application/json", resp)
                    } catch (e: Exception) {
                        sendJson(out, 400, "Bad Request", errorJson("bad_request"))
                    }
                }

                else -> {
                    sendResponse(out, 404, "Not Found", "text/plain", "Endpoint not found")
                }
            }
        }
    }

    /**
     * Abgelehnte Anfrage noch zu Ende empfangen (und wegwerfen): Schließt der Server, während das Handy noch
     * sendet, bricht die Verbindung ab und das Handy sieht statt der Antwort nur einen Netzwerkfehler.
     */
    private fun discardBody(socket: Socket, input: InputStream, contentLength: Int) {
        runCatching {
            socket.shutdownOutput()
            socket.soTimeout = 1000
            val deadline = System.currentTimeMillis() + MAX_DISCARD_MS
            val buffer = ByteArray(16 * 1024)
            var left = contentLength.coerceIn(0, MAX_SYNC_BODY_BYTES)
            while (left > 0 && System.currentTimeMillis() < deadline) {
                val read = input.read(buffer, 0, minOf(buffer.size, left))
                if (read == -1) break
                left -= read
            }
        }
    }

    /** Liest eine Zeile bis LF als UTF-8, ohne über das Zeilenende hinaus zu puffern. */
    private fun readHttpLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) {
                if (buf.size() == 0) return null
                break
            }
            if (b == '\n'.code) break
            if (buf.size() >= MAX_LINE_BYTES) return null
            buf.write(b)
        }
        return buf.toString("UTF-8").trimEnd('\r')
    }

    private fun parseObject(body: String): JsonObject? =
        runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()

    private fun errorJson(code: String): String =
        JsonObject().apply { addProperty("error", code) }.toString()

    private fun sendJson(out: OutputStream, statusCode: Int, statusText: String, json: String) =
        sendResponse(out, statusCode, statusText, "application/json", json)

    private fun sendResponse(
        out: OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: String
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: $contentType; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        if (bytes.isNotEmpty()) {
            out.write(bytes)
        }
        out.flush()
    }
}
