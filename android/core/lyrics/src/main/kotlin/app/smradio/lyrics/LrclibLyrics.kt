package app.smradio.lyrics

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Lyrics from LRCLIB (open database, no key). Lyrics are copyrighted, so they are never bundled: they are
 * requested for the song that plays and kept only in this phone's cache. A song that is not in the database is
 * asked again after a day (the database fills itself in the background).
 */
class LrclibLyrics(
    private val http: OkHttpClient,
    private val dir: File,
    private val now: () -> Long = System::currentTimeMillis,
) : LyricsRepository, LyricsSearch {
    override suspend fun find(song: Song): Lyrics? {
        dir.mkdirs()
        val key = key(song)
        File(dir, "$key.get").takeIf { it.isFile }?.let { return LrclibJson.record(it.readText()) }
        File(dir, "$key.search").takeIf { it.isFile }?.let { return LrclibJson.search(it.readText()) }
        val miss = File(dir, "$key.miss")
        if (miss.isFile && now() - miss.lastModified() < MISS_TTL_MS) return null

        val get = BASE.newBuilder().addPathSegment("get")
            .addQueryParameter("artist_name", song.artist)
            .addQueryParameter("track_name", song.title)
            .apply { song.durationSec?.takeIf { it in 1..3600 }?.let { addQueryParameter("duration", it.toString()) } }
            .build()
        val (code, body) = call(get)
        if (code == 200 && body != null) {
            LrclibJson.record(body)?.let { File(dir, "$key.get").writeText(body); return it }
        } else if (code != 404) throw IOException("LRCLIB HTTP $code")

        // no exact match (the station's title differs a little, or no length is known): search instead
        val search = BASE.newBuilder().addPathSegment("search")
            .addQueryParameter("track_name", song.title)
            .addQueryParameter("artist_name", song.artist)
            .build()
        val (sCode, sBody) = call(search)
        if (sCode != 200 || sBody == null) throw IOException("LRCLIB HTTP $sCode")
        val found = LrclibJson.search(sBody)
        if (found == null) miss.writeText("") else File(dir, "$key.search").writeText(sBody)
        return found
    }

    /** Free search by artist, title or words (not cached: the user types what he looks for). */
    override suspend fun search(query: String): List<LyricsHit> {
        val url = BASE.newBuilder().addPathSegment("search").addQueryParameter("q", query.trim()).build()
        val (code, body) = call(url)
        if (code != 200 || body == null) throw IOException("LRCLIB HTTP $code")
        return LrclibJson.hits(body)
    }

    private fun call(url: HttpUrl): Pair<Int, String?> =
        http.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use { it.code to it.body?.string() }

    private fun key(song: Song): String {
        val raw = "${song.artist}|${song.title}|${song.durationSec ?: ""}".lowercase()
        return MessageDigest.getInstance("SHA-1").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val BASE = "https://lrclib.net/api".toHttpUrl()
        /** LRCLIB asks clients to name themselves with a homepage */
        private const val USER_AGENT = "SantaMonicaRadio/0.1 (https://github.com/DT5GEN/LARadio)"
        private const val MISS_TTL_MS = 24 * 3_600_000L
    }
}
