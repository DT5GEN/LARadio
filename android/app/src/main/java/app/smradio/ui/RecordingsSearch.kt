package app.smradio.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R

/** The size of the magnifier and the gap around it; the list keeps this room under its last row. */
internal val LENS = 56.dp
internal val LENS_GAP = 12.dp

/** Whether the keyboard takes room on the screen now. */
@Composable
internal fun keyboardOpen(): Boolean {
    val ime = WindowInsets.ime
    val density by rememberUpdatedState(LocalDensity.current)
    // changes twice, not with every frame of the sliding keyboard
    val open by remember(ime) { derivedStateOf { ime.getBottom(density) > 0 } }
    return open
}

/**
 * The screen makes room for the keyboard itself: without this the system also slides the whole window up. Only on such
 * screens: the others with fields count on that slide.
 */
@Composable
internal fun RoomForKeyboard() {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val before = window?.attributes?.softInputMode
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { if (before != null) window.setSoftInputMode(before) }
    }
}

/** The round button over the list of the recordings, drawn: no icon font has the right line. */
@Composable
internal fun SearchLens(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val name = stringResource(R.string.recs_search)
    Box(
        modifier.size(LENS).clip(CircleShape).background(Panel).border(BorderStroke(1.5.dp, Lit), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(24.dp)) {
            val line = 2.5.dp.toPx()
            val r = size.width * 0.32f
            val c = Offset(size.width * 0.4f, size.height * 0.4f)
            drawCircle(Lit, r, c, style = Stroke(line))
            val from = r * 0.7071f
            drawLine(Lit, c + Offset(from, from), Offset(size.width * 0.92f, size.height * 0.92f), line * 1.3f, StrokeCap.Round)
        }
    }
}

/** The line of the search, right over the keyboard. The cross clears it; on an empty line it closes the search. */
@Composable
internal fun SearchField(query: String, onSearch: (String?) -> Unit) {
    val typed = rememberTextFieldState(query)
    val call by rememberUpdatedState(onSearch)
    // told at once, not with the next frame: a letter that comes after the search is closed would open it again
    val tell = remember { InputTransformation { call(asCharSequence().toString()) } }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // the keyboard comes with the magnifier; a query that came through a turn of the phone is only shown
    LaunchedEffect(Unit) { if (query.isEmpty()) { focus.requestFocus(); keyboard?.show() } }
    RoomForKeyboard()
    Row(
        Modifier.fillMaxWidth().background(Panel).border(BorderStroke(1.dp, Line)).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            typed, Modifier.weight(1f).focusRequester(focus).testTag("rec-search"),
            inputTransformation = tell,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = LocalTextStyle.current.copy(color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold),
            cursorBrush = SolidColor(Lit),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
            onKeyboardAction = { keyboard?.hide() },
            decorator = { field ->
                Box(Modifier.heightIn(min = 52.dp), contentAlignment = Alignment.CenterStart) {
                    if (typed.text.isEmpty()) Text(stringResource(R.string.recs_search_hint), color = Muted, fontSize = 16.sp, maxLines = 1)
                    field()
                }
            },
        )
        val clear = stringResource(R.string.recs_search_clear)
        Box(
            Modifier.size(52.dp).clickable(role = Role.Button) { if (typed.text.isEmpty()) onSearch(null) else { typed.clearText(); onSearch("") } }.semantics { contentDescription = clear },
            contentAlignment = Alignment.Center,
        ) { Text("✕", color = Sand, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    }
}
