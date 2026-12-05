package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.smradio.debug.CrashReports

/** The previous run ended in a crash: the first line of the report, "send the report" and "close" ([CrashReports]). */
@Composable
fun CrashDialog() {
    val appContext = LocalContext.current
    var crash by remember { mutableStateOf(CrashReports.pending(appContext)) }
    crash?.let { report ->
        AlertDialog(
            onDismissRequest = {},
            containerColor = Panel,
            title = { Text(T.CRASH_TITLE, color = TextMain) },
            text = {
                Text(
                    report.lineSequence().firstOrNull().orEmpty() + "\n\n" + T.CRASH_TEXT,
                    color = Muted,
                )
            },
            confirmButton = {
                Text(
                    T.SEND_REPORT, color = Lit, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { try { CrashReports.share(appContext, report) } catch (_: Throwable) { } }.padding(12.dp),
                )
            },
            dismissButton = {
                Text(
                    T.CLOSE, color = Sand, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { CrashReports.dismiss(appContext); crash = null }.padding(12.dp),
                )
            },
        )
    }
}
