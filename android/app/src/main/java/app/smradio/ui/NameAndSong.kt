package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** How a line is shared by the name of the station and the song, in pixels. */
internal object LineShare {
    /** the most the name takes when neither of the two fits */
    private const val NAME_MOST = 0.4f

    /** The room of the name: as much as it needs, and never so much that the song is cut while the name has more than its share. The song has all the rest. */
    fun name(room: Int, name: Int, song: Int): Int = minOf(name, maxOf((room * NAME_MOST).roundToInt(), room - song)).coerceIn(0, room.coerceAtLeast(0))
}

/** The [name] of the station, the [tags] right after it and the [song] in all the room that is left ([LineShare]). */
@Composable
internal fun NameAndSong(modifier: Modifier, name: @Composable () -> Unit, tags: @Composable () -> Unit = {}, song: @Composable () -> Unit) =
    Layout(contents = listOf(name, tags, song), modifier) { (names, signs, songs), limits ->
        val free = Constraints(maxWidth = limits.maxWidth, maxHeight = limits.maxHeight)
        val between = signs.map { it.measure(free) }
        val room = (limits.maxWidth - between.sumOf { it.width }).coerceAtLeast(0)
        val wide = LineShare.name(room, names.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0, songs.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0)
        val first = names.map { it.measure(free.copy(minWidth = wide, maxWidth = wide)) }
        val last = songs.map { it.measure(free.copy(minWidth = room - wide, maxWidth = room - wide)) }
        val row = first + between + last
        val high = maxOf(limits.minHeight, row.maxOfOrNull { it.height } ?: 0)
        layout(limits.maxWidth, high) {
            var x = 0
            for (p in row) { p.placeRelative(x, Alignment.CenterVertically.align(p.height, high)); x += p.width }
        }
    }
