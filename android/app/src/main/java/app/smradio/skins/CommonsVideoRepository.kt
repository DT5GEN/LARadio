package app.smradio.skins

import android.content.Context
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * The list of [LaVideos] with addresses, authors and licenses from Wikimedia Commons (D-176), asked for once a week and
 * only when a photo of such a place is opened. The videos themselves are read by [VideoPlayers].
 */
class CommonsVideoRepository(
    context: Context,
    private val http: OkHttpClient,
    private val unmetered: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) : HeaderVideoSource {
    private val file = File(context.applicationContext.filesDir, "skins/videos.json")

    override fun allowed(): Boolean = unmetered()

    override fun saved(): List<HeaderVideo> =
        (if (file.isFile) CommonsVideos.parse(file.readText(), LaVideos.clips) else null).orEmpty()

    override suspend fun known(): List<HeaderVideo> {
        val saved = saved()
        if (saved.isNotEmpty() && clock() - file.lastModified() in 0 until WEEK_MS) return saved
        return try {
            ask()
        } catch (e: IOException) {
            if (saved.isEmpty()) throw e
            DebugLog.w("Skin", "список видео не обновился: ${e.message}")
            saved
        }
    }

    private fun ask(): List<HeaderVideo> {
        val request = Request.Builder().url(CommonsVideos.requestUrl(LaVideos.clips)).header("User-Agent", CommonsPhotoRepository.USER_AGENT).build()
        val json = http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body?.string() ?: throw IOException("empty response")
        }
        val videos = CommonsVideos.parse(json, LaVideos.clips) ?: throw IOException("not an answer of Commons")
        file.parentFile?.mkdirs()
        file.writeTextAtomically(json)
        file.setLastModified(clock())
        DebugLog.i("Skin", "видео с Wikimedia Commons: найдено ${videos.size} из ${LaVideos.clips.size}")
        return videos
    }

    private companion object {
        const val WEEK_MS = 7 * 24 * 3_600_000L
    }
}
