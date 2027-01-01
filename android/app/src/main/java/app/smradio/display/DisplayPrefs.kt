package app.smradio.display

import app.smradio.skins.LOS_ANGELES
import app.smradio.skins.HeaderCountryStore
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
class DisplayPrefs(context: Context) : HeaderSkinStore, HeaderCountryStore {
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

    override var shownCountry: String
        get() = prefs.getString(SHOWN_COUNTRY, null) ?: LOS_ANGELES
        set(v) = prefs.edit { putString(SHOWN_COUNTRY, v) }

    /** each country goes on with its own round; Los Angeles has the key it had when it was alone */
    override var photoTurn: PhotoTurn?
        get() = PhotoTurn.decode(prefs.getString(turnKey(), null))
        set(v) = prefs.edit { putString(turnKey(), v?.encode()) }

    private fun turnKey() = shownCountry.let { if (it == LOS_ANGELES) PHOTO_TURN else PHOTO_TURN + "_" + it }

    override var heardCountry: String
        get() = prefs.getString(HEARD_COUNTRY, null) ?: LOS_ANGELES
        set(v) = prefs.edit { putString(HEARD_COUNTRY, v) }

    override var photosFollow: Boolean
        get() = prefs.getBoolean(PHOTOS_FOLLOW, true)
        set(v) = prefs.edit { putBoolean(PHOTOS_FOLLOW, v) }

    var boostOnCharge: Boolean
        get() = prefs.getBoolean(BOOST, false)
        set(v) = prefs.edit { putBoolean(BOOST, v) }

    /** on its side the buttons are on the left (D-270) */
    var buttonsLeft: Boolean
        get() = prefs.getBoolean(BUTTONS_LEFT, false)
        set(v) = prefs.edit { putBoolean(BUTTONS_LEFT, v) }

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
        const val BUTTONS_LEFT = "buttons_left"
        const val CLOCK_BOARD = "clock_board"
        const val PALETTE = "palette"
        const val SEGMENTS = "segments"
        const val DIAL = "genre_dial"
        const val HEARTS = "hearts"
        const val BOOST = "boost_on_charge"
        const val HEADER_SKIN = "header_skin"
        const val LIKED_PHOTOS = "liked_photos"
        const val PHOTO_TURN = "photo_turn"
        const val SHOWN_COUNTRY = "photo_country"
        const val HEARD_COUNTRY = "heard_country"
        const val PHOTOS_FOLLOW = "photos_follow"
    }
}
