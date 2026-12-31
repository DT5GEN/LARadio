package app.smradio

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModelStore
import app.smradio.clip.CarShelf
import app.smradio.clip.CarStore
import app.smradio.clip.ClipFiles
import app.smradio.clip.ClipMaker
import app.smradio.clip.ClipPace
import app.smradio.clip.ClipTheme
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWorks
import app.smradio.clip.FilmAsk
import app.smradio.clip.FilmViewModel
import app.smradio.clip.LineShow
import app.smradio.clip.Quieter
import java.io.File

/** Pieces of songs and videos to send (D-242, D-243). */
class ClipParts(context: Context) {
    private val prefs = context.getSharedPreferences("clip", Context.MODE_PRIVATE)
    /** a video that is filmed is expected to have a sound */
    fun wantsMic(): Boolean = prefs.getBoolean("mic", true)
    fun keepMic(on: Boolean) = prefs.edit { putBoolean("mic", on) }
    fun aloud(): Boolean = prefs.getBoolean("aloud", true)
    fun keepAloud(on: Boolean) = prefs.edit { putBoolean("aloud", on) }
    fun force(): Quieter.Force = Quieter.Force.entries.find { it.name == prefs.getString("quieter", null) } ?: Quieter.Force.USUAL
    fun keepForce(force: Quieter.Force) = prefs.edit { putString("quieter", force.name) }
    fun show(): LineShow = LineShow.entries.find { it.name == prefs.getString("words", null) } ?: LineShow.IN
    fun keepShow(show: LineShow) = prefs.edit { putString("words", show.name) }
    fun theme(): ClipTheme = ClipTheme.of(prefs.getString("look", null))
    fun keepTheme(theme: ClipTheme) = prefs.edit { putString("look", theme.name) }
    fun timer(): Int = prefs.getInt("timer", 0).takeIf { it in FilmViewModel.TIMERS } ?: 0
    fun keepTimer(seconds: Int) = prefs.edit { putInt("timer", seconds) }

    val shelf: CarShelf = CarStore(CarStore.dir(context))
    val files = ClipFiles(File(context.cacheDir, "share"))
    val works: ClipWorks = ClipMaker(context, files, object : ClipPace {
        override fun of(own: Boolean) = prefs.getFloat("pace-$own", ClipWorks.USUAL_PACE)
        override fun keep(own: Boolean, pace: Float) = prefs.edit { putFloat("pace-$own", pace) }
    })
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
