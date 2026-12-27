package app.smradio.data

import app.smradio.playback.StationLink
import android.content.Context
import android.util.Log
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import app.smradio.text.UiText
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request

/** Stations of one country, downloaded by the app itself and kept in filesDir/synced-<cc>.json. */
@Serializable
data class SyncedCountry(val code: String, val fetchedAt: Long, val stations: List<Station>)

@Serializable
internal data class RbStation(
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
        // lists bundled with the app (assets/seed/synced-xx.json): used until the country is synced on the device
        try {
            context.assets.list("seed")?.filter { it.startsWith("synced-") && it.endsWith(".json") }?.forEach { n ->
                val s = json.decodeFromString(SyncedCountry.serializer(), context.assets.open("seed/$n").bufferedReader().use { it.readText() })
                if (out[s.code.lowercase()] == null) out[s.code.lowercase()] = s
            }
        } catch (t: Throwable) {
            Log.w(TAG, "seed load failed", t)
        }
        return out
    }

    /** Throws when the network is unreachable or the country has no usable stations (the old list stays then). */
    suspend fun sync(code: String, genreIds: Set<String>): SyncedCountry = withContext(Dispatchers.IO) {
        val cc = code.uppercase()
        val raw = fetch(cc, "json/stations/bycountrycodeexact/$cc?hidebroken=true&order=clickcount&reverse=true&limit=1500")
        val stations = convert(raw, cc, genreIds, MAX_PER_COUNTRY)
        if (stations.isEmpty()) throw UserError(UiText.res(R.string.sync_no_stations), "в базе нет подходящих станций")
        val result = SyncedCountry(cc.lowercase(), System.currentTimeMillis(), stations)
        file(cc).writeTextAtomically(json.encodeToString(SyncedCountry.serializer(), result))
        result
    }

    /** One station of the database by its name and the beginning of its number ([StationLink.uuidStart]): one the list of the country has no room for. */
    suspend fun search(code: String, name: String, uuidStart: String, genreIds: Set<String>): Station? = withContext(Dispatchers.IO) {
        val cc = code.uppercase()
        val query = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        val path = "json/stations/search?name=$query&countrycode=$cc&hidebroken=true&order=clickcount&reverse=true&limit=500"
        // the listener waits: the address that names the servers may take half a minute (log 27.12), these answer in a second
        val raw = try { fetch(cc, path, QUICK_HOSTS, quick) } catch (_: UserError) { fetch(cc, path) }
        convert(raw.filter { it.stationuuid.startsWith(uuidStart) }, cc, genreIds, 1).firstOrNull()
    }

    /** Client with a DNS fallback: some networks/ISPs fail to resolve radio-browser hosts, then we ask DoH. */
    private val client: OkHttpClient by lazy {
        http.newBuilder()
            .dns(FallbackDns(http))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /** Server names: the live list from the API itself, then a static fallback. Servers come and go (the docs say so). */
    private fun servers(): List<String> {
        val out = LinkedHashSet<String>()
        for (h in listOf("all", "de1")) {
            try {
                val req = Request.Builder().url("https://$h.api.radio-browser.info/json/servers")
                    .header("User-Agent", AppContainer.USER_AGENT).build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val arr = org.json.JSONArray(r.body?.string() ?: "[]")
                    for (i in 0 until arr.length()) {
                        val n = arr.getJSONObject(i).optString("name")
                        if (n.endsWith("radio-browser.info")) out += n
                    }
                }
            } catch (_: Exception) {
            }
            if (out.isNotEmpty()) break
        }
        val live = out.toMutableList().apply { shuffle() }
        val fallback = listOf("de1", "de2", "de3", "fi1", "nl1", "fr1", "at1", "all").map { "$it.api.radio-browser.info" }
        return (live + fallback).distinct()
    }

    private val quick: OkHttpClient by lazy { client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build() }

    private fun fetch(cc: String, path: String, hosts: List<String> = servers(), client: OkHttpClient = this.client): List<RbStation> {
        val errors = LinkedHashMap<String, String>()
        DebugLog.i("Sync", "серверы Radio Browser: ${hosts.joinToString { it.substringBefore('.') }}")
        for (host in hosts) {
            val t0 = System.currentTimeMillis()
            try {
                val req = Request.Builder()
                    .url("https://$host/$path")
                    .header("User-Agent", AppContainer.USER_AGENT)
                    .header(ProxyRouter.REGION_HEADER, cc.lowercase())
                    .build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    val body = r.body?.string() ?: throw IOException("empty answer")
                    DebugLog.i("Sync", "$host: ответ ${body.length / 1024} КБ за ${System.currentTimeMillis() - t0} мс ($cc)")
                    return json.decodeFromString(ListSerializer(RbStation.serializer()), body)
                }
            } catch (e: Exception) {
                errors[host.substringBefore('.')] = (e.message ?: e.javaClass.simpleName).take(60)
                Log.w(TAG, "$host failed: ${e.message}")
                DebugLog.w("Sync", "$host: ${e.javaClass.simpleName}: ${e.message} (${System.currentTimeMillis() - t0} мс)")
                if (errors.size >= 4) break
            }
        }
        throw errors.entries.joinToString("; ") { "${it.key}: ${it.value}" }.let { UserError(UiText.res(R.string.sync_unreachable, it), "нет связи с базой станций: $it") }
    }

    /** Radio Browser records -> app stations (working ones only, deduplicated, popular first). */
    internal fun convert(raw: List<RbStation>, cc: String, genreIds: Set<String>, max: Int): List<Station> {
        val seenUrl = HashSet<String>()
        val seenName = HashSet<String>()
        val brand = HashMap<String, Int>()
        val stations = ArrayList<Station>()
        for (x in raw.sortedByDescending { it.clickcount }) {
            if (stations.size >= max) break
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
        return stations
    }

    /** Parses a Radio Browser JSON export (the "json/stations/bycountrycodeexact/XX" file). */
    fun fromJson(text: String, cc: String, genreIds: Set<String>): List<Station> =
        convert(json.decodeFromString(ListSerializer(RbStation.serializer()), text), cc.uppercase(), genreIds, IMPORT_MAX)

    /** Plain (name, address) pairs from m3u / pls / xspf files: no genre data, so the genre is guessed from the name. */
    fun fromEntries(entries: List<Pair<String, String>>, cc: String, genreIds: Set<String>): List<Station> {
        val seenUrl = HashSet<String>()
        val seenName = HashSet<String>()
        val out = ArrayList<Station>()
        for ((rawName, rawUrl) in entries) {
            if (out.size >= IMPORT_MAX) break
            val url = rawUrl.trim()
            if (!url.startsWith("http")) continue
            val name = rawName.trim().ifEmpty { url.substringAfter("://").substringBefore('/') }
            val nk = name.lowercase().filter { it.isLetterOrDigit() }
            val uk = url.removePrefix("https://").removePrefix("http://").substringBefore('?')
            if (!seenUrl.add(uk) || (nk.isNotEmpty() && !seenName.add(nk))) continue
            var genre = genreOf("", name)
            if (genre !in genreIds) genre = "eclectic"
            out += userStation(cc, name, url, genre, guessFormat(url), null, null)
        }
        return out
    }

    /** Same keyword rules as catalog/src/import.ts genreOf(). */
    internal fun genreOf(tags: String, name: String): String {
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
        val QUICK_HOSTS = listOf("de1", "fi1", "de2").map { "$it.api.radio-browser.info" }
        const val MAX_PER_COUNTRY = 300
        const val IMPORT_MAX = 500
    }
}

