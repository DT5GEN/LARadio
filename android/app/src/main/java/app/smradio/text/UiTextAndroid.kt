package app.smradio.text

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources

/** For services, notifications and other places with a Context. */
fun UiText.resolve(context: Context): String = resolve({ id, n -> context.resources.getQuantityString(id, n, n) }) { id, args -> context.getString(id, *args) }

/** For screens; follows a change of the system language like stringResource does. */
@Composable
fun UiText.asString(): String {
    val resources = LocalResources.current
    return resolve({ id, n -> resources.getQuantityString(id, n, n) }) { id, args -> resources.getString(id, *args) }
}
