package app.smradio.playback

import android.content.Context
import androidx.core.content.edit

/** What to do when another app plays sound ([OtherAudio.Mode]): the settings write it, the service reads it each time. */
class SharedOtherAudio(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("audio", Context.MODE_PRIVATE)

    var mode: OtherAudio.Mode
        get() = OtherAudio.Mode.of(prefs.getString("other", null))
        set(m) { prefs.edit { putString("other", m.name) } }

    /** after music and YouTube the radio plays again by itself; otherwise it waits for a press */
    var afterMusic: Boolean
        get() = prefs.getBoolean("afterMusic", true)
        set(on) { prefs.edit { putBoolean("afterMusic", on) } }
}
