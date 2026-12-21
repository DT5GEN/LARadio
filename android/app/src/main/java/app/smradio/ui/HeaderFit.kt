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
     */
    fun place(width: Int, statusBar: Int, inset: Int, cuts: List<Cut>, gap: Int, start: Int, titles: List<Int>, end: Int): Place {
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
}
