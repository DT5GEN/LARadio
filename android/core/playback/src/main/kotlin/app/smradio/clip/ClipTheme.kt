package app.smradio.clip

/** The looks of a video: the two of every day, and those of the New Year (D-258). [sample]: the second that is shown in the window. */
enum class ClipTheme(val festive: Boolean, val sample: Float = 0f) {
    SUNSET(false), NIGHT(false), PIER(true, 1.9f), DISCO(true, 1.9f), SNOW(true, 1.9f);

    companion object {
        /** From the first of December to the middle of January the looks of the feast are the first to choose from. */
        fun order(month: Int, day: Int): List<ClipTheme> = if (month == 12 || month == 1 && day <= 15) entries.sortedBy { !it.festive } else entries

        /** The choice that was kept; before there were looks it was only [night] or not. */
        fun of(name: String?, night: Boolean = false): ClipTheme = entries.find { it.name == name } ?: if (night) NIGHT else SUNSET
    }
}
