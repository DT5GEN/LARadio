package app.smradio.data

import android.content.Context
import android.util.Log
import app.smradio.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Stations of one country, downloaded by the app itself and kept in filesDir/synced-<cc>.json. */
@Serializable
data class SyncedCountry(val code: String, val fetchedAt: Long, val stations: List<Station>)

@Serializable
private data class RbStation(
    val stationuuid: String = "",
    val name: String = "",
    val url: String = "",
    @SerialName("url_resolved") val urlResolved: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val tags: String = "",
    val homepage: String = "",
    val hls: Int = 0,
    val lastcheckok: Int = 0,
    val clickcount: Int = 0,
)

/**
 * "Synchronise the stations of a country": downloads the working stations (hidebroken, last check ok) from the
 * Radio Browser community database, keeps the most popular ones and replaces the previous list completely,
 * so dead links disappear and new stations appear. Runs on demand and automatically once a day (PlayerViewModel).
 */
class CountrySync(private val context: Context, private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private fun file(code: String) = File(context.filesDir, "synced-${code.lowercase()}.json")

    fun loadAll(): Map<String, SyncedCountry> {
        val out = HashMap<String, SyncedCountry>()
        context.filesDir.listFiles { f -> f.name.startsWith("synced-") && f.name.endsWith(".json") }?.forEach { f ->
            try {
                val s = json.decodeFromString(SyncedCountry.serializer(), f.readText())
                out[s.code.lowercase()] = s
            } catch (t: Throwable) {
                Log.w(TAG, "bad file ${f.name}", t)
            }
        }
        return out
    }

    /** Throws when the network is unreachable or the country has no usable stations (the old list stays then). */
    suspend fun sync(code: String, genreIds: Set<String>): SyncedCountry = withContext(Dispatchers.IO) {
        val cc = code.uppercase()
        val raw = fetch(cc)
        val seenUrl = HashSet<String>()
        val seenName = HashSet<String>()
        val brand = HashMap<String, Int>()
        val stations = ArrayList<Station>()
        for (x in raw.sortedByDescending { it.clickcount }) {
            if (stations.size >= MAX_PER_COUNTRY) break
            if (x.lastcheckok != 1 || x.name.isBlank()) continue
            val url = x.urlResolved.ifBlank { x.url }
            if (!url.startsWith("http")) continue
            val codec = x.codec.lowercase()
            val hls = x.hls == 1
            if (!hls && !(codec.contains("mp3") || codec.contains("aac") || codec.contains("ogg") || codec.contains("opus") || codec.contains("flac"))) continue
            val name = x.name.split(" - ").first().trim().ifEmpty { x.name.trim() }
            val nameKey = name.lowercase().filter { it.isLetterOrDigit() }
            val urlKey = url.removePrefix("https://").removePrefix("http://").substringBefore('?')
            if (nameKey.isEmpty() || !seenUrl.add(urlKey) || !seenName.add(nameKey)) continue
            val b = name.lowercase().split(Regex("\\s+")).first()
            if ((brand[b] ?: 0) >= 3) continue
            brand[b] = (brand[b] ?: 0) + 1
            var genre = genreOf(x.tags, name)
            if (genre !in genreIds) genre = if ("eclectic" in genreIds) "eclectic" else genreIds.firstOrNull() ?: "eclectic"
            val freq = Regex("(\\d{2,3}\\.\\d)\\s*(FM|AM)?", RegexOption.IGNORE_CASE).find(x.name)
            val kbps = x.bitrate
            val format = when {
                hls -> "hls"
                codec.contains("aac") -> "aac"
                codec.contains("ogg") || codec.contains("opus") -> "ogg"
                codec.contains("flac") -> "flac"
                else -> "mp3"
            }
            stations += Station(
                id = "rb-${cc.lowercase()}-${x.stationuuid.take(8)}",
                name = name,
                region = cc.lowercase(),
                frequency = freq?.let { "${it.groupValues[1]} ${(it.groupValues[2].ifEmpty { "FM" }).uppercase()}" } ?: "WEB",
                genres = listOf(genre),
                description = x.tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(", ").ifEmpty { null },
                homepage = x.homepage.ifBlank { null },
                streams = listOf(
                    Stream(
                        url = url, format = format, bitrate = kbps.takeIf { it > 0 },
                        quality = if (kbps >= 96) "high" else if (kbps in 1..47) "low" else "medium",
                        https = url.startsWith("https:"),
                    )
                ),
            )
        }
        if (stations.isEmpty()) throw IOException("В базе нет подходящих станций для этой страны")
        val result = SyncedCountry(cc.lowercase(), System.currentTimeMillis(), stations)
        val tmp = File(context.filesDir, "synced-${cc.lowercase()}.tmp")
        tmp.writeText(json.encodeToString(SyncedCountry.serializer(), result))
        if (!tmp.renameTo(file(cc))) { file(cc).writeText(tmp.readText()); tmp.delete() }
        result
    }

    private fun fetch(cc: String): List<RbStation> {
        var last: Exception? = null
        for (host in HOSTS) {
            try {
                val req = Request.Builder()
                    .url("https://$host.api.radio-browser.info/json/stations/bycountrycodeexact/$cc?hidebroken=true&order=clickcount&reverse=true&limit=1500")
                    .header("User-Agent", AppContainer.USER_AGENT)
                    .build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    val body = r.body?.string() ?: throw IOException("пустой ответ")
                    return json.decodeFromString(ListSerializer(RbStation.serializer()), body)
                }
            } catch (e: Exception) {
                last = e
                Log.w(TAG, "$host failed: ${e.message}")
            }
        }
        throw IOException("Нет связи с базой станций (${last?.message ?: "?"})")
    }

    /** Same keyword rules as catalog/src/import.ts genreOf(). */
    private fun genreOf(tags: String, name: String): String {
        val t = "$tags $name".lowercase()
        fun has(vararg w: String) = w.any { t.contains(it) }
        return when {
            has("flamenco", "folk", "folklore", "copla") -> "folk"
            has("dansband", "schlager") -> "schlager"
            has("noticias", "actualidad", "deportes", "nyheter", "nacional") -> "news"
            has("classic hip", "oldschool", "old school", "90s hip") -> "classic-hiphop"
            has("hip hop", "hip-hop", "hiphop", "rap", "trap") -> "hiphop"
            has("r&b", "rnb", "soul", "funk", "motown", "urban") -> "rnb"
            has("latin", "reggaeton", "salsa", "bachata", "cumbia", "latino") -> "latin"
            has("jazz", "blues", "bebop") -> "jazz"
            has("classical", "opera", "orchestra") -> "classical"
            has("country") -> "country"
            has("alternative", "indie", "punk", "grunge", "new wave") -> "alternative"
            has("rock", "metal") -> "rock"
            has("electronic", "edm", "house", "techno", "dance", "trance", "dubstep", "lounge", "chill") -> "electronic"
            has("news", "talk", "sports", "politic") -> "news"
            has("oldies", "classic hits", "80s", "70s", "90s", "retro", "disco", "nostalgia") -> "classic-hits"
            has("adult contemporary", "easy listening", "soft", "beautiful music") -> "adult"
            has("top 40", "pop", "hits", "hot ac", "chr") -> "top40"
            else -> "eclectic"
        }
    }

    private companion object {
        const val TAG = "CountrySync"
        const val MAX_PER_COUNTRY = 300
        val HOSTS = listOf("de1", "de2", "fr1", "nl1", "at1")
    }
}
