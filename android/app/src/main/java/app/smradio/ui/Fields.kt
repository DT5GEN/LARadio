package app.smradio.ui

import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.flow.drop

@Composable
private fun colors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain, unfocusedTextColor = TextMain,
    focusedBorderColor = Lit, unfocusedBorderColor = Line,
    focusedLabelColor = Lit, unfocusedLabelColor = Muted, cursorColor = Lit,
    focusedPlaceholderColor = Muted.copy(alpha = 0.6f), unfocusedPlaceholderColor = Muted.copy(alpha = 0.6f),
)

/** The field to type in, one for all screens. */
@Composable
internal fun RetroField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    lines: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
) = OutlinedTextField(
    state, modifier, label = { Text(label) }, placeholder = placeholder?.let { { Text(it) } }, lineLimits = lines, colors = colors(),
)

/**
 * The field of a key: dots instead of letters, no copying out of it, no keyboard suggestions. Its [state] must be
 * made with a plain remember: rememberTextFieldState would write the key into the saved state of the screen.
 */
@Composable
internal fun RetroSecretField(state: TextFieldState, label: String, modifier: Modifier = Modifier) =
    OutlinedSecureTextField(
        state,
        // the field itself tells the accessibility services the letters; dots are enough for them too
        modifier.semantics { editableText = AnnotatedString("•".repeat(state.text.length)) },
        label = { Text(label) }, colors = colors(),
    )

/** Calls [onTyped] with every new text of the field, not with the one it began with. */
@Composable
internal fun OnTyped(state: TextFieldState, onTyped: (String) -> Unit) {
    val call by rememberUpdatedState(onTyped)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.drop(1).collect { call(it) } }
}
