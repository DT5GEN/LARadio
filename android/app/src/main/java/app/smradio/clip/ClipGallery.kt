package app.smradio.clip

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import app.smradio.debug.DebugLog
import java.io.File

/** A video into the gallery of the phone. Older phones than Android 10 would have to be asked for all files: there is no button on them. */
object ClipGallery {
    val possible: Boolean get() = Build.VERSION.SDK_INT >= 29

    fun save(context: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/SantaMonicaRadio")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }) ?: return false
        return try {
            requireNotNull(resolver.openOutputStream(uri)).use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            DebugLog.i("Clip", "ролик в галерее: ${file.length() / 1024} КБ")
            true
        } catch (e: Exception) {
            DebugLog.e("Clip", "в галерею не сохранилось: ${e.message}")
            resolver.delete(uri, null, null)
            false
        }
    }
}
