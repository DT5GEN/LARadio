package app.smradio.display

import android.content.Context
import androidx.core.content.edit
import app.smradio.skins.HeaderSkin
import app.smradio.skins.HeaderSkinStore
import app.smradio.skins.PhotoTurn
import app.smradio.ui.DialLight
import app.smradio.ui.HeartLook
import app.smradio.ui.SegmentStyle
import app.smradio.ui.UiPalette

/**
 * The look settings in one place (the interface colour, the segment display, brighter on the
 * charger) and the header look of the settings (D-151): the activity, the playback service (the player cover is drawn
 * in the interface colour) and the screen keeper read the same keys.
 */
class DisplayPrefs(context: Context) : HeaderSkinStore {
    private val prefs = context.applicationContext.getSharedPreferences("display", Context.MODE_PRIVATE)

    var palette: UiPalette
        get() = UiPalette.of(prefs.getString(PALETTE, null))
        set(v) = prefs.edit { putString(PALETTE, v.name) }

    var segments: SegmentStyle
        get() = SegmentStyle.of(prefs.getString(SEGMENTS, null))
        set(v) = prefs.edit { putString(SEGMENTS, v.name) }

    /** the light of the genre dial in the green theme */
    var dial: DialLight
        get() = DialLight.of(prefs.getString(DIAL, null))
        set(v) = prefs.edit { putString(DIAL, v.name) }

    var hearts: HeartLook
        get() = HeartLook.of(prefs.getString(HEARTS, null))
        set(v) = prefs.edit { putString(HEARTS, v.name) }

    override var headerSkin: HeaderSkin
        get() = HeaderSkin.of(prefs.getString(HEADER_SKIN, null))
        set(v) = prefs.edit { putString(HEADER_SKIN, v.name) }

    override var likedPhotos: Set<String>
        get() = prefs.getStringSet(LIKED_PHOTOS, null)?.toSet() ?: emptySet()
        set(v) = prefs.edit { putStringSet(LIKED_PHOTOS, v.toSet()) }

    override var photoTurn: PhotoTurn?
        get() = PhotoTurn.decode(prefs.getString(PHOTO_TURN, null))
        set(v) = prefs.edit { putString(PHOTO_TURN, v?.encode()) }

    var boostOnCharge: Boolean
        get() = prefs.getBoolean(BOOST, false)
        set(v) = prefs.edit { putBoolean(BOOST, v) }

    /** the press on the clock opens the board of the phone instead of the alarm (hidden menu) */
    var clockBoard: Boolean
        get() = prefs.getBoolean(CLOCK_BOARD, false)
        set(v) = prefs.edit { putBoolean(CLOCK_BOARD, v) }

    /** the countries are chosen in the old list instead of on the globe (hidden menu) */
    var oldCountries: Boolean
        get() = prefs.getBoolean(OLD_COUNTRIES, false)
        set(v) = prefs.edit { putBoolean(OLD_COUNTRIES, v) }

    private companion object {
        const val OLD_COUNTRIES = "old_countries"
        const val CLOCK_BOARD = "clock_board"
        const val PALETTE = "palette"
        const val SEGMENTS = "segments"
        const val DIAL = "genre_dial"
        const val HEARTS = "hearts"
        const val BOOST = "boost_on_charge"
        const val HEADER_SKIN = "header_skin"
        const val LIKED_PHOTOS = "liked_photos"
        const val PHOTO_TURN = "photo_turn"
    }
}
