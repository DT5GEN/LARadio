package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R

/** An AI function was tapped and no service is connected: what it needs and the way to add it, not an error. */
@Composable
internal fun AiKeyWindow(onAdd: () -> Unit, onLater: () -> Unit) = AlertDialog(
    onDismissRequest = onLater,
    containerColor = Panel,
    title = { Text(stringResource(R.string.ai_key_window_title), color = TextMain) },
    text = {
        Column {
            Text(stringResource(R.string.ai_key_window_text), color = TextMain, fontSize = 15.sp, lineHeight = 21.sp)
            Text(stringResource(R.string.ai_key_window_plans), color = Muted, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 14.dp))
        }
    },
    confirmButton = {
        Text(stringResource(R.string.ai_key_window_add), color = Lit, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onAdd).padding(12.dp))
    },
    dismissButton = {
        Text(stringResource(R.string.ai_key_window_later), color = Sand, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onLater).padding(12.dp))
    },
)
