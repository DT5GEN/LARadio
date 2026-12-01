package app.smradio.data

import app.smradio.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

/** A failure with a text for the user and a message for the journal and the background station check. */
class UserErrorTest {
    @Test fun `the journal message is kept, the station check reads HTTP codes from it`() =
        assertEquals("станция ответила HTTP 403", UserError(UiText.Raw("x"), "станция ответила HTTP 403").message)

    @Test fun `the user sees the user text`() =
        assertEquals(UiText.res(7, 403), UserError(UiText.res(7, 403), "HTTP 403").userText(UiText.Raw("fallback")))

    @Test fun `other failures show their own message`() =
        assertEquals(UiText.Raw("timeout"), java.io.IOException("timeout").userText(UiText.Raw("fallback")))

    @Test fun `a failure without a message shows the fallback`() =
        assertEquals(UiText.Raw("fallback"), java.io.IOException().userText(UiText.Raw("fallback")))
}
