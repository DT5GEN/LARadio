package app.smradio.display

import android.content.Context
import androidx.core.content.edit
import app.smradio.ui.SegmentStyle
import app.smradio.ui.UiPalette

/**
 * The look settings of the hidden menu in one place (the interface colour, the segment display, brighter on the
 * charger): the activity, the playback service (the player cover is drawn in the interface colour) and the screen
 * keeper read the same keys.
 */
class DisplayPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("display", Context.MODE_PRIVATE)

    var palette: UiPalette
        get() = UiPalette.of(prefs.getString(PALETTE, null))
        set(v) = prefs.edit { putString(PALETTE, v.name) }

    var segments: SegmentStyle
        get() = SegmentStyle.of(prefs.getString(SEGMENTS, null))
        set(v) = prefs.edit { putString(SEGMENTS, v.name) }

    var boostOnCharge: Boolean
        get() = prefs.getBoolean(BOOST, false)
        set(v) = prefs.edit { putBoolean(BOOST, v) }

    private companion object {
        const val PALETTE = "palette"
        const val SEGMENTS = "segments"
        const val BOOST = "boost_on_charge"
    }
}
