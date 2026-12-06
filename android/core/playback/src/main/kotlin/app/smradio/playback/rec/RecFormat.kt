package app.smradio.playback.rec

/** What a recording is saved as: the stream's own frames, not re-encoded (moved out of TrackRecorder). */
enum class RecFormat(val ext: String, val mime: String) {
    MP3("mp3", "audio/mpeg"),
    AAC("aac", "audio/aac"),
    OGG("ogg", "audio/ogg");

    companion object {
        /** From the stream's Content-Type; null for playlists, video and anything else that is not recorded. */
        fun ofContentType(contentType: String): RecFormat? {
            val ct = contentType.lowercase()
            return when {
                ct.contains("mpeg") || ct.contains("mp3") -> MP3
                ct.contains("aac") -> AAC
                ct.contains("ogg") -> OGG
                else -> null
            }
        }

        /** The audio inside an HLS segment ([HlsSegmentDemux]). */
        fun of(segment: HlsSegmentDemux.Format?): RecFormat? = when (segment) {
            HlsSegmentDemux.Format.AAC -> AAC
            HlsSegmentDemux.Format.MP3 -> MP3
            null -> null
        }
    }
}
