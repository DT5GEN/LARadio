package app.smradio.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.text.Language

/** The colour of the interface and the style of the digits. */
internal data class InterfaceLook(
    /** null: as the phone speaks */
    val language: Language? = null,
    val onLanguage: (Language?) -> Unit = {},
    val segments: SegmentStyle = SegmentStyle.OFF,
    val onSegments: (SegmentStyle) -> Unit = {},
    val palette: UiPalette = UiPalette.GREEN,
    val onPalette: (UiPalette) -> Unit = {},
    val dial: DialLight = DialLight.AMBER,
    val onDial: (DialLight) -> Unit = {},
    val hearts: HeartLook = HeartLook.RED,
    val onHearts: (HeartLook) -> Unit = {},
)

/** The first sections of the settings: the language; the colour of the interface; the dial of the genres; the hearts; the digits, with a sample. */
@Composable
internal fun LookSettings(look: InterfaceLook) = Column(Modifier.fillMaxWidth()) {
    // in two languages: found also by who has opened the app in a strange one
    SettingHeading(stringResource(R.string.language_section), SettingSign.LANGUAGE)
    val scroll = rememberScrollState()
    /** where the chosen one stands in the row, in pixels */
    var chosen by remember { mutableStateOf(IntRange.EMPTY) }
    LaunchedEffect(chosen) {
        val wide = scroll.viewportSize
        // what is seen whole already stays where it is, under the finger
        if (!chosen.isEmpty() && (chosen.first < scroll.value || chosen.last > scroll.value + wide)) scroll.scrollTo((chosen.first + chosen.last - wide) / 2)
    }
    Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val names = languageNames()
        for (l in listOf(null) + Language.entries) {
            val here = look.language == l
            Box(if (here) Modifier.onPlaced { at -> at.positionInParent().x.toInt().let { x -> chosen = x..x + at.size.width } } else Modifier) {
                FilterChip(if (l == null) stringResource(R.string.language_phone) else names.getValue(l.tag).second, here, Lit) { look.onLanguage(l) }
            }
        }
    }
    Text(
        stringResource(R.string.language_hint),
        color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp),
    )

    SettingHeading(stringResource(R.string.palette_section), SettingSign.PALETTE, Modifier.padding(top = 22.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val names = listOf(
            UiPalette.GREEN to R.string.segments_green, UiPalette.AMBER to R.string.segments_amber,
            UiPalette.BLUE to R.string.segments_blue, UiPalette.RED to R.string.segments_red,
        )
        for ((pal, label) in names) FilterChip(stringResource(label), look.palette == pal, Color(pal.lit)) { look.onPalette(pal) }
    }
    Text(
        stringResource(R.string.palette_hint),
        color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp),
    )

    // the other colours light the dial by themselves
    if (look.palette == UiPalette.GREEN) {
        SettingHeading(stringResource(R.string.dial_section), SettingSign.DIAL, Modifier.padding(top = 22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(stringResource(R.string.dial_amber), look.dial == DialLight.AMBER, Sand) { look.onDial(DialLight.AMBER) }
            FilterChip(stringResource(R.string.dial_green), look.dial == DialLight.GREEN, Lit) { look.onDial(DialLight.GREEN) }
            // it turns under the finger like the real one
            GenreDial(rememberDial(stringResource(R.string.dial_sample).split("|"), start = 1, scale = 0.6f), Modifier.weight(1f).testTag("dial-sample"))
        }
    }

    SettingHeading(stringResource(R.string.hearts_section), SettingSign.HEART, Modifier.padding(top = 22.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(stringResource(R.string.hearts_red), look.hearts == HeartLook.RED, ErrorRed) { look.onHearts(HeartLook.RED) }
        FilterChip(stringResource(R.string.hearts_theme), look.hearts == HeartLook.THEME, Lit) { look.onHearts(HeartLook.THEME) }
    }

    SettingHeading(stringResource(R.string.segments_section), SettingSign.DIGITS, Modifier.padding(top = 22.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val names = listOf(
            SegmentStyle.OFF to R.string.segments_off, SegmentStyle.GREEN to R.string.segments_green, SegmentStyle.AMBER to R.string.segments_amber,
            SegmentStyle.BLUE to R.string.segments_blue, SegmentStyle.RED to R.string.segments_red,
        )
        for ((s, label) in names) {
            FilterChip(stringResource(label), look.segments == s, if (s == SegmentStyle.OFF) Lit else Color(s.argb)) { look.onSegments(s) }
        }
    }
    // a sample right here: what the chosen style looks like, without hunting for a number on other screens
    if (look.segments != SegmentStyle.OFF) {
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            SegmentNumber("106.7", 20.sp) {}
            SegmentNumber("21:45", 20.sp) {}
            SegmentNumber("-11:23", 20.sp) {}
        }
    }
    Text(
        stringResource(R.string.segments_hint),
        color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp),
    )

    SettingHeading(stringResource(R.string.sides_section), SettingSign.SIDES, Modifier.padding(top = 22.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(stringResource(R.string.sides_right), !ButtonSide.left, Lit) { ButtonSide.put(false) }
        FilterChip(stringResource(R.string.sides_left), ButtonSide.left, Lit) { ButtonSide.put(true) }
    }
    Text(
        stringResource(R.string.sides_hint),
        color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp),
    )
}
