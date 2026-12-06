package app.smradio.playback.rec

import java.net.URI

/** An HLS playlist: either the list of qualities ([Master]) or the list of segments ([Media]). */
sealed class HlsPlaylist {
    data class Variant(val url: String, val bandwidth: Int)

    data class Master(val variants: List<Variant>) : HlsPlaylist() {
        /** the highest bandwidth: radio streams are small, the best one is cheap */
        fun best(): Variant? = variants.maxByOrNull { it.bandwidth }
    }

    data class Segment(val url: String, val sequence: Long)

    data class Media(val segments: List<Segment>, val targetDurationSec: Int, val ended: Boolean) : HlsPlaylist()

    companion object {
        /** Reads [text] loaded from [baseUrl]; null when it is not a playlist at all. */
        fun parse(text: String, baseUrl: String): HlsPlaylist? {
            val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            if (lines.firstOrNull()?.startsWith("#EXTM3U") != true) return null
            if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) return master(lines, baseUrl)
            var sequence = 0L
            var target = 6
            var ended = false
            val segments = ArrayList<Segment>()
            var inf = false
            for (l in lines) when {
                l.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> sequence = l.substringAfter(':').trim().toLongOrNull() ?: 0
                l.startsWith("#EXT-X-TARGETDURATION:") -> target = l.substringAfter(':').trim().toIntOrNull() ?: target
                l.startsWith("#EXT-X-ENDLIST") -> ended = true
                l.startsWith("#EXTINF") -> inf = true
                l.startsWith("#") -> Unit
                inf -> { segments += Segment(resolve(baseUrl, l), sequence + segments.size); inf = false }
            }
            return Media(segments, target, ended)
        }

        private val bandwidth = Regex("""(?:^|[:,])BANDWIDTH=(\d+)""")

        private fun master(lines: List<String>, baseUrl: String): Master {
            val variants = ArrayList<Variant>()
            var bw: Int? = null
            for (l in lines) when {
                l.startsWith("#EXT-X-STREAM-INF") -> bw = bandwidth.find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                l.startsWith("#") -> Unit
                else -> bw?.let { b -> variants += Variant(resolve(baseUrl, l), b); bw = null }
            }
            return Master(variants)
        }

        private fun resolve(base: String, ref: String): String = try { URI(base).resolve(ref).toString() } catch (_: Exception) { ref }
    }
}
