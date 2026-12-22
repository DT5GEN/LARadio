package app.smradio.lyrics

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Lyrics from LRCLIB (open database, no key). Lyrics are copyrighted, so they are never bundled: they are
 * requested for the song that plays and kept only on this phone, the newest [keep] of them. A song that is not in
 * the database is asked again after a day (the database fills itself in the background). The radio does not know the
 * length of a song and a recording does: a text found for one serves the other too.
 */
class LrclibLyrics(
    private val http: OkHttpClient,
    private val dir: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val keep: Int = KEEP,
) : LyricsRepository, LyricsSearch {
    override suspend fun find(song: Song): Lyrics? {
        dir.mkdirs()
        known(song)?.let { return it }
        val anyLength = anyLength(song)
        return try {
            ask(song, key(song))
        } catch (e: IOException) {
            anyLength ?: throw e
        } ?: anyLength
    }

    override suspend fun known(song: Song): Lyrics? =
        cached(key(song), song.durationSec)
            ?: anyLength(song)?.takeIf { l -> l.durationSec?.let { abs(it - song.durationSec!!) <= SAME_LENGTH_SEC } == true }

    /** Found when the song was on the radio, its length unknown. */
    private fun anyLength(song: Song): Lyrics? =
        if (song.durationSec == null) null else cached(key(song.copy(durationSec = null)), song.durationSec)

    private fun cached(key: String, durationSec: Int?): Lyrics? =
        File(dir, "$key.get").takeIf { it.isFile }?.let { LrclibJson.record(it.readText()) }
            ?: File(dir, "$key.search").takeIf { it.isFile }?.let { LrclibJson.search(it.readText(), durationSec) }

    private fun store(song: Song, key: String, kind: String, body: String) {
        File(dir, "$key.$kind").writeText(body)
        val any = key(song.copy(durationSec = null))
        if (any != key && !File(dir, "$any.get").isFile && !File(dir, "$any.search").isFile) File(dir, "$any.$kind").writeText(body)
        val files = dir.listFiles().orEmpty()
        if (files.size > keep) files.sortedBy { it.lastModified() }.take(files.size - keep * 9 / 10).forEach { it.delete() }
    }

    private fun ask(song: Song, key: String): Lyrics? {
        val miss = File(dir, "$key.miss")
        if (miss.isFile && now() - miss.lastModified() < MISS_TTL_MS) return null

        val get = BASE.newBuilder().addPathSegment("get")
            .addQueryParameter("artist_name", song.artist)
            .addQueryParameter("track_name", song.title)
            .apply { song.durationSec?.takeIf { it in 1..3600 }?.let { addQueryParameter("duration", it.toString()) } }
            .build()
        val (code, body) = call(get)
        if (code == 200 && body != null) {
            LrclibJson.record(body)?.let { store(song, key, "get", body); return it }
        } else if (code != 404) throw IOException("LRCLIB HTTP $code")

        // no exact match (the station's title differs a little, or no length is known): search instead
        val search = BASE.newBuilder().addPathSegment("search")
            .addQueryParameter("track_name", song.title)
            .addQueryParameter("artist_name", song.artist)
            .build()
        val (sCode, sBody) = call(search)
        if (sCode != 200 || sBody == null) throw IOException("LRCLIB HTTP $sCode")
        val found = LrclibJson.search(sBody, song.durationSec)
        if (found == null) miss.writeText("") else store(song, key, "search", sBody)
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
        private const val SAME_LENGTH_SEC = 3
        /** files of a few kilobytes: some megabytes in all */
        private const val KEEP = 2_000
    }
}
