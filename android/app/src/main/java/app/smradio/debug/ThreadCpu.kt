package app.smradio.debug

/**
 * CPU time per thread from /proc/self/task/<tid>/stat (D-129): Android closes an app that uses more than ~2 % of
 * the CPU in the background ("excessive CPU"), and the log has to say which thread it was. Plain Kotlin.
 */
object ThreadCpu {
    /** [ticks]: user + system CPU time so far, in clock ticks (usually 100 per second) */
    data class Sample(val tid: Int, val name: String, val ticks: Long)

    /** One stat line: "tid (name) state ppid … utime(14) stime(15) …"; the name may hold spaces and brackets. */
    fun parse(line: String): Sample? {
        val open = line.indexOf('(')
        val close = line.lastIndexOf(')')
        if (open <= 0 || close < open) return null
        val tid = line.substring(0, open).trim().toIntOrNull() ?: return null
        val rest = line.substring(close + 1).trim().split(' ')
        // rest[0] is field 3 (the state), so field 14 is rest[11] and field 15 is rest[12]
        val user = rest.getOrNull(11)?.toLongOrNull() ?: return null
        val system = rest.getOrNull(12)?.toLongOrNull() ?: return null
        return Sample(tid, line.substring(open + 1, close), user + system)
    }

    private fun deltas(before: List<Sample>, after: List<Sample>): List<Pair<String, Long>> {
        val prev = before.associateBy { it.tid }
        return after.map { it.name to (it.ticks - (prev[it.tid]?.ticks ?: 0)) }.filter { it.second > 0 }
    }

    /** the [n] busiest threads between two readings, busiest first; threads that did nothing are left out */
    fun top(before: List<Sample>, after: List<Sample>, n: Int = 5): List<Pair<String, Long>> =
        deltas(before, after).sortedByDescending { it.second }.take(n)

    fun total(before: List<Sample>, after: List<Sample>): Long = deltas(before, after).sumOf { it.second }

    /** more than 1 % of one core over the period: worth a line in the log (Android's limit is ~2 % over 5 min) */
    fun heavy(ticks: Long, ticksPerSecond: Long, periodMs: Long): Boolean =
        ticks.toDouble() / ticksPerSecond > periodMs / 1000.0 * HEAVY_SHARE

    private const val HEAVY_SHARE = 0.01
}
