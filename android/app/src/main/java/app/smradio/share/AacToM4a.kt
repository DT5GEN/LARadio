package app.smradio.share

import androidx.core.net.toUri
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import app.smradio.playback.rec.Recording
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * A saved .aac song (raw ADTS, as the station sends it) repacked into an .m4a for sending: the same AAC audio in
 * an MP4 container, which Telegram plays in its own player (a bare .aac it shows as a document). No re-encoding:
 * the audio frames are copied, so it takes about a second per song and loses nothing. Title and artist are
 * written inside the file ([Mp4Tags]).
 */
object AacToM4a {
    fun needed(rec: Recording): Boolean = rec.fileName.endsWith(".aac", ignoreCase = true)

    /** The repacked file in [dir] (made once per recording and reused). */
    fun convert(context: Context, rec: Recording, dir: File): File {
        val folder = File(dir, rec.id).apply { mkdirs() }
        val out = File(folder, nameOf(rec, ".m4a"))
        if (out.isFile && out.length() > 0) return out
        val tmp = File(folder, "repack.tmp")
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, rec.uri.toUri(), null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("no audio track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val muxer = MediaMuxer(tmp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val outTrack = muxer.addTrack(format)
                muxer.start()
                val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 64 * 1024
                val buffer = ByteBuffer.allocate(size.coerceAtLeast(8 * 1024))
                val info = MediaCodec.BufferInfo()
                while (true) {
                    val n = extractor.readSampleData(buffer, 0)
                    if (n < 0) break
                    info.set(0, n, extractor.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    muxer.writeSampleData(outTrack, buffer, info)
                    extractor.advance()
                }
                muxer.stop()
            } finally {
                muxer.release()
            }
        } finally {
            extractor.release()
        }
        out.writeBytes(Mp4Tags.write(tmp.readBytes(), rec.title, rec.artist))
        tmp.delete()
        return out
    }

    /** Deletes repacked files older than a day. */
    fun cleanup(dir: File, now: Long = System.currentTimeMillis()) {
        dir.listFiles()?.forEach { if (now - it.lastModified() > 24 * 3_600_000L) it.deleteRecursively() }
    }

    /** "Artist - Title" and [ending], as another app will see it. */
    fun nameOf(rec: Recording, ending: String): String {
        val name = listOfNotNull(rec.artist?.takeIf { it.isNotBlank() }, rec.title).joinToString(" - ")
        return name.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim().take(100).ifEmpty { "song" } + ending
    }
}
