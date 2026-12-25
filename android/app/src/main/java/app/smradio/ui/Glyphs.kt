package app.smradio.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

/**
 * The signs of the top line, by dots, as on the first phones: `#` is a lit dot, `h` one at half light, `o` a dim one. Drawn by the app in the
 * colour of the theme, like the signs of the player ([PlayerIcon]).
 */
internal enum class Glyph(val rows: List<String>) {
    WIFI(WIFI_ROWS),
    MOBILE(
        listOf("#####.....##", "#.#.#.....##", ".###...##.##", "..#....##.##", "..#....##.##", "..#.##.##.##", "..#.##.##.##", "..#.##.##.##", "..#.##.##.##"),
    ),
    NO_NET(crossed(WIFI_ROWS)),
    SATELLITE(listOf("#.#.....#.#", "###.###.###", "###########", "###.###.###", "#.#.###.#.#", ".....#.....", "..#..#..#..", "...#####...")),
    RADIO(
        listOf(
            "...............##", "..............##.", "..#########..##..", "..#.......#.##...", "#################", "#...#.#.#.#.#...#",
            "#.###.......###.#", "##...#.###.#...##", "##.#.#.#.#.#.#.##", "##...#.###.#...##", "#.###.......###.#", "#...............#", "#################",
        ),
    ),
    ;

    companion object {
        /** The battery with [cells] of its three cells lit. */
        fun battery(cells: Int): List<String> {
            val inside = "#." + (1..3).joinToString(".") { if (it <= cells) "###" else "ooo" } + ".#"
            val edge = "#".repeat(inside.length)
            val gap = "#" + ".".repeat(inside.length - 2) + "#"
            return listOf("$edge.", "$gap.", "$inside.", "$inside#", "$inside#", "$inside#", "$inside.", "$gap.", "$edge.")
        }
    }
}

private val WIFI_ROWS get() = listOf(
    "...#######...", ".##.......##.", "#...#####...#", "..##.....##..", ".....###.....", "....#...#....", "......#......", ".....###.....", "......#......",
)

/** struck out from corner to corner: the sign itself is at half light, the stroke at full */
private fun crossed(rows: List<String>): List<String> = rows.mapIndexed { y, row ->
    val at = (row.length + rows.size) / 2 - 1 - y
    row.mapIndexed { x, c -> if (x == at) '#' else if (c == '#') 'h' else c }.joinToString("")
}

/** [rows] of dots about [height] high: the dots are whole pixels, so the lines are even. [rows] is read while drawing. */
@Composable
internal fun Dots(rows: () -> List<String>, height: Dp, color: Color, modifier: Modifier = Modifier) {
    // not read here: on the charger only the drawing changes
    val first = Snapshot.withoutReadObservation { rows() }
    val d = LocalDensity.current
    val dot = with(d) { (height.toPx() / first.size).roundToInt().coerceAtLeast(1) }
    val size = with(d) { Modifier.size((dot * first[0].length).toDp(), (dot * first.size).toDp()) }
    Spacer(modifier.then(size).drawBehind { dots(rows(), dot.toFloat(), color) })
}

/** The sign with its [name] for reading aloud. */
@Composable
internal fun GlyphIcon(glyph: Glyph, height: Dp, color: Color, name: String?, modifier: Modifier = Modifier) =
    Dots({ glyph.rows }, height, color, if (name == null) modifier else modifier.semantics { contentDescription = name })

private fun DrawScope.dots(rows: List<String>, dot: Float, color: Color) {
    val half = color.copy(alpha = 0.5f)
    val dim = color.copy(alpha = 0.25f)
    for ((y, row) in rows.withIndex()) {
        var x = 0
        while (x < row.length) {
            val c = row[x]
            var end = x + 1
            while (end < row.length && row[end] == c) end++
            // a run of dots is one piece: no seams between them
            if (c != '.') drawRect(if (c == '#') color else if (c == 'h') half else dim, Offset(x * dot, y * dot), Size((end - x) * dot, dot))
            x = end
        }
    }
}
