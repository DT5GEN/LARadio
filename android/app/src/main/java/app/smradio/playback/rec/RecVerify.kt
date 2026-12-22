package app.smradio.playback.rec

import androidx.core.net.toUri
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

internal fun FrameChain.Report.describe(): String =
    if (whole) "все кадры на месте ($frames)"
    else "без звука $lost кадров из $frames, первый на ${(firstMs ?: 0) / 1000} с, лишних байтов $junk"

/** Looks at a saved file the way a player would: real size on disk, first bytes, duration the system can read. */
object RecVerify {
    data class Result(val diskBytes: Long, val durationMs: Long, val head: String, val error: String?) {
        val ok get() = error == null && diskBytes > 0 && durationMs > 0
        fun describe() = "на диске ${diskBytes / 1024} КБ · длительность ${if (durationMs > 0) "${durationMs / 1000} с" else "не определена"} · начало $head" +
            (error?.let { " · $it" } ?: "")
    }

    fun probe(context: Context, uriString: String): Result {
        val uri = uriString.toUri()
        var size = -1L
        var head = ""
        var err: String? = null
        try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            if (pfd == null) err = "файл не открывается" else pfd.use { size = it.statSize }
            context.contentResolver.openInputStream(uri)?.use { s ->
                val h = ByteArray(8)
                val k = s.read(h)
                head = (0 until maxOf(k, 0)).joinToString(" ") { "%02X".format(h[it]) }
            }
        } catch (t: Throwable) {
            err = "${t.javaClass.simpleName}: ${t.message}"
        }
        var dur = -1L
        if (err == null) {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(context, uri)
                dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
            } catch (t: Throwable) {
                err = "система не читает файл (${t.javaClass.simpleName}: ${t.message})"
            } finally {
                try { mmr.release() } catch (_: Throwable) { }
            }
        }
        return Result(size, dur, head, err)
    }

    /** Are all frames of the file there ([FrameChain]); null when it cannot be read or is of another kind. */
    fun frames(context: Context, uriString: String, fileName: String): FrameChain.Report? = try {
        context.contentResolver.openInputStream(uriString.toUri())
            ?.use { FrameChain.check(fileName.substringAfterLast('.', "").lowercase(), it) }
            ?.takeIf { it.frames > 0 }
    } catch (t: Throwable) {
        null
    }

    /**
     * Cuts a leading half frame off a raw .aac file (what earlier versions saved when a song started mid-frame).
     * Returns the number of bytes removed, 0 when the file already starts cleanly, -1 when it could not be done.
     */
    fun repairHead(context: Context, uriString: String, ext: String): Int {
        if (ext != "aac") return 0
        val uri = uriString.toUri()
        val cr = context.contentResolver
        val tmp = File(context.cacheDir, "repair.tmp")
        return try {
            val head = ByteArray(FrameSync.GIVE_UP + 16 * 1024)
            var n = 0
            cr.openInputStream(uri)?.use { s ->
                while (n < head.size) {
                    val k = s.read(head, n, head.size - n)
                    if (k < 0) break
                    n += k
                }
            } ?: return -1
            val at = FrameSync.find(ext, head, n)
            if (at <= 0) return if (at == 0) 0 else -1
            cr.openInputStream(uri)?.use { s ->
                var left = at.toLong()
                val skipBuf = ByteArray(4096)
                while (left > 0) {
                    val k = s.read(skipBuf, 0, minOf(left, skipBuf.size.toLong()).toInt())
                    if (k < 0) break
                    left -= k
                }
                tmp.outputStream().use { o -> s.copyTo(o) }
            } ?: return -1
            cr.openOutputStream(uri, "rwt")?.use { o -> tmp.inputStream().use { it.copyTo(o) } } ?: return -1
            at
        } catch (t: Throwable) {
            -1
        } finally {
            tmp.delete()
        }
    }
}
