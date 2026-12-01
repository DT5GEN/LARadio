package app.smradio.lyrics

import android.content.Context

/**
 * The lyrics shift chosen for a station. Stations send the song title late by about the same time every time
 * (their playout system), so one adjustment serves the following songs of that station.
 */
interface OffsetStore {
    fun get(station: String): Long?
    fun put(station: String, ms: Long)

    /** For screens without a place to keep it. */
    object None : OffsetStore {
        override fun get(station: String): Long? = null
        override fun put(station: String, ms: Long) = Unit
    }
}

/** Kept in the app's private preferences: a few numbers, one per station. */
class PrefsOffsetStore(context: Context) : OffsetStore {
    private val prefs = context.applicationContext.getSharedPreferences("lyrics_offsets", Context.MODE_PRIVATE)
    override fun get(station: String): Long? = if (prefs.contains(station)) prefs.getLong(station, 0) else null
    override fun put(station: String, ms: Long) { prefs.edit().putLong(station, ms).apply() }
}
