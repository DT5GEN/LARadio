package app.smradio.io

import java.io.File

/**
 * Writes the whole text to a temporary file next to this one and then swaps it in, so a crash mid-write leaves the
 * old file rather than half of the new one. One place for every JSON file the app keeps:
 * countries, own stations, station health, routes, AI notes, saved lyrics.
 */
fun File.writeTextAtomically(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) {
        // some file systems refuse to rename over an existing file
        writeText(tmp.readText())
        tmp.delete()
    }
}
