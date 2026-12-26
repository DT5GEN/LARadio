package app.smradio.skins

import android.content.Context
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Header photos from Wikimedia Commons (D-151): first the ones chosen by eye, then a few hundred found by the
 * categories of [LaPlaces] (D-168), each place asked once a week. The list with authors and licenses is kept in a file;
 * a picture is downloaded only when it is about to be shown. Small copies are files, the big ones stay in the cache
 * (D-167: the system clears a cache while the app lives).
 */
class CommonsPhotoRepository(
    context: Context,
    private val http: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
) : HeaderPhotoSource {
    private val folder = File(context.applicationContext.filesDir, "skins").apply { mkdirs() }
    private val poolFile = File(folder, "pool.json")
    // kept out of the automatic backup (res/xml/backup_rules.xml)
    private val small = PhotoFolder(File(context.applicationContext.filesDir, "skins/small"), SMALL_MAX_BYTES, clock)
    private val large = PhotoFolder(File(context.applicationContext.cacheDir, "skins"), clock = clock)

    private val keys = listOf(PICKS) + LaPlaces.all.map { it.key }
    private val asking = Mutex()
    private var pool: PhotoPool? = null

    override suspend fun known(): List<HeaderPhoto> = asking.withLock {
        val saved = saved()
        (if (saved.photos.isEmpty()) ask(listOf(PICKS), saved, emptySet()) else saved).photos
    }

    override suspend fun refill(liked: Set<String>): List<HeaderPhoto> = asking.withLock {
        val saved = saved()
        ask(saved.due(keys, clock(), PLACES_AT_ONCE), saved, liked).photos
    }

    private fun saved(): PhotoPool = pool ?: run {
        // the list of fifteen photos of the versions before D-168
        File(folder, "photos.json").delete()
        (if (poolFile.isFile) PhotoPool.decode(poolFile.readText()).only(keys).named(::captionOf) else PhotoPool()).also { pool = it }
    }

    private fun captionOf(key: String, title: String): String? =
        if (key == PICKS) LaPhotos.picks.firstOrNull { it.fileTitle == title }?.caption else LaPlaces.all.firstOrNull { it.key == key }?.caption

    /** Asks for the places [due] one by one; a refusal or no network ends it, the rest are asked next time. */
    private fun ask(due: List<String>, saved: PhotoPool, liked: Set<String>): PhotoPool {
        var now = saved
        var answered = 0
        for (key in due) {
            val fresh = try {
                photosOf(key) ?: throw IOException("not an answer of Commons")
            } catch (e: IOException) {
                DebugLog.w("Skin", "список фото «$key» не загрузился: ${e.message}")
                break
            }
            now = now.with(key, clock(), fresh, liked)
            answered++
        }
        if (answered > 0) {
            pool = now
            poolFile.writeTextAtomically(now.encode())
            DebugLog.i("Skin", "фото с Wikimedia Commons: всего ${now.photos.size}, мест ${now.places.size} из ${keys.size}")
        }
        return now
    }

    private fun photosOf(key: String): List<HeaderPhoto>? {
        val place = LaPlaces.all.firstOrNull { it.key == key }
        val url = if (place == null) CommonsPhotos.requestUrl(LaPhotos.picks, WIDTH_PX) else CommonsSearch.requestUrl(place, WIDTH_PX)
        val json = String(get(url), Charsets.UTF_8)
        return if (place == null) CommonsPhotos.parse(json, LaPhotos.picks) else CommonsSearch.parse(json, place)
    }

    /** A big copy for the full-screen view (D-155), downloaded the first time it is opened. */
    override suspend fun large(photo: HeaderPhoto): String? =
        download(CommonsPhotos.sizedUrl(photo.imageUrl, LARGE_PX), large, "large", photo.caption)?.path

    override fun isHere(photo: LoadedPhoto): Boolean = File(photo.path).isFile

    override suspend fun onPhone(photos: List<HeaderPhoto>): List<LoadedPhoto> =
        photos.mapNotNull { p -> small.peek(fileName(p.imageUrl, "photo"))?.let { LoadedPhoto(p, it.path) } }

    /** The small copy on the phone, downloaded the first time. */
    override suspend fun small(photo: HeaderPhoto): LoadedPhoto? =
        download(photo.imageUrl, small, "photo", photo.caption)?.let { LoadedPhoto(photo, it.path) }

    /** The copy of [url] in [folder], downloaded the first time. */
    private fun download(url: String, folder: PhotoFolder, prefix: String, caption: String): File? {
        val name = fileName(url, prefix)
        folder.get(name)?.let { return it }
        return try {
            folder.put(name, get(url, type = "image"))
        } catch (e: IOException) {
            DebugLog.w("Skin", "фото «$caption» не загрузилось: ${e.message}")
            null
        }
    }

    private fun fileName(url: String, prefix: String) = prefix + "-" + Integer.toHexString(url.hashCode()) + ".jpg"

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

    companion object {
        /** Commons answers about ten requests in a row, then refuses for half a minute */
        const val PLACES_AT_ONCE = 6
        /** the place of [LaPhotos.picks] in the list */
        private const val PICKS = "picks"
        private const val WIDTH_PX = 400
        private const val LARGE_PX = 1280
        /** a small copy is 30-60 KB: room for a few hundred */
        private const val SMALL_MAX_BYTES = 16 * 1024 * 1024L
        internal const val USER_AGENT = "SantaMonicaRadio/0.1 (https://github.com/DT5GEN/LARadio)"
    }
}
