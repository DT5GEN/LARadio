package app.smradio.data

import app.smradio.text.UiText
import kotlinx.coroutines.flow.StateFlow

/** The hidden routing feature as the screens see it ([ProxyRouter] in the app, a fake in tests). */
interface RoutingControl {
    val config: StateFlow<ProxyConfig>
    fun setMode(m: Int)
    fun setLocked(id: String, on: Boolean)
    /** One link or many (a client export, a base64 subscription); [name] is used only for a single link. */
    fun importText(text: String, name: String = ""): ProxyRouter.ImportReport
    fun remove(index: Int)
    /** Opens a test page through profile [i]; returns a one-line verdict. Blocking. */
    fun test(i: Int): UiText
}
