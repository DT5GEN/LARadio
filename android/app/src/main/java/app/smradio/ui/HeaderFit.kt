package app.smradio.ui

/** Where the top line of a screen goes, in pixels: beside the camera when nothing would lie under it, else below it. */
internal object HeaderFit {
    /** A hole in the screen. */
    data class Cut(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** [top] of the line, the index of the title size, the room the title has, and whether the right part takes a line of its own. */
    data class Place(val top: Int, val size: Int, val titleRoom: Int, val endBelow: Boolean = false)

    /**
     * [titles]: the widths of the title from the biggest size to the smallest; beside the camera the biggest is not
     * used, the line is low there. [start] is the part with "back", [end] what stands at the right (0: nothing).
     * [clock] takes the right corner: the title may stand beside it, what stands at the right goes under it.
     */
    fun place(width: Int, statusBar: Int, inset: Int, cuts: List<Cut>, gap: Int, start: Int, titles: List<Int>, end: Int, clock: Cut? = null): Place {
        if (clock != null && clock.bottom > statusBar) {
            if (end == 0) besideClock(statusBar, inset, cuts, gap, start, titles, clock)?.let { return it }
            return place(width, clock.bottom, inset, cuts, gap, start, titles, end)
        }
        val holes = cuts.filter { it.bottom > statusBar }
        val whole = (width - start - end - if (end > 0) gap else 0).coerceAtLeast(0)
        if (end > 0 && titles.last() > whole) {
            return place(width, statusBar, inset, cuts, gap, start, titles, end = 0).copy(endBelow = true)
        }
        val biggest = titles.indexOfFirst { it <= whole }.let { if (it < 0) titles.lastIndex else it }
        if (holes.isEmpty() && (cuts.isNotEmpty() || inset <= statusBar)) return Place(statusBar, biggest, whole)
        val camera = holes.singleOrNull()
        if (camera != null) {
            val room = camera.left - gap - start
            val size = titles.indices.firstOrNull { it > 0 && titles[it] <= room }
            if (size != null && (end == 0 || end <= width - camera.right - gap)) return Place(statusBar, size, room)
        }
        return Place(maxOf(statusBar, inset, holes.maxOfOrNull { it.bottom } ?: 0), biggest, whole)
    }

    private fun besideClock(top: Int, inset: Int, cuts: List<Cut>, gap: Int, start: Int, titles: List<Int>, clock: Cut): Place? {
        val holes = cuts.filter { it.bottom > top }
        if (holes.size > 1 || cuts.isEmpty() && inset > top) return null
        val room = minOf(clock.left, holes.firstOrNull()?.left ?: clock.left) - gap - start
        val size = titles.indices.firstOrNull { (it > 0 || holes.isEmpty()) && titles[it] <= room } ?: return null
        return Place(top, size, room)
    }
}

/** The first line of the home screen, left of the clock: it is not laid under the camera. */
internal object Tagline {
    /**
     * Which of the looks fits: [widths] are those of the whole line from the biggest size to the smallest, and from
     * [short] on, those of the line without its second part. [clock]: where the clock begins; [height] of the line.
     */
    fun look(widths: List<Int>, short: Int, start: Int, clock: Int, gap: Int, cuts: List<HeaderFit.Cut>, height: Int): Int {
        require(short in 1 until widths.size)
        // a hole over the very beginning is not to be avoided by a smaller line
        val camera = cuts.filter { it.top < height && it.left > start + widths.last() / 2 }.minOfOrNull { it.left - gap }
        val room = minOf(clock - gap, camera ?: clock) - start
        return widths.indexOfFirst { it <= room }.let { if (it < 0) widths.lastIndex else it }
    }
}

/** Where the clock stands in the top line, in pixels: [left] edge; [look]: which of the looks fits, 0 is the whole one. */
internal data class ClockSpot(val left: Int, val look: Int) {
    companion object {
        /**
         * At the right [margin], or left of a camera that is in that corner. [looks]: the widths of the clock from all its
         * signs to the fewest; those are for a narrow screen with big letters, where the camera is in the way.
         */
        fun place(width: Int, margin: Int, gap: Int, cuts: List<HeaderFit.Cut>, height: Int, looks: List<Int>): ClockSpot {
            val holes = cuts.filter { it.top < height }
            for ((look, w) in looks.withIndex()) {
                val edges = listOf(width - margin) + holes.map { it.left - gap }.filter { it - w >= width / 2 }
                val right = edges.firstOrNull { r -> holes.none { it.left < r + gap && r - w < it.right + gap } }
                if (right != null) return ClockSpot(right - w, look)
            }
            return ClockSpot(width - margin - looks.last(), looks.lastIndex)
        }
    }
}

/** Where the name of the radio stands at the left of the line of the clock, in pixels; [look]: 0 the whole one, 1 the short one. */
internal data class BrandSpot(val left: Int, val look: Int) {
    companion object {
        /** From the left [margin], or right of a camera in that corner, up to the next camera or the [clock]; null: none of the [widths] fits. */
        fun place(margin: Int, gap: Int, clock: Int, cuts: List<HeaderFit.Cut>, height: Int, widths: List<Int>): BrandSpot? {
            val holes = cuts.filter { it.top < height }
            val left = holes.filter { it.left < margin + gap }.maxOfOrNull { maxOf(margin, it.right + gap) } ?: margin
            val right = minOf(clock, holes.filter { it.left >= margin + gap }.minOfOrNull { it.left } ?: clock) - gap
            val look = widths.indexOfFirst { left + it <= right }
            return if (look < 0) null else BrandSpot(left, look)
        }
    }
}
