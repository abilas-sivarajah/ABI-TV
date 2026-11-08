package de.aniworld.tv.youtube

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/** Ein YouTube-Video (wie VideoItem in GX Tube, ohne Twitch). */
data class YtVideo(
    val id: String,
    val title: String,
    val channelName: String = "",
    val channelUrl: String? = null,
    val channelAvatar: String? = null,
    val thumbnail: String? = null,
    val durationSec: Long = -1,
    val viewCount: Long = -1,
    val uploadedAt: Long? = null,
    val uploadedText: String? = null,
    val isLive: Boolean = false,
    val isShort: Boolean = false,
) {
    val url: String get() = "https://www.youtube.com/watch?v=$id"
    val thumbnailOrDefault: String get() = thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"

    /** Shorts sind Hochkant-Videos fürs Handy – auf dem Fernseher blenden wir sie aus. */
    val looksLikeShort: Boolean
        get() = isShort || (title.contains("#shorts", ignoreCase = true) && durationSec in 0..180)
}

data class YtChannelRef(
    val url: String,
    val name: String,
    val avatar: String? = null,
    val subscriberCount: Long = -1,
)

sealed interface YtEntry {
    val key: String

    data class Video(val video: YtVideo) : YtEntry {
        override val key get() = "v:" + video.id
    }

    data class Channel(val channel: YtChannelRef) : YtEntry {
        override val key get() = "c:" + channel.url
    }
}

/** Abonnierter Kanal (nur auf dem Fernseher gespeichert). */
data class YtSubscription(val url: String, val name: String, val avatar: String? = null)

/** Verlaufseintrag mit Position zum Weiterschauen. */
data class YtHistoryEntry(
    val video: YtVideo,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val watchedAt: Long = 0,
) {
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val unfinished: Boolean get() = positionMs > 10_000 && progress < 0.92f
}

private val VIDEO_ID = Regex("""(?:[?&]v=|youtu\.be/|/shorts/|/embed/|/live/|/v/)([A-Za-z0-9_-]{11})""")
private val CHANNEL_ID = Regex("""/channel/(UC[A-Za-z0-9_-]{22})""")

fun ytVideoIdOf(url: String?): String? {
    if (url.isNullOrBlank()) return null
    VIDEO_ID.find(url)?.let { return it.groupValues[1] }
    return if (Regex("^[A-Za-z0-9_-]{11}$").matches(url)) url else null
}

/** Kanal-ID (UC…) aus einer Kanal-URL, sonst die URL selbst – zum Vergleichen von Abos. */
fun ytChannelKey(url: String?): String {
    if (url.isNullOrBlank()) return ""
    return CHANNEL_ID.find(url)?.groupValues?.get(1)
        ?: url.substringBefore('?').trimEnd('/').lowercase()
}

private fun fixUrl(url: String?): String? = when {
    url.isNullOrBlank() -> null
    url.startsWith("//") -> "https:$url"
    else -> url
}

/** Größtes Bild bis [maxWidth] Pixel Breite. */
fun List<Image>?.bestUrl(maxWidth: Int = Int.MAX_VALUE): String? {
    if (this.isNullOrEmpty()) return null
    val withWidth = filter { it.width > 0 }
    val pick = if (withWidth.isEmpty()) {
        minByOrNull { it.estimatedResolutionLevel.ordinal } ?: last()
    } else {
        withWidth.filter { it.width <= maxWidth }.maxByOrNull { it.width } ?: withWidth.minBy { it.width }
    }
    return fixUrl(pick.url)
}

fun StreamInfoItem.toYtVideo(): YtVideo? {
    val id = ytVideoIdOf(url) ?: return null
    val live = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM
    return YtVideo(
        id = id,
        title = name.orEmpty(),
        channelName = uploaderName.orEmpty(),
        channelUrl = uploaderUrl,
        channelAvatar = uploaderAvatars.bestUrl(240),
        // Für den Fernseher lieber ein großes Vorschaubild (bis 720 Pixel)
        thumbnail = thumbnails.bestUrl(720) ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        durationSec = duration,
        viewCount = viewCount,
        uploadedAt = runCatching { uploadDate?.instant?.toEpochMilli() }.getOrNull(),
        uploadedText = textualUploadDate,
        isLive = live,
        isShort = isShortFormContent || url.orEmpty().contains("/shorts/"),
    )
}

fun ChannelInfoItem.toYtChannel(): YtChannelRef = YtChannelRef(
    url = url,
    name = name.orEmpty(),
    avatar = thumbnails.bestUrl(400),
    subscriberCount = subscriberCount,
)

fun InfoItem.toYtEntry(): YtEntry? = when (this) {
    is StreamInfoItem -> toYtVideo()?.takeUnless { it.looksLikeShort }?.let { YtEntry.Video(it) }
    is ChannelInfoItem -> YtEntry.Channel(toYtChannel())
    else -> null
}

// ------------------------------------------------------------ Anzeige

/** 754 → "12:34", 3723 → "1:02:03" */
fun ytDuration(sec: Long): String {
    if (sec < 0) return ""
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** 1234567 → "1,2 Mio." */
fun ytCount(n: Long): String = when {
    n < 0 -> ""
    n < 1_000 -> n.toString()
    n < 1_000_000 -> trimDecimal(n / 1_000.0) + " Tsd."
    n < 1_000_000_000 -> trimDecimal(n / 1_000_000.0) + " Mio."
    else -> trimDecimal(n / 1_000_000_000.0) + " Mrd."
}

private fun trimDecimal(v: Double): String =
    if (v >= 100 || v == Math.floor(v)) v.toLong().toString() else "%.1f".format(v).replace('.', ',')

/** "1,2 Mio. Aufrufe · vor 3 Tagen" */
fun YtVideo.metaLine(): String = buildList {
    if (isLive) add("LIVE")
    if (viewCount >= 0) add(ytCount(viewCount) + if (isLive) " Zuschauer" else " Aufrufe")
    if (!isLive) (uploadedAt?.let { ytAgo(it) } ?: uploadedText?.takeIf { it.isNotBlank() })?.let { add(it) }
}.joinToString(" · ")

/** Zeitpunkt als "vor 3 Tagen" (YouTube liefert den Text je nach Anfrage auch auf Englisch). */
fun ytAgo(epochMs: Long, now: Long = System.currentTimeMillis()): String? {
    val sec = (now - epochMs) / 1000
    if (sec < 0) return null
    fun unit(n: Long, one: String, many: String) = "vor $n " + if (n == 1L) one else many
    return when {
        sec < 3600 -> unit((sec / 60).coerceAtLeast(1), "Minute", "Minuten")
        sec < 86_400 -> unit(sec / 3600, "Stunde", "Stunden")
        sec < 7 * 86_400 -> unit(sec / 86_400, "Tag", "Tagen")
        sec < 30 * 86_400 -> unit(sec / (7 * 86_400), "Woche", "Wochen")
        sec < 365 * 86_400 -> unit(sec / (30 * 86_400), "Monat", "Monaten")
        else -> unit(sec / (365 * 86_400), "Jahr", "Jahren")
    }
}
