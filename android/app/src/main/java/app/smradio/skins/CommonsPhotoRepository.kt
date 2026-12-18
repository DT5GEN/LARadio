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
 * in files together with the small copies, the big ones stay in the cache (D-167: the system clears a cache while the
 * app lives). Without the network the photos already on the phone are shown.
 */
class CommonsPhotoRepository(
    context: Context,
    private val http: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
) : HeaderPhotoSource {
    private val listFile = File(File(context.applicationContext.filesDir, "skins").apply { mkdirs() }, "photos.json")
    // kept out of the automatic backup (res/xml/backup_rules.xml)
    private val small = PhotoFolder(File(context.applicationContext.filesDir, "skins/small"), SMALL_MAX_BYTES, clock)
    private val large = PhotoFolder(File(context.applicationContext.cacheDir, "skins"), clock = clock)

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

    /** A big copy for the full-screen view (D-155), downloaded the first time it is opened. */
    override suspend fun large(photo: HeaderPhoto): String? =
        download(CommonsPhotos.sizedUrl(photo.imageUrl, LARGE_PX), large, "large", photo.caption)?.path

    override fun isHere(photo: LoadedPhoto): Boolean = File(photo.path).isFile

    /** The small copy on the phone, downloaded the first time. */
    private fun image(p: HeaderPhoto): File? = download(p.imageUrl, small, "photo", p.caption)

    /** The copy of [url] in [folder], downloaded the first time. */
    private fun download(url: String, folder: PhotoFolder, prefix: String, caption: String): File? {
        val name = prefix + "-" + Integer.toHexString(url.hashCode()) + ".jpg"
        folder.get(name)?.let { return it }
        return try {
            folder.put(name, get(url, type = "image"))
        } catch (e: IOException) {
            DebugLog.w("Skin", "фото «$caption» не загрузилось: ${e.message}")
            null
        }
    }

    /** The answer of [url]; with [type] only of that kind: a Wi-Fi sign-in page must not be kept as a photo. */
    private fun get(url: String, type: String? = null): ByteArray {
        // Wikimedia asks every app to name itself and say where to reach its authors
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body ?: throw IOException("empty response")
            if (type != null && body.contentType()?.type != type) throw IOException("not $type: ${body.contentType()}")
            return body.bytes()
        }
    }

    private companion object {
        const val WIDTH_PX = 400
        const val LARGE_PX = 1280
        /** a small copy is 30-60 KB: room for a few hundred */
        const val SMALL_MAX_BYTES = 16 * 1024 * 1024L
        const val LIST_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
        const val USER_AGENT = "SantaMonicaRadio/0.1 (https://github.com/DT5GEN/LARadio)"
    }
}
