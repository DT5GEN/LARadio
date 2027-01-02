package app.smradio.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.Catalog
import app.smradio.data.FavoriteList
import app.smradio.data.Station

/** The stations of every country, and whether the favourites are of all of them. */
class Everywhere(val stations: List<Station> = emptyList(), val order: List<String> = emptyList(), val on: Boolean = false, val onChange: (Boolean) -> Unit = {})

/** The favourites the screens show; [catalog] is of the open country. */
@Composable
internal fun heartsOf(catalog: Catalog, everywhere: Everywhere, favorites: Set<String>, region: String, playable: Boolean = false): FavoriteList =
    remember(catalog, everywhere.stations, everywhere.order, favorites, region, everywhere.on, playable) {
        fun List<Station>.fit() = if (playable) filter { it.playable } else this
        if (everywhere.stations.isEmpty()) FavoriteList(catalog.stations.fit().filter { it.id in favorites }, choice = false, world = false)
        else FavoriteList.of(everywhere.stations.fit(), favorites, region, everywhere.on, everywhere.order)
    }

/** Two keys of a cassette recorder: the favourites of the country, or of the whole world. A tap anywhere changes it. */
@Composable
internal fun WorldSwitch(world: Boolean, short: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, height: Dp = SWITCH_HIGH, text: TextUnit = SWITCH_TEXT, reach: Dp = 0.dp) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val press = ticking { onChange(!world) }
    val name = stringResource(R.string.favorites_of)
    val now = stringResource(if (world) R.string.favorites_world else R.string.favorites_country)
    Box(
        modifier.clickable(touch, null, onClick = press).clearAndSetSemantics {
            contentDescription = name; stateDescription = now; role = Role.Switch
            onClick { press(); true }
        }.padding(vertical = reach),
    ) {
        val frame = RoundedCornerShape(7.dp)
        Row(Modifier.height(height).background(Bg, frame).border(1.dp, Line, frame).padding(SWITCH_FRAME), horizontalArrangement = Arrangement.spacedBy(SWITCH_GAP)) {
            WorldKey(stringResource(R.string.favorites_country), !world, pressed, 11, text)
            WorldKey(stringResource(if (short) R.string.favorites_world_short else R.string.favorites_world), world, pressed, 12, text)
        }
    }
}

@Composable
private fun WorldKey(label: String, on: Boolean, pressed: Boolean, seed: Int, text: TextUnit) =
    RetroKey(on, pressed, RoundedCornerShape(4.dp), Modifier.fillMaxHeight(), seed = seed, travel = 2.dp) { ink ->
        Text(label, Modifier.padding(horizontal = SWITCH_SIDE), color = ink, style = switchLetters(text), maxLines = 1, softWrap = false)
    }

internal fun switchLetters(size: TextUnit) = TextStyle(
    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

internal val SWITCH_HIGH = 28.dp
internal val SWITCH_TEXT = 10.sp
private val SWITCH_SIDE = 6.dp
private val SWITCH_GAP = 2.dp
private val SWITCH_FRAME = 3.dp
/** everything of the switch but its letters */
internal val SWITCH_REST = SWITCH_SIDE * 4 + SWITCH_GAP + SWITCH_FRAME * 2
