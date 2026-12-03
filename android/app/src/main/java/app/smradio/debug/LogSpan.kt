package app.smradio.debug

/**
 * What a log export covers: the time of its first and last line and how many lines there are (the log has no dates
 * in its lines, only times). Plain Kotlin.
 */
class LogSpan(val from: String, val to: String, val lines: Int) {
    companion object {
        private val TIME = Regex("^(\\d\\d:\\d\\d:\\d\\d)")

        fun of(lines: List<String>): LogSpan? {
            val times = lines.mapNotNull { TIME.find(it)?.groupValues?.get(1) }
            if (times.isEmpty()) return null
            return LogSpan(times.first(), times.last(), lines.size)
        }
    }
}
