package app.smradio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.smradio.R

/** The official flag of California (res/drawable-nodpi/ca_flag.png, a reduced copy of the state flag) for the "Лос-Анджелес" tab. */
@Composable
fun CaliforniaFlag(modifier: Modifier = Modifier.size(width = 24.dp, height = 15.dp)) {
    Image(
        painter = painterResource(R.drawable.ca_flag),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(2.dp)),
    )
}
