package app.smradio.playback.rec

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/** Creates the output file in Music/SantaMonicaRadio (MediaStore on Android 10+). Shared by song and scheduled recordings. */
object RecSink {
    /** (stream, close(keep) -> (file name, uri) or null) */
    fun open(
        context: Context,
        base: String,
        tagTitle: String,
        artist: String?,
        album: String?,
        ext: String,
        mime: String,
        withId3: Boolean,
    ): Pair<OutputStream, (Boolean) -> Pair<String, String>?>? {
        val fileName = "$base.$ext"
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/SantaMonicaRadio")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                    put(MediaStore.Audio.Media.TITLE, tagTitle)
                    if (artist != null) put(MediaStore.Audio.Media.ARTIST, artist)
                    if (album != null) put(MediaStore.Audio.Media.ALBUM, album)
                }
                val uri: Uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                val raw = resolver.openOutputStream(uri) ?: return null
                val out = BufferedOutputStream(raw, 64 * 1024)
                if (withId3) out.write(id3(tagTitle, artist, album))
                Pair<OutputStream, (Boolean) -> Pair<String, String>?>(out) { keep ->
                    try { out.close() } catch (_: Exception) { }
                    if (keep) {
                        resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                        Pair(fileName, uri.toString())
                    } else {
                        resolver.delete(uri, null, null)
                        null
                    }
                }
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "SantaMonicaRadio").apply { mkdirs() }
                var file = File(dir, fileName)
                var n = 2
                while (file.exists()) file = File(dir, "$base ($n).$ext").also { n++ }
                val out = BufferedOutputStream(FileOutputStream(file), 64 * 1024)
                if (withId3) out.write(id3(tagTitle, artist, album))
                Pair<OutputStream, (Boolean) -> Pair<String, String>?>(out) { keep ->
                    try { out.close() } catch (_: Exception) { }
                    if (keep) Pair(file.name, Uri.fromFile(file).toString()) else { file.delete(); null }
                }
            }
        } catch (t: Throwable) {
            Log.w("RecSink", "open failed", t)
            null
        }
    }

    fun sanitize(s: String) =
        s.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().take(100).ifEmpty { "radio" }

    /** Minimal ID3v2.3 tag (UTF-16 text frames) so players show title / artist / station. */
    private fun id3(title: String, artist: String?, album: String?): ByteArray {
        fun frame(id: String, text: String): ByteArray {
            val t = text.toByteArray(Charsets.UTF_16LE)
            val payloadSize = 3 + t.size
            val o = ByteArrayOutputStream()
            o.write(id.toByteArray(Charsets.US_ASCII))
            o.write(byteArrayOf((payloadSize ushr 24).toByte(), (payloadSize ushr 16).toByte(), (payloadSize ushr 8).toByte(), payloadSize.toByte()))
            o.write(byteArrayOf(0, 0))
            o.write(byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()))
            o.write(t)
            return o.toByteArray()
        }
        val frames = ByteArrayOutputStream().apply {
            write(frame("TIT2", title))
            if (artist != null) write(frame("TPE1", artist))
            if (album != null) write(frame("TALB", album))
        }.toByteArray()
        val size = frames.size
        val tag = ByteArrayOutputStream()
        tag.write("ID3".toByteArray(Charsets.US_ASCII))
        tag.write(byteArrayOf(3, 0, 0))
        tag.write(byteArrayOf(((size shr 21) and 0x7F).toByte(), ((size shr 14) and 0x7F).toByte(), ((size shr 7) and 0x7F).toByte(), (size and 0x7F).toByte()))
        tag.write(frames)
        return tag.toByteArray()
    }
}
