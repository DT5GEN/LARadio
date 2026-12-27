package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.playback.OfflineOffer.Offer

/** "No network · PLAY RECORDINGS", later "Back online · TO THE RADIO" (D-229); [big]: read in the car. */
@Composable
internal fun OfferLine(offer: Offer, onAccept: () -> Unit, modifier: Modifier = Modifier, big: Boolean = false) {
    val (said, button) = when (offer) {
        Offer.NONE -> return
        Offer.RECORDINGS -> R.string.offline_said to R.string.offline_play_recordings
        Offer.RADIO -> R.string.online_said to R.string.online_to_radio
    }
    val shape = RoundedCornerShape(12.dp)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(said), color = if (offer == Offer.RADIO) Lit else Sand, fontWeight = FontWeight.Bold, fontSize = if (big) 18.sp else 14.sp, modifier = Modifier.weight(1f).padding(end = 10.dp))
        Box(
            Modifier.weight(1.7f).clip(shape).background(Panel2).border(BorderStroke(1.dp, Lit), shape).clickable(onClick = onAccept)
                .padding(horizontal = 10.dp, vertical = if (big) 18.dp else 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(button), color = Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = if (big) 17.sp else 14.sp, textAlign = TextAlign.Center)
        }
    }
}
