package app.smradio.playback.dsp

/**
 * The scale of the bars, in decibels over the lowest lit segment (D-278). It was set by recordings of real stations: a usual
 * loud song holds three or four segments of eight, its beats reach five to seven, the top one is for the strongest.
 */
object MeterScale {
    const val BANDS = 16
    const val SEGMENT_DB = 3.5f
    /** from here the top segment is lit, in a bar of any number of segments */
    const val TOP_DB = SEGMENT_DB * 7
    /** the height of a full bar */
    const val FULL_DB = SEGMENT_DB * 8
    /** a full bar falls in half a second */
    const val FALL_DB_S = FULL_DB * 2
    const val NOTHING = -100f
    /** the sound hits its limit: over the top whatever the volume is */
    const val OVER_DB = 60f
    /** how loud a song on the air is on average, dB of the full scale */
    const val USUAL_DB = -14f
    /** the louder of two bands is louder than one of them: fewer bars stand so much lower */
    const val PAIR_DB = 1.5f

    fun lit(db: Float, segments: Int): Int = if (db <= 0f) 0 else (1 + (db * (segments - 1) / TOP_DB).toInt()).coerceAtMost(segments)

    /** The full volume: the sound as it is; half of it: a segment lower; almost nothing: two. */
    fun volumeDb(volume: Int, most: Int): Float = if (most <= 0) 0f else -2 * SEGMENT_DB * (1 - volume.coerceIn(0, most).toFloat() / most)
}
