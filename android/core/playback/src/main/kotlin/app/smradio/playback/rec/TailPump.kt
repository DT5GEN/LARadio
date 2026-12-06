package app.smradio.playback.rec

import java.io.InputStream

/**
 * Finishing a song after the listener switched station: the old station is read on a connection of its own and
 * its audio goes on into the file until the station's next title says the song is over, the user stops it, or
 * time runs out (moved out of TrackRecorder, plain Kotlin).
 *
 * [song]: the title heard when the recording started — the first title of the new connection is usually still it.
 * [decode]: HTML entities of titles ("Rock &amp; Roll"), done by the app.
 */
class TailPump(
    private val ext: String,
    private val kind: RecPress.Kind,
    private val song: String?,
    private val stationName: String?,
    private val decode: (String) -> String = { it },
) {
    /** Copies [input] (ICY metadata every [metaint] bytes, 0: none) to [write]; returns why it stopped. */
    fun pump(input: InputStream, metaint: Int, write: (ByteArray, Int, Int) -> Unit, stopRequested: () -> Boolean, pastDeadline: () -> Boolean): String {
        val chunk = ByteArray(CHUNK)
        // the new connection does not start on a frame boundary: join at the first whole frame
        val seam = FrameGate(ext)
        val icy = IcyDemux(metaint)
        var first = true
        var lastRaw: String? = null
        var stop: String? = null
        while (true) {
            if (stopRequested()) return "остановлено пользователем"
            if (pastDeadline()) return "предел длительности"
            val n = input.read(chunk)
            if (n < 0) return "поток закончился"
            icy.feed(chunk, 0, n, { b, o, len -> seam.write(b, o, len, write) }) { meta ->
                val raw = IcyMetadata.streamTitle(meta)
                if (raw != null && raw != lastRaw) {
                    lastRaw = raw
                    val t = IcyMetadata.classify(raw, stationName)
                    if (RecPress.backgroundStops(kind, t.music, first, decode(t.text) == song)) stop = "новая метка эфира: «${t.text}»"
                    first = false
                }
                stop == null
            }
            stop?.let { return it }
        }
    }

    private companion object {
        const val CHUNK = 16 * 1024
    }
}
