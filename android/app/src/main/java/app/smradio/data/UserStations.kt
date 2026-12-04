package app.smradio.data

import android.content.Context
import android.util.Log
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.text.UiText
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** Stations the user added by hand or imported from a file: filesDir/user-stations.json. Never touched by country sync. */
class UserStationStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val file get() = File(context.filesDir, "user-stations.json")

    fun load(): List<Station> = try {
        if (file.exists()) json.decodeFromString(ListSerializer(Station.serializer()), file.readText()) else emptyList()
    } catch (t: Throwable) {
        Log.w("UserStations", "bad file", t)
        emptyList()
    }

    fun save(list: List<Station>) {
        val tmp = File(context.filesDir, "user-stations.tmp")
        tmp.writeText(json.encodeToString(ListSerializer(Station.serializer()), list))
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }
}

/** Splits an m3u / pls / xspf text into (name, address) pairs. */
object PlaylistParser {
    fun parse(text: String): List<Pair<String, String>> {
        val t = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return when {
            t.contains("<playlist", ignoreCase = true) && t.contains("<location", ignoreCase = true) -> xspf(t)
            t.contains("[playlist]", ignoreCase = true) -> pls(t)
            else -> m3u(t)
        }
    }

    private fun m3u(t: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        var name = ""
        for (raw in t.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> name = line.substringAfterLast(',', "").trim()
                line.startsWith("#") || line.isEmpty() -> {}
                else -> { out += name to line; name = "" }
            }
        }
        return out
    }

    private fun pls(t: String): List<Pair<String, String>> {
        val files = HashMap<Int, String>()
        val titles = HashMap<Int, String>()
        for (raw in t.lineSequence()) {
            val m = Regex("^(File|Title)(\\d+)=(.*)$", RegexOption.IGNORE_CASE).find(raw.trim()) ?: continue
            val n = m.groupValues[2].toInt()
            if (m.groupValues[1].equals("File", true)) files[n] = m.groupValues[3].trim() else titles[n] = m.groupValues[3].trim()
        }
        return files.keys.sorted().map { (titles[it] ?: "") to files.getValue(it) }
    }

    private fun xspf(t: String): List<Pair<String, String>> {
        fun un(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        return Regex("<track>(.*?)</track>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).findAll(t).mapNotNull { m ->
            val body = m.groupValues[1]
            val loc = Regex("<location>(.*?)</location>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1)?.trim() ?: return@mapNotNull null
            val title = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1)?.trim() ?: ""
            un(title) to un(loc)
        }.toList()
    }
}

/** Opens a stream address, follows simple playlists and makes sure real audio comes out. */
class StreamChecker(http: OkHttpClient) {
    class Ok(val url: String, val format: String, val bitrate: Int?, val icyName: String?)

    private val client = http.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    /** True when the internet itself works (a tiny request to a public connectivity-test address). */
    suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url("https://www.gstatic.com/generate_204").build()).execute().use { it.code in 200..399 }
        } catch (_: Exception) {
            false
        }
    }

    /** Throws [UserError] with a short explanation for the user when the station cannot be played. */
    suspend fun check(address: String): Ok = withContext(Dispatchers.IO) {
        var url = address.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) throw UserError(UiText.res(R.string.station_check_scheme), "адрес не http(s)")
        for (step in 0..3) {
            val req = Request.Builder().url(url).header("User-Agent", AppContainer.USER_AGENT).header("Icy-MetaData", "1").build()
            val next: String? = try {
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw UserError(UiText.res(R.string.station_check_http, r.code), "станция ответила HTTP ${r.code}")
                    val ct = (r.header("Content-Type") ?: "").lowercase()
                    val path = url.substringBefore('?').lowercase()
                    if (ct.contains("mpegurl") && path.endsWith(".m3u8") || path.endsWith(".m3u8")) {
                        return@withContext Ok(url, "hls", null, null)
                    }
                    val isList = ct.contains("mpegurl") || ct.contains("scpls") || ct.contains("xspf") || path.endsWith(".m3u") || path.endsWith(".pls")
                    if (isList) {
                        val body = r.body?.source()?.let { it.request(65_536); it.buffer.snapshot().utf8() } ?: ""
                        return@use PlaylistParser.parse(body).map { it.second }.firstOrNull { it.startsWith("http") }
                            ?: throw UserError(UiText.res(R.string.station_check_no_stream), "в плейлисте нет адреса потока")
                    }
                    val icy = r.headers.names().any { it.startsWith("icy-", ignoreCase = true) }
                    val audio = ct.startsWith("audio/") || ct.contains("ogg") || ct.contains("octet-stream") || ct.contains("mpeg") || ct.contains("aac") || icy
                    if (!audio) throw UserError(UiText.res(R.string.station_check_not_audio, ct), "это не аудиопоток ($ct)")
                    val stream = r.body?.byteStream() ?: throw UserError(UiText.res(R.string.station_check_empty), "пустой ответ")
                    val buf = ByteArray(8192)
                    var got = 0
                    while (got < 4096) {
                        val n = stream.read(buf, got, buf.size - got)
                        if (n < 0) break
                        got += n
                    }
                    if (got < 2048) throw UserError(UiText.res(R.string.station_check_silent), "поток не отдаёт звук")
                    val format = when {
                        ct.contains("aac") -> "aac"
                        ct.contains("ogg") -> "ogg"
                        ct.contains("mpeg") || ct.contains("mp3") -> "mp3"
                        else -> guessFormat(url)
                    }
                    val br = r.header("icy-br")?.substringBefore(',')?.trim()?.toIntOrNull()
                    return@withContext Ok(url, format, br, r.header("icy-name")?.trim()?.takeIf { it.isNotEmpty() })
                }
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                throw e.message?.let { IOException(it) } ?: UserError(UiText.res(R.string.error_generic), "ошибка")
            }
            url = next ?: break
        }
        throw UserError(UiText.res(R.string.station_check_failed), "не удалось получить поток по этому адресу")
    }
}