/** System DNS first; if it cannot resolve the name, ask Cloudflare / Google DNS-over-HTTPS (by IP, no DNS needed). */
internal class FallbackDns(private val http: OkHttpClient) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        try {
            return Dns.SYSTEM.lookup(hostname)
        } catch (e: UnknownHostException) {
            val viaDoh = doh(hostname)
            if (viaDoh.isNotEmpty()) {
                DebugLog.w("DNS", "система не нашла $hostname — адрес получен через DoH: ${viaDoh.first().hostAddress}")
                return viaDoh
            }
            DebugLog.w("DNS", "$hostname не найден ни системой, ни через DoH")
            throw e
        }
    }

    private fun doh(host: String): List<InetAddress> {
        val plain = http.newBuilder().dns(Dns.SYSTEM).callTimeout(8, TimeUnit.SECONDS).build()
        for (base in listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/resolve")) {
            try {
                val req = Request.Builder().url("$base?name=$host&type=A")
                    .header("Accept", "application/dns-json").build()
                plain.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val ans = org.json.JSONObject(r.body?.string() ?: return@use).optJSONArray("Answer") ?: return@use
                    val ips = ArrayList<InetAddress>()
                    for (i in 0 until ans.length()) {
                        val o = ans.getJSONObject(i)
                        if (o.optInt("type") == 1) ips += InetAddress.getByName(o.optString("data"))
                    }
                    if (ips.isNotEmpty()) return ips
                }
            } catch (_: Exception) {
            }
        }
        return emptyList()
    }
}

fun guessFormat(url: String): String {
    val u = url.substringBefore('?').lowercase()
    return when {
        u.endsWith(".m3u8") -> "hls"
        u.endsWith(".aac") || u.endsWith(".aacp") -> "aac"
        u.endsWith(".ogg") || u.endsWith(".opus") -> "ogg"
        else -> "mp3"
    }
}

/** A station added by the user (manual form or file import). */
fun userStation(cc: String, name: String, url: String, genre: String, format: String, freq: String?, kbps: Int?): Station =
    Station(
        id = "u-${cc.lowercase()}-" + Integer.toHexString((url.removePrefix("https://").removePrefix("http://").substringBefore('?')).hashCode()),
        name = name,
        region = cc.lowercase(),
        frequency = freq?.takeIf { it.isNotBlank() } ?: "WEB",
        genres = listOf(genre),
        streams = listOf(
            Stream(
                url = url, format = format, bitrate = kbps?.takeIf { it > 0 },
                quality = if ((kbps ?: 0) >= 96) "high" else if ((kbps ?: 99) in 1..47) "low" else "medium",
                https = url.startsWith("https:"),
            )
        ),
    )
