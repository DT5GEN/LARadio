package app.smradio.update

import java.io.File
import java.security.MessageDigest

/** A clock set back must not stop anything for longer than its day. */
object UpdateTime {
    private const val DAY = 24 * 3_600_000L

    private fun within(now: Long, since: Long) = since in 1..now && now - since < DAY

    /** is it time to look, [last]: when it was looked last, 0 never */
    fun due(now: Long, last: Long): Boolean = !within(now, last)

    /** "later" was pressed less than a day ago: the sign stands still */
    fun quiet(now: Long, later: Long): Boolean = within(now, later)
}

/** The app closes while it is installed: why it may not be now. */
enum class InstallHold {
    RECORDING, SHOW_SOON, ALARM_SOON;

    companion object {
        const val SOON_MS = 10 * 60_000L

        /** [show]: a recording by schedule runs; [nextShow], [nextAlarm]: when the next ones begin. */
        fun of(now: Long, recording: Boolean, show: Boolean, ringing: Boolean, nextShow: Long?, nextAlarm: Long?): InstallHold? = when {
            recording || show -> RECORDING
            ringing || soon(now, nextAlarm) -> ALARM_SOON
            soon(now, nextShow) -> SHOW_SOON
            else -> null
        }

        private fun soon(now: Long, at: Long?) = at != null && at - now < SOON_MS
    }
}

/** A download goes on from where it broke off. */
object Resume {
    /** the byte to ask from when [have] of [whole] are on the phone */
    fun from(have: Long, whole: Long): Long = if (have > whole) 0 else have

    /** The byte the answer begins with: [asked], or 0 when the server sends all of it anew; null: it is of no use. */
    fun accepted(code: Int, range: String?, asked: Long, whole: Long): Long? = when (code) {
        200 -> 0
        206 -> asked.takeIf { range == "bytes $asked-${whole - 1}/$whole" }
        else -> null
    }

    fun percent(have: Long, whole: Long): Int = if (whole <= 0) 0 else (have * 100 / whole).toInt().coerceIn(0, 100)
}

/** An app: the installed one, or the one in a file. [signers]: the fingerprints of its keys. */
data class Installed(val name: String, val versionCode: Long, val signers: Set<String>)

/** What is wrong with a downloaded file. */
enum class FileCheck {
    DAMAGED, OTHER_APP, OTHER_KEY, OLDER;

    companion object {
        /** null: it may be installed. [inside] reads what app is in it. The cheap checks go first. */
        fun of(file: UpdateFile, expected: Long, size: Long, sha256: () -> String, inside: () -> Installed?, mine: Installed): FileCheck? {
            if (size != file.size || sha256() != file.sha256) return DAMAGED
            val app = inside() ?: return DAMAGED
            return when {
                app.name != mine.name -> OTHER_APP
                app.signers.isEmpty() || app.signers != mine.signers -> OTHER_KEY
                app.versionCode <= mine.versionCode || app.versionCode != expected -> OLDER
                else -> null
            }
        }

        fun sha256(file: File): String {
            val sum = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { i ->
                val part = ByteArray(1 shl 16)
                while (true) { val n = i.read(part); if (n < 0) break; sum.update(part, 0, n) }
            }
            return sum.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * The sign of an update: an arrow goes down into a floppy disk, the disk sways three times and stands until the
 * [CYCLE_MS] are over. Every step is one drawing, between them nothing is drawn.
 */
object SignMoves {
    /** From [at] on: [arrow] is the row of the disk where the arrow begins, null: it is inside; [sway]: the disk aside, in dots. */
    data class Step(val at: Int, val arrow: Int?, val sway: Int)

    const val CYCLE_MS = 12_000
    /** the arrow over the disk */
    const val OVER = -6
    private const val DEEPEST = 3
    private const val DOWN_MS = 110
    private const val SWAY_MS = 200
    private val SWAYS = listOf(2, -2, 1, -1, 1, -1)

    val cycle: List<Step> = buildList {
        for (row in OVER..DEEPEST) add(Step(size * DOWN_MS, row, 0))
        val inside = size * DOWN_MS
        SWAYS.forEachIndexed { i, sway -> add(Step(inside + i * SWAY_MS, null, sway)) }
        add(Step(inside + SWAYS.size * SWAY_MS, null, 0))
    }

    /** nothing moves: with the arrow over it, so that it says what it is */
    val still = Step(0, OVER, 0)
}
