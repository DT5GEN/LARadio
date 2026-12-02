package app.smradio.lyrics

/** One line of synced lyrics: sung from [timeMs] (from the start of the song). */
data class LrcLine(val timeMs: Long, val text: String)

/**
 * Parser of the LRC format ("[01:02.50]line"): several stamps per line, fractions of a second in tenths,
 * hundredths or thousandths, the [offset:ms] tag (positive = lyrics earlier). Tags without a time are skipped.
 */
object LrcParser {
    private val STAMP = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""^\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun parse(lrc: String): List<LrcLine> {
        var offset = 0L
        val stamped = ArrayList<Pair<Long, String>>()
        for (raw in lrc.lineSequence()) {
            val line = raw.trim()
            val off = OFFSET.find(line)
            if (off != null) { offset = off.groupValues[1].toLong(); continue }
            var pos = 0
            val times = ArrayList<Long>()
            while (true) {
                val m = STAMP.find(line, pos) ?: break
                if (m.range.first != pos) break
                val (min, sec, frac) = m.destructured
                times += (min.toLong() * 60 + sec.toLong()) * 1000 + if (frac.isEmpty()) 0 else frac.padEnd(3, '0').toLong()
                pos = m.range.last + 1
            }
            if (times.isEmpty()) continue
            val text = line.substring(pos).trim()
            for (t in times) stamped += t to text
        }
        return stamped.map { (t, text) -> LrcLine((t - offset).coerceAtLeast(0), text) }.sortedBy { it.timeMs }
    }
}
