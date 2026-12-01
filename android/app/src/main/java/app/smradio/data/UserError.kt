package app.smradio.data

import app.smradio.text.UiText
import java.io.IOException

/**
 * A failure the user should read (why a station was not added, why a country did not update). [log] stays the
 * exception message: it goes to the journal, and the background station check reads it ("HTTP 403" means the
 * server refuses an anonymous check, not that the station is dead).
 */
class UserError(val text: UiText, log: String) : IOException(log)

/** The text to show for any failure: the user-facing one, or the raw message of a network or file error. */
fun Throwable.userText(fallback: UiText): UiText =
    (this as? UserError)?.text ?: message?.takeIf { it.isNotBlank() }?.let { UiText.Raw(it) } ?: fallback
