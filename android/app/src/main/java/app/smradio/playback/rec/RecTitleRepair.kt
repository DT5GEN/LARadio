package app.smradio.playback.rec

/**
 * Recordings saved before junk titles were filtered (D-087) keep the JSON a station sent as their name. The audit
 * at start gives such a recording an ordinary name ([label]: "Запись с 14:20") and drops a junk artist (D-127).
 * The file itself is not renamed.
 */
object RecTitleRepair {
    /** Saved while the artist stood in the title once more ([TakeTitle.songOnce]): shown and looked for without it, the file keeps its name. */
    fun once(r: Recording): Recording = TakeTitle.songOnce(r.artist, r.title).let { if (it == r.title) r else r.copy(title = it) }

    /** the fixed recording, or null when it is fine */
    fun repair(r: Recording, label: (timeMs: Long) -> String): Recording? {
        val badTitle = IcyMetadata.isJunk(r.title)
        val badArtist = r.artist?.let(IcyMetadata::isJunk) == true
        if (!badTitle && !badArtist) return null
        return r.copy(
            title = if (badTitle) label(r.timeMs) else r.title,
            artist = if (badTitle || badArtist) null else r.artist,
        )
    }
}
