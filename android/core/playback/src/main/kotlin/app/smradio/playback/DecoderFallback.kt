package app.smradio.playback

/**
 * A decoder of the phone's maker that loses frames of a recording is replaced by the one of Android, for this kind of
 * sound and until the app is closed. When that one loses them too, the file is to blame and the choice goes back.
 */
class DecoderFallback {
    enum class Step { REPLACE, FILE, NOTHING }

    @Volatile private var replaced: Set<String> = emptySet()
    private val tried = mutableSetOf<String>()
    private val badFiles = mutableSetOf<String>()

    /** The decoder of Android goes first for [mime]. Asked from the player's thread. */
    fun plain(mime: String): Boolean = mime in replaced

    /** [item] loses frames again and again in [decoder]. */
    fun onSeries(item: String, mime: String, decoder: String): Step = when {
        item in badFiles -> Step.NOTHING
        isPlain(decoder) -> {
            badFiles += item
            if (item in tried) replaced = replaced - mime
            Step.FILE
        }
        !tried.add(item) -> Step.NOTHING
        else -> { replaced = replaced + mime; Step.REPLACE }
    }

    /** [decoders] in the order to try them; the others stay behind in case there is no decoder of Android. */
    fun <T> order(mime: String, decoders: List<T>, name: (T) -> String): List<T> =
        if (plain(mime)) decoders.sortedByDescending { isPlain(name(it)) } else decoders

    private fun isPlain(name: String) = name.startsWith("c2.android.") || name.startsWith("OMX.google.")
}
