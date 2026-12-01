package app.smradio.text

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/** For services, notifications and other places with a Context. */
fun UiText.resolve(context: Context): String = resolve { id, args -> context.getString(id, *args) }

/** For screens; follows a change of the system language like stringResource does. */
@Composable
fun UiText.asString(): String {
    LocalConfiguration.current
    val resources = LocalContext.current.resources
    return resolve { id, args -> resources.getString(id, *args) }
}
