package app.smradio.playback

/**
 * What the player's cover shows (D-143): the frequency in segment digits and its band, or "LIVE" with "WEB" for an
 * internet station and the word of a recording for a saved song, plus a still of the equaliser bars that looks the same for a station every time.
 */
data class ArtworkText(val digits: String?, val band: String, /** instead of the [digits] when there are none */ val word: String = LIVE) {
    companion object {
        const val LIVE = "LIVE"

        /** A saved recording: [word] beside the frequency of its station, or alone when that is not known. */
        fun ofRecording(frequency: String?, word: String): ArtworkText {
            val digits = of(frequency).digits
            return ArtworkText(digits, if (digits == null) "" else word, word)
        }

        private val NUMBER = Regex("""(\d{2,4}(?:[.,]\d)?)""")

        fun of(frequency: String?): ArtworkText {
            val f = frequency?.trim().orEmpty()
            val n = NUMBER.find(f)?.value?.replace(',', '.') ?: return ArtworkText(null, "WEB")
            val band = when {
                f.contains("AM", ignoreCase = true) -> "AM"
                f.contains("FM", ignoreCase = true) -> "FM"
                (n.toDoubleOrNull() ?: 0.0) >= 200 -> "AM"
                else -> "FM"
            }
            return ArtworkText(n, band)
        }

        /** Levels of [count] bars of [segments] each: a hump in the low end like music, varied by the station id. */
        fun bars(id: String, count: Int, segments: Int): List<Int> {
            var h = id.fold(17) { acc, c -> acc * 31 + c.code }
            return List(count) { i ->
                h = h * 1103515245 + 12345
                val wobble = ((h ushr 16) and 0x7fff) % 4 - 2
                val shape = segments * (0.8 - kotlin.math.abs(i - count * 0.3) / (count * 0.85))
                (shape.toInt() + wobble).coerceIn(1, segments - 1)
            }
        }
    }
}
