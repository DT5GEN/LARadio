package app.smradio.ui

/**
 * The segment display ("табло", D-111/D-113): numbers — frequencies, the clock, buffer and sleep timer — in the
 * DSEG7 font with the unlit segments faintly behind them and a glow, in one colour. Experimental, chosen in the
 * hidden menu. Plain Kotlin; the colours are ARGB so the Compose side only wraps them.
 */
enum class SegmentStyle(val argb: Long) {
    OFF(0),
    GREEN(0xFF39FF6A),
    AMBER(0xFFFFB238),
    BLUE(0xFF5AD7FF),
    RED(0xFFFF4D5E);

    /** the alpha of the unlit "8"s and of the glow around the lit segments */
    data class Light(val ghost: Float, val glow: Float)

    companion object {
        /** how much lower the unlit segments stand, in heights of a digit: as those of a station, and as those of the clock at 12 sp */
        const val UNDER = 0.24f
        const val UNDER_LINE = 0.5f

        /** big digits have the light close under them: lower it would look like a second number */
        const val UNDER_BIG = 0.12f

        fun of(name: String?): SegmentStyle = entries.firstOrNull { it.name == name } ?: OFF

        /** the text as the font draws it: the typographic minus becomes the segment minus */
        fun digits(text: String) = text.replace('−', '-')

        /** a seven-segment display shows digits, a decimal point, a colon and a minus — nothing else */
        fun fits(text: String) = text.isNotEmpty() && digits(text).all { it.isDigit() || it == '.' || it == ':' || it == '-' || it == ' ' }

        /** the unlit segments behind [text]: every digit (and a minus) is an "8", points and colons stay */
        fun ghost(text: String) = digits(text).map { if (it.isDigit() || it == '-') '8' else it }.joinToString("")

        /** how bright the unlit segments and the glow are; on a big display they would blur the digits */
        fun light(big: Boolean) = if (big) Light(ghost = 0.035f, glow = 0.21f) else Light(ghost = 0.1f, glow = 0.6f)
    }
}
