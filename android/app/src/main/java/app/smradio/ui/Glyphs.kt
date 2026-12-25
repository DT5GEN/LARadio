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
    /** its dots are half as big as those of the others: [DotsHigh] draws it exactly as high as they are */
    SATELLITE(
        listOf(
            ".#####.............", "#####.#............", "####.###...........", ".##.####...........", "..######...........", "...########........", "....#..#####.......",
            ".......######......", "......######.......", ".......#####..#....", "...#....########...", "#..#.......######..", "##.##......####.##.", ".#..###....###.####",
            ".##.........#.#####", "..##.........#####.", "...####.......###..",
        ),
    ),
    LENS(
        listOf(
            "..####.....", ".#....#....", "#......#...", "#......#...", "#......#...", "#......#...", ".#....#....", "..#####....", ".......##..", "........##.", ".........##",
        ),
    ),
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
    val n = Snapshot.withoutReadObservation { rows().size }
    DotsHigh(rows, with(LocalDensity.current) { (height.toPx() / n).roundToInt().coerceAtLeast(1) } * n, color, modifier)
}

/** [rows] of dots exactly [high] pixels high; every dot begins where the one before it ends. */
@Composable
internal fun DotsHigh(rows: () -> List<String>, high: Int, color: Color, modifier: Modifier = Modifier) {
    // not read here: on the charger only the drawing changes
    val first = Snapshot.withoutReadObservation { rows() }
    val size = with(LocalDensity.current) { Modifier.size(edge(first[0].length, first.size, high).toDp(), high.toDp()) }
    Spacer(modifier.then(size).drawBehind { dots(rows(), high, color) })
}

/** Where the dot [i] begins when [rows] of them are [high] pixels. */
private fun edge(i: Int, rows: Int, high: Int): Int = (i * high / rows.toFloat()).roundToInt()

/** The sign with its [name] for reading aloud. */
@Composable
internal fun GlyphIcon(glyph: Glyph, height: Dp, color: Color, name: String?, modifier: Modifier = Modifier) =
    Dots({ glyph.rows }, height, color, if (name == null) modifier else modifier.semantics { contentDescription = name })

private fun DrawScope.dots(rows: List<String>, high: Int, color: Color) {
    fun at(i: Int) = edge(i, rows.size, high).toFloat()
    val half = color.copy(alpha = 0.5f)
    val dim = color.copy(alpha = 0.25f)
    for ((y, row) in rows.withIndex()) {
        var x = 0
        while (x < row.length) {
            val c = row[x]
            var end = x + 1
            while (end < row.length && row[end] == c) end++
            // a run of dots is one piece: no seams between them
            if (c != '.') drawRect(if (c == '#') color else if (c == 'h') half else dim, Offset(at(x), at(y)), Size(at(end) - at(x), at(y + 1) - at(y)))
            x = end
        }
    }
}

/** The digits of the line of the clock by dots, nine rows high like its signs. */
internal object DotDigits {
    val PERCENT = listOf("##...#", "##...#", "....#.", "....#.", "...#..", "..#...", "..#...", ".#..##", ".#..##")
    private val COLON = listOf(".", ".", "#", ".", ".", ".", "#", ".", ".")
    private val DIGITS = listOf(
        ".###. #...# #...# #...# #...# #...# #...# #...# .###.", "..#.. .##.. ..#.. ..#.. ..#.. ..#.. ..#.. ..#.. .###.",
        ".###. #...# ....# ....# ...#. ..#.. .#... #.... #####", ".###. #...# ....# ....# ..##. ....# ....# #...# .###.",
        "...#. ..##. .#.#. #..#. #..#. ##### ...#. ...#. ...#.", "##### #.... #.... ####. ....# ....# ....# #...# .###.",
        ".###. #...# #.... #.... ####. #...# #...# #...# .###.", "##### ....# ....# ...#. ...#. ..#.. ..#.. .#... .#...",
        ".###. #...# #...# #...# .###. #...# #...# #...# .###.", ".###. #...# #...# #...# .#### ....# ....# #...# .###.",
    ).map { it.split(' ') }

    /** [text] of digits (of any script), a colon and a percent sign; a dot of room between them. */
    fun rows(text: String): List<String> {
        val signs = text.mapNotNull { c -> if (c == ':') COLON else if (c == '%') PERCENT else c.digitToIntOrNull()?.let { DIGITS[it] } }
        return List(PERCENT.size) { y -> signs.joinToString(".") { it[y] } }
    }
}
