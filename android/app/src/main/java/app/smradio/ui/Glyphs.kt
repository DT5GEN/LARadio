package app.smradio.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
    /** the same with bigger dots, for a line so low that the ones of [SATELLITE] would run together */
    SATELLITE_LOW(
        listOf("###........", "###........", "###........", "...#.......", "....###....", "....###....", "....###....", "#......#...", "#..#....###", ".#......###", "..##....###"),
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
        /** The satellite in a line [high] pixels high: a dot of the fine one must have a pixel and a half. */
        fun satellite(high: Int): Glyph = if (high * 2 >= SATELLITE.rows.size * 3) SATELLITE else SATELLITE_LOW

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

/** [rows] of dots exactly [high] pixels high; every dot begins where the one before it ends. The last [tail] columns stand outside the even part. */
@Composable
internal fun DotsHigh(rows: () -> List<String>, high: Int, color: Color, modifier: Modifier = Modifier, tail: Int = 0) {
    // not read here: on the charger only the drawing changes
    val first = Snapshot.withoutReadObservation { rows() }
    val across = remember(first[0].length, first.size, high, tail) { DotGrid.edges(first[0].length - tail, first.size, high, tail) }
    val down = remember(first.size, high) { DotGrid.edges(first.size, first.size, high) }
    val size = with(LocalDensity.current) { Modifier.size(across.last().toDp(), high.toDp()) }
    Spacer(modifier.then(size).drawBehind { dots(rows(), across, down, color) })
}

/** Where the dots begin when a whole number of pixels does not come out for each of them. */
internal object DotGrid {
    /** [n] dots and the end of the last one, when [rows] of them are [high] pixels: 3 and 4 pixels in turn, the same from both sides; then [tail] more dots. */
    fun edges(n: Int, rows: Int, high: Int, tail: Int = 0): IntArray {
        val dot = high / rows.toFloat()
        // an even number of dots has its middle between two of them
        val whole = if (n % 2 == 0) (n * dot / 2).roundToInt() * 2 else (n * dot).roundToInt()
        fun at(i: Int) = (i * whole / n.toFloat()).roundToInt()
        return IntArray(n + 1 + tail) { i -> if (i > n) whole + ((i - n) * dot).roundToInt() else if (i <= n / 2) at(i) else whole - at(n - i) }
    }
}

/** The sign with its [name] for reading aloud. */
@Composable
internal fun GlyphIcon(glyph: Glyph, height: Dp, color: Color, name: String?, modifier: Modifier = Modifier) =
    Dots({ glyph.rows }, height, color, if (name == null) modifier else modifier.semantics { contentDescription = name })

private fun DrawScope.dots(rows: List<String>, across: IntArray, down: IntArray, color: Color) {
    val half = color.copy(alpha = 0.5f)
    val dim = color.copy(alpha = 0.25f)
    for ((y, row) in rows.withIndex()) {
        var x = 0
        while (x < row.length) {
            val c = row[x]
            var end = x + 1
            while (end < row.length && row[end] == c) end++
            // a run of dots is one piece: no seams between them
            if (c != '.') drawRect(if (c == '#') color else if (c == 'h') half else dim, Offset(across[x].toFloat(), down[y].toFloat()), Size((across[end] - across[x]).toFloat(), (down[y + 1] - down[y]).toFloat()))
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

    /** The signs of [text]: digits (of any script), a colon and a percent sign. */
    fun signs(text: String): List<List<String>> =
        text.mapNotNull { c -> if (c == ':') COLON else if (c == '%') PERCENT else c.digitToIntOrNull()?.let { DIGITS[it] } }
}
