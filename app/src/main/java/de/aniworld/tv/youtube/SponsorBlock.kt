package de.aniworld.tv.youtube

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.security.MessageDigest

data class SponsorSegment(
    val segment: List<Double>? = null,
    val category: String? = null,
    val actionType: String? = null,
    @SerializedName("UUID") val uuid: String? = null,
) {
    val startMs: Long get() = ((segment?.getOrNull(0) ?: 0.0) * 1000).toLong()
    val endMs: Long get() = ((segment?.getOrNull(1) ?: 0.0) * 1000).toLong()
}

private data class SponsorVideo(
    val videoID: String? = null,
    val segments: List<SponsorSegment>? = null,
)

/**
 * SponsorBlock (sponsor.ajay.app): von der Community markierte Werbe-Abschnitte im Video
 * (Sponsor, Eigenwerbung, "Abonnieren nicht vergessen") – werden automatisch übersprungen.
 * Abfrage über die ersten 4 Zeichen des SHA-256-Hashs, damit der Server die Video-ID nicht erfährt.
 */
object SponsorBlock {
    private val gson = Gson()

    suspend fun segments(videoId: String, enabled: Set<String>): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (enabled.isEmpty()) return@withContext emptyList()
        runCatching {
            val prefix = sha256(videoId).take(4)
            val cats = enabled.joinToString(",", "[", "]") { "\"$it\"" }
            val url = "https://sponsor.ajay.app/api/skipSegments/$prefix?categories=" +
                URLEncoder.encode(cats, "UTF-8")
            val request = okhttp3.Request.Builder().url(url).header("User-Agent", "ABI-TV").build()
            YtHttp.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val type = object : TypeToken<List<SponsorVideo>>() {}.type
                gson.fromJson<List<SponsorVideo>>(response.body?.string().orEmpty(), type)
                    .orEmpty()
                    .firstOrNull { it.videoID == videoId }
                    ?.segments
                    .orEmpty()
                    .filter { (it.actionType ?: "skip") == "skip" && it.endMs > it.startMs }
            }
        }.getOrDefault(emptyList())
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
