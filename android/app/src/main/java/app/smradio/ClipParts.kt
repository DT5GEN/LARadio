package app.smradio

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModelStore
import app.smradio.clip.ClipFiles
import app.smradio.clip.ClipMaker
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWorks
import app.smradio.clip.FilmAsk
import java.io.File

/** Pieces of songs and videos to send (D-242, D-243). */
class ClipParts(context: Context) {
    private val prefs = context.getSharedPreferences("clip", Context.MODE_PRIVATE)
    /** a video that is filmed is expected to have a sound */
    fun wantsMic(): Boolean = prefs.getBoolean("mic", true)
    fun keepMic(on: Boolean) = prefs.edit { putBoolean("mic", on) }

    val files = ClipFiles(File(context.cacheDir, "share"))
    val works: ClipWorks = ClipMaker(context, files)
    val work = ClipWork()
    /** what [app.smradio.clip.FilmActivity] is open for; null: it was closed */
    var ask: FilmAsk? = null
    /**
     * What is filmed lives here and not with its screen: the icon of the app on the home screen brings the main screen to
     * the front and throws away everything above it, and the main screen opens the filming again.
     */
    val film = ViewModelStore()

    fun closeFilm() { ask = null; film.clear() }
}
