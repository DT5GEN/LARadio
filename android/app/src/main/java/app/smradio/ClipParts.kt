package app.smradio

import android.content.Context
import app.smradio.clip.ClipFiles
import app.smradio.clip.ClipMaker
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWorks
import app.smradio.clip.FilmAsk
import java.io.File

/** Pieces of songs and videos to send (D-242, D-243). */
class ClipParts(context: Context) {
    val files = ClipFiles(File(context.cacheDir, "share"))
    val works: ClipWorks = ClipMaker(context, files)
    val work = ClipWork()
    /** for [app.smradio.clip.FilmActivity], which is about to open */
    var ask: FilmAsk? = null
}
