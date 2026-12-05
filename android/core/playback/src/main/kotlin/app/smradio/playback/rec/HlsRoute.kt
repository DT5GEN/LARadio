package app.smradio.playback.rec

/** What a connection the player opens carries: an HLS playlist, an HLS segment or an ordinary live stream. */
object HlsRoute {
    enum class Kind {
        /** the list of segments: nothing to record */
        MANIFEST,
        /** a few seconds of the station's audio ([HlsSegmentDemux]) */
        SEGMENT,
        /** Icecast / Shoutcast: audio with ICY titles */
        STREAM,
    }

    /** [hls]: the station's playlist has been seen; [icy]: the response has icy-* headers. */
    fun of(contentType: String, url: String, hls: Boolean, icy: Boolean): Kind {
        val ct = contentType.lowercase()
        val path = url.substringBefore('?').lowercase()
        return when {
            ct.contains("mpegurl") || path.endsWith(".m3u8") -> Kind.MANIFEST
            hls && !icy -> Kind.SEGMENT
            else -> Kind.STREAM
        }
    }
}

/** The last [capacity] segment addresses: a segment the player loads again (retry, quality switch) is taken once. */
class SeenSegments(private val capacity: Int) {
    private val recent = ArrayDeque<String>()

    /** true when [url] is new */
    fun add(url: String): Boolean {
        if (url in recent) return false
        recent.addLast(url)
        while (recent.size > capacity) recent.removeFirst()
        return true
    }

    fun clear() = recent.clear()
}
