package app.smradio.playback

/**
 * The buttons beside play/pause in the media notification and on the lock screen (D-141): recording a song and
 * saving its lyrics without unlocking the phone. Android shows two such buttons next to ⏮ ⏯ ⏭, so the layout is
 * at most two, picked by the situation — the same choices the app offers on screen.
 */
object SessionButtons {
    /** what the REC button can do now */
    enum class Rec { NONE, IDLE, ARMED, RECORDING }

    /** the lyrics of the song on the air: none known, ready to save, being looked up, saved, not in the base */
    enum class Txt { NONE, READY, BUSY, SAVED, MISSING }

    enum class Button { REC, REC_NOW, REC_STOP, REC_CANCEL, TXT, TXT_BUSY, TXT_SAVED, TXT_MISSING, RECORDINGS }

    /** [offline]: recordings are offered instead of the silent radio; only where a button is free for it. */
    fun layout(rec: Rec, txt: Txt, offline: Boolean = false): List<Button> {
        // waiting for the next song: "record from here" and "cancel" — the two choices the app shows then
        if (rec == Rec.ARMED) return listOf(Button.REC_NOW, Button.REC_CANCEL)
        val first = when (rec) {
            Rec.IDLE -> Button.REC
            Rec.RECORDING -> Button.REC_STOP
            else -> null
        }
        val second = when (txt) {
            Txt.READY -> Button.TXT
            Txt.BUSY -> Button.TXT_BUSY
            Txt.SAVED -> Button.TXT_SAVED
            Txt.MISSING -> Button.TXT_MISSING
            Txt.NONE -> null
        }
        return listOfNotNull(first, second, Button.RECORDINGS.takeIf { offline }).take(MOST)
    }

    private const val MOST = 2

    /** The recorder's state as the REC button sees it; a song of this station finishing in the background is stopped by REC. */
    fun recOf(canRecord: Boolean, recording: Boolean, armed: Boolean, backgroundHere: Boolean): Rec = when {
        recording || backgroundHere -> Rec.RECORDING
        armed -> Rec.ARMED
        canRecord -> Rec.IDLE
        else -> Rec.NONE
    }
}
