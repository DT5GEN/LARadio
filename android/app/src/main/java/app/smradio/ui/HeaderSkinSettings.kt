package app.smradio.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import app.smradio.text.photoCaption
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.skins.HeaderSkin
import app.smradio.skins.PhotoCredits

/** The HEADER section of the settings: the look and, as the photos' licenses ask, who took them (D-151). */
@Composable
internal fun HeaderSkinSettings(state: HeaderSkinUi, onSkin: (HeaderSkin) -> Unit, onFollow: (Boolean) -> Unit = {}) {
    val options = listOf(
        stringResource(R.string.settings_off) to HeaderSkin.OFF,
        stringResource(R.string.header_skin_polaroid) to HeaderSkin.POLAROID,
        stringResource(R.string.header_skin_collage) to HeaderSkin.COLLAGE,
    )
    Choice(options, state.skin, onSkin)
    val hint = when {
        state.skin == HeaderSkin.OFF -> stringResource(R.string.header_skin_off_hint)
        state.loading -> stringResource(R.string.header_skin_loading)
        state.credits.isEmpty() -> stringResource(R.string.header_skin_no_photos)
        else -> stringResource(R.string.header_skin_hint)
    }
    Text(hint, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    if (state.skin != HeaderSkin.OFF) {
        Text(
            stringResource(R.string.header_photos_section), color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
        )
        Choice(listOf(stringResource(R.string.header_photos_follow) to true, stringResource(R.string.los_angeles) to false), state.follow, onFollow)
        if (state.follow) Text(stringResource(R.string.header_photos_follow_hint), color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
    if (state.credits.isNotEmpty()) PhotoAuthors(state)
}

/** Buttons side by side, as high as the highest: a long name takes two lines. */
@Composable
private fun <T> Choice(options: List<Pair<String, T>>, chosen: T, onChoose: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, value) in options) {
            val on = value == chosen
            val shape = RoundedCornerShape(10.dp)
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(shape).background(if (on) Lit else Panel2)
                    .border(BorderStroke(1.dp, if (on) Lit else Line), shape).clickable { onChoose(value) }.padding(horizontal = 6.dp, vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) Bg else TextMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}

@Composable
private fun PhotoAuthors(state: HeaderSkinUi) {
    var open by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    Text(
        stringResource(if (open) R.string.header_skin_authors_hide else R.string.header_skin_authors, state.credits.size),
        color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 10.dp),
    )
    if (open) Column {
        // hundreds of rows (D-168): only those in view are made, so the list has a height of its own in the settings
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = CREDITS_HEIGHT).testTag(PHOTO_CREDITS)) {
            items(state.credits, key = { it.title }) { photo ->
                Text(
                    PhotoCredits.line(photo, photoCaption(photo.caption)), color = Muted, fontSize = 12.sp, lineHeight = 16.sp,
                    modifier = Modifier.fillMaxWidth().clickable(enabled = photo.pageUrl.isNotEmpty()) { uri.openUri(photo.pageUrl) }.padding(vertical = 4.dp),
                )
            }
        }
        Text(stringResource(R.string.header_skin_authors_note), color = Muted.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

private val CREDITS_HEIGHT = 420.dp

/** test tag of the list of authors */
internal const val PHOTO_CREDITS = "photo-credits"
