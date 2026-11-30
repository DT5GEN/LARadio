package app.smradio.playback.rec

/** What a press on REC should do. Pure decision; [TrackRecorder] carries it out. */
object RecPress {
    /** The ICY title mark the listener is hearing right now. */
    data class Mark(val music: Boolean, val fromStart: Boolean)

    data class Input(
        val hls: Boolean,
        /** the stream is MP3/AAC/OGG */
        val formatSupported: Boolean,
        /** some audio is already in the rolling buffer */
        val hasAudio: Boolean,
        /** "record the air" mode */
        val continuous: Boolean,
        /** "whole songs only" mode */
        val wholeOnly: Boolean,
        /** the station sends titles and at least one arrived */
        val titles: Boolean,
        /** the title mark at the listening position, null before the first mark */
        val current: Mark?,
        /** the user insists: second press while waiting, or again right after the jingle warning */
        val confirmed: Boolean,
    )

    enum class Decision {
        HLS,
        UNSUPPORTED,
        NOT_READY,
        /** wait for the next song and record it whole */
        ARM,
        /** looks like a jingle or an ad: tell the user, a second press within [CONFIRM_MS] records anyway */
        CONFIRM_JINGLE,
        /** record from the listening position until STOP, whatever the metadata says */
        FORCE,
        /** record the current song (from its start when it is in the buffer) */
        RECORD,
    }

    const val CONFIRM_MS = 10_000L

    fun decide(i: Input): Decision {
        if (i.hls) return Decision.HLS
        if (!i.formatSupported) return Decision.UNSUPPORTED
        if (!i.hasAudio) return Decision.NOT_READY
        if (i.continuous) return Decision.RECORD
        val jingle = i.current?.music == false
        if (jingle && i.confirmed) return Decision.FORCE
        if (i.wholeOnly && i.titles && !(i.current != null && i.current.music && i.current.fromStart)) return Decision.ARM
        if (jingle) return Decision.CONFIRM_JINGLE
        return Decision.RECORD
    }
}
