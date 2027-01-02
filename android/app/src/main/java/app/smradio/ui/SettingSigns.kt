package app.smradio.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** The signs of the settings by dots, like those of the top line ([Glyph]). */
internal enum class SettingSign(rows: String) {
    LANGUAGE("....###.... ....###.... ...#####... ...##.##... ..##...##.. ..##...##.. ..##...##.. .#########. .#########. .##.....##. ##.......## ##.......##"),
    PALETTE(
        "....#######.... ..###.....###.. .##...##....##. ##....##.....## #..##.....##..# #..##.....##..# #.............# #..##......#### ##.##.....##... .##.......##... ..###.....##... ....#######....",
    ),
    DIAL("......###...... .......#....... ............... .......#....... .......#....... ...#...#...#... ...#...#...#... .#.#.#.#.#.#.#. .#.#.#.#.#.#.#. ###############"),
    HEART("..###...###.. .#####.#####. ############# ############# ############# .###########. ..#########.. ...#######... ....#####.... .....###..... ......#......"),
    /** a frequency in segments, with the gaps between them */
    DIGITS(
        "...###...###.......###. #.#...#.....#.........# #.#...#.....#.........# #.#...#.....#.........# #.#...#.....#.........# .........###.......###. " +
            "#.#...#.#.............# #.#...#.#.............# #.#...#.#.............# #.#...#.#.............# ...###...###...#...###.",
    ),
    TV("...##.....##... ....##...##.... .....##.##..... ############### #.........#...# #.........#.#.# #.........#...# #.........#.#.# #.........#...# #.........#...# ############### ..##.......##.."),
    PHOTO("############### #.............# #..##.........# #..##....#....# #.......###...# #...#..#####..# #..#########..# #.###########.# #.............# ###############"),
    CLOUD(".....#####..... ....##...##.... ...##.....###.. .###........##. ##...........## #.............# ##...........## .#############."),
    NOTE("....######### ....######### ....#.......# ....#.......# ....#.......# ....#.......# ....#.......# .####....#### #####...##### #####...##### .###.....###."),
    BOOMBOX(Glyph.RADIO.rows.joinToString(" ")),
    GLOBE(
        ".....#####..... ...##..#..##... ..#...#.#...#.. .#...#...#...#. .#...#...#...#. ############### #....#...#....# ############### .#...#...#...#. .#...#...#...#. ..#...#.#...#.. ...##..#..##... .....#####.....",
    ),
    BARS("............### ............### ........###.### ........###.### ....###.###.### ....###.###.### ....###.###.### ###.###.###.### ###.###.###.### ###.###.###.###"),
    BUFFER("..###.....###.. .#...#...#...#. #.....#.#.....# .......#....... ............... ..###.....###.. .#...#...#...#. #.....#.#.....# .......#......."),
    SPEAKER(".....#.....#.. ....##..#...#. ...###...#...# ######.#..#..# ######..#.#..# ######..#.#..# ######.#..#..# ...###...#...# ....##..#...#. .....#.....#.."),
    REC("...#####... .##.....##. .#.......#. #...###...# #..#####..# #..#####..# #..#####..# #...###...# .#.......#. .##.....##. ...#####..."),
    MOON("....###..... ..####...... .####....... .###........ ####........ ####........ ####........ #####......# .#####...##. ..#########. ....#####..."),
    BELL("......#...... ....#####.... ...#######... ..#########.. ..#########.. ..#########.. ..#########.. ..#########.. .###########. ############# ............. .....###....."),
    LENS("...#####..... ..#.....#.... .#.......#... #.........#.. #.........#.. #.........#.. .#.......#... ..#.....###.. ...#####.###. ..........### ...........##"),
    STAR("......#...... ......#...... .....###..... .....###..... ...#######... ############# ...#######... .....###..... .....###..... ......#...... ......#......"),
    CONSOLE("############### #.............# #.##..........# #..##.........# #...##........# #..##.........# #.##...#####..# #.............# ###############"),
    DISK(UPDATE_DISK.joinToString(" ")),
    /** a phone on its side, its keys at one end */
    SIDES("############### #.........#...# #.........#.#.# #.........#...# #.........#.#.# #.........#...# #.........#.#.# #.........#...# ###############"),
    FOLDER(".######........ #......#....... #.......####### #.............# ############### #.............# #.............# #.............# #.............# ###############"),
    ;

    val rows: List<String> = rows.split(' ')
}

/**
 * The name of a setting: its [sign], a line of dots under it from edge to edge. Both glow a little in the colour of the
 * theme. The sign grows with the letters of the system.
 */
@Composable
internal fun SettingHeading(text: String, sign: SettingSign, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
    val density = LocalDensity.current
    val dot = with(density) { (1.dp.toPx() * fontScale.coerceIn(1f, 1.6f)).roundToInt().coerceAtLeast(1) }
    fun dots(n: Int) = with(density) { (n * dot).toDp() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.widthIn(min = dots(15))) { Spacer(Modifier.size(dots(sign.rows[0].length), dots(sign.rows.size)).glowing { signDots(sign.rows, dot) }.testTag("sign-${sign.name}")) }
        Text(
            text, color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 7.dp).semantics { heading() }.testTag("setting-name"),
        )
    }
    // under the letters of a name in two rows too
    val thick = (dot * 1.5f).roundToInt()
    Spacer(Modifier.padding(top = 5.dp).fillMaxWidth().height(with(density) { thick.toDp() }).glowing { wide -> lineDots(wide, thick) })
}

/** The dots of [make] in the colour of the theme, with a weak light around them; made once for a size. */
private fun Modifier.glowing(make: (wide: Int) -> List<Rect>): Modifier = drawWithCache {
    val rects = make(size.width.roundToInt())
    // one path for each: where the pieces meet the light is not doubled
    fun path(more: Float) = Path().apply { for (r in rects) addRect(r.inflate(more)) }
    val sharp = path(0f)
    val near = path(1.dp.toPx())
    val far = path(2.5.dp.toPx())
    onDrawBehind {
        drawPath(far, Lit, alpha = 0.07f)
        drawPath(near, Lit, alpha = 0.13f)
        drawPath(sharp, Lit)
    }
}

private fun signDots(rows: List<String>, dot: Int): List<Rect> = rows.flatMapIndexed { y, row ->
    Regex("#+").findAll(row).map { Rect((it.range.first * dot).toFloat(), (y * dot).toFloat(), ((it.range.last + 1) * dot).toFloat(), ((y + 1) * dot).toFloat()) }.toList()
}

private fun lineDots(wide: Int, dot: Int): List<Rect> {
    val step = dot + (dot / 3f).roundToInt().coerceAtLeast(1)
    return (0 until wide step step).map { Rect(it.toFloat(), 0f, minOf(it + dot, wide).toFloat(), dot.toFloat()) }
}
