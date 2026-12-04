package app.smradio.ui

/**
 * Where the recordings list scrolls when the song changes (D-126): the playing song second from the top, so the
 * one before it stays visible above and the next ones below.
 */
object ListFollow {
    fun firstVisible(playing: Int): Int = (playing - 1).coerceAtLeast(0)

    /** null when the playing song is not in the shown list (another filter): the list stays where it is */
    fun firstVisibleOrNull(playing: Int): Int? = if (playing < 0) null else firstVisible(playing)

    /** far away: scroll at once (a long slide is slow and the next song may cut it short); near: slide */
    fun jumps(from: Int, to: Int): Boolean = kotlin.math.abs(from - to) > JUMP

    private const val JUMP = 12
}
