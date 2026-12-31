package app.smradio.clip

/** The looks of a video: the two of every day, those of the New Year (D-258) and those with a car (D-259). [sample]: the second that is shown in the window; the names are kept on the phone. */
enum class ClipTheme(/** something falls and shines in it */ val festive: Boolean, val sample: Float = 0f, val car: ClipCar? = null) {
    SUNSET(false), NIGHT(false), PIER(true, 1.9f), DISCO(true, 1.9f), SNOW(true, 1.9f),
    // the sleigh and the fireworks are where they are at 1.9, and the roof is white already
    DRIFT(true, 21.9f, ClipCar.DRIFT), ROOX(true, 21.9f, ClipCar.ROOX), DELICA(true, 21.9f, ClipCar.DELICA);

    /** the look whose drawings the car stands in */
    val ground: ClipTheme get() = when (car) { ClipCar.DRIFT -> DISCO; ClipCar.ROOX -> PIER; ClipCar.DELICA -> SNOW; null -> this }

    companion object {
        /** From the first of December to the middle of January the looks of the feast are the first to choose from; the cars are always in the middle. */
        fun order(month: Int, day: Int): List<ClipTheme> {
            val feast = month == 12 || month == 1 && day <= 15
            return entries.sortedBy { if (it.car != null) 1 else if (it.festive == feast) 0 else 2 }
        }

        /** The choice that was kept; before there were looks it was only [night] or not. */
        fun of(name: String?, night: Boolean = false): ClipTheme = entries.find { it.name == name } ?: if (night) NIGHT else SUNSET
    }
}
