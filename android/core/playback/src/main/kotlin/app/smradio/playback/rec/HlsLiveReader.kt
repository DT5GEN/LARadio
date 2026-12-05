package app.smradio.playback.rec

import java.io.IOException

/**
 * Records an HLS station without the player (scheduled recording): loads the playlist again and again and takes
 * each new segment once, through [HlsSegmentDemux]. [fetch] loads one address (and throws IOException on failure).
 */
class HlsLiveReader(
    private val fetch: (url: String) -> ByteArray,
    private val sleep: (ms: Long) -> Unit = { Thread.sleep(it) },
) {
    /** Reads [url] while [keepGoing]; the station's audio goes to [audio]. Returns when the playlist ends. */
    fun run(url: String, keepGoing: () -> Boolean, audio: (HlsSegmentDemux.Format, ByteArray, Int, Int) -> Unit) {
        if (!keepGoing()) return
        var mediaUrl = url
        var playlist = load(url)
        if (playlist is HlsPlaylist.Master) {
            mediaUrl = playlist.best()?.url ?: throw IOException("HLS: no qualities in $url")
            playlist = load(mediaUrl)
        }
        var last = Long.MIN_VALUE
        while (keepGoing()) {
            val media = playlist as? HlsPlaylist.Media ?: throw IOException("HLS: not a segment list: $mediaUrl")
            val segments = media.segments
            // start a few segments behind the live edge; a restarted numbering starts over
            val newest = segments.lastOrNull()?.sequence ?: last
            if (last == Long.MIN_VALUE || newest < last - RESTART_GAP) last = newest - START_SEGMENTS
            val fresh = segments.filter { it.sequence > last }
            for (s in fresh) {
                if (!keepGoing()) return
                val demux = HlsSegmentDemux()
                val bytes = fetch(s.url)
                val write = { b: ByteArray, off: Int, n: Int -> demux.format?.let { audio(it, b, off, n) } ?: Unit }
                demux.feed(bytes, 0, bytes.size, write) {}
                last = s.sequence
            }
            if (media.ended) return
            if (fresh.isEmpty()) sleep(media.targetDurationSec * 1000L / 2)
            if (!keepGoing()) return
            playlist = load(mediaUrl)
        }
    }

    private fun load(url: String): HlsPlaylist =
        HlsPlaylist.parse(String(fetch(url), Charsets.UTF_8), url) ?: throw IOException("HLS: not a playlist: $url")

    private companion object {
        const val START_SEGMENTS = 3
        const val RESTART_GAP = 10
    }
}
