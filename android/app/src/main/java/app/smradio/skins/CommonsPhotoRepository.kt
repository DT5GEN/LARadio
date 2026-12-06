package app.smradio.skins

import android.content.Context
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Header photos from Wikimedia Commons (D-151): the list with authors and licenses is asked for once a week and kept
 * in files, the small copies stay in the cache. Without the network the photos already on the phone are shown.
 */
class CommonsPhotoRepository(
    context: Context,
    private val http: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
) : HeaderPhotoSource {
    private val listFile = File(File(context.applicationContext.filesDir, "skins").apply { mkdirs() }, "photos.json")
    private val imageDir = File(context.applicationContext.cacheDir, "skins").apply { mkdirs() }

    override suspend fun load(): List<LoadedPhoto> = list().mapNotNull { p -> image(p)?.let { LoadedPhoto(p, it.path) } }

    private fun list(): List<HeaderPhoto> {
        val cached = if (listFile.isFile) HeaderPhotoCodec.decode(listFile.readText()) else emptyList()
        if (cached.isNotEmpty() && clock() - listFile.lastModified() < LIST_MAX_AGE_MS) return cached
        return try {
            val json = String(get(CommonsPhotos.requestUrl(LaPhotos.picks, WIDTH_PX)), Charsets.UTF_8)
            val photos = CommonsPhotos.parse(json, LaPhotos.picks)
            DebugLog.i("Skin", "фото с Wikimedia Commons: ${photos.size} из ${LaPhotos.picks.size} (свободные лицензии)")
            if (photos.isNotEmpty()) listFile.writeTextAtomically(HeaderPhotoCodec.encode(photos))
            photos.ifEmpty { cached }
        } catch (e: IOException) {
            DebugLog.w("Skin", "список фото не загрузился: ${e.message}")
            cached
        }
    }

    /** The small copy on the phone, downloaded the first time. */
    /** A big copy for the full-screen view (D-155), downloaded the first time it is opened. */
    override suspend fun large(photo: HeaderPhoto): String? = download(CommonsPhotos.sizedUrl(photo.imageUrl, LARGE_PX), "large", photo.caption)?.path

    private fun image(p: HeaderPhoto): File? = download(p.imageUrl, "photo", p.caption)

    /** The file of [url] in the cache, downloaded the first time. */
    private fun download(url: String, prefix: String, caption: String): File? {
        val file = File(imageDir, prefix + "-" + Integer.toHexString(url.hashCode()) + ".jpg")
        if (file.isFile && file.length() > 0) return file
        return try {
            val tmp = File(imageDir, file.name + ".tmp")
            tmp.writeBytes(get(url))
            if (!tmp.renameTo(file)) { file.writeBytes(tmp.readBytes()); tmp.delete() }
            file
        } catch (e: IOException) {
            DebugLog.w("Skin", "фото «$caption» не загрузилось: ${e.message}")
            null
        }
    }

    private fun get(url: String): ByteArray {
        // Wikimedia asks every app to name itself and say where to reach its authors
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body?.bytes() ?: throw IOException("empty response")
        }
    }

    private companion object {
        const val WIDTH_PX = 400
        const val LARGE_PX = 1280
        const val LIST_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
        const val USER_AGENT = "SantaMonicaRadio/0.1 (https://github.com/DT5GEN/LARadio)"
    }
}
