package app.smradio.ui

import app.smradio.clip.ClipLook
import app.smradio.clip.ClipScene

/**
 * Where the picture and the slider of the volume stand on the screen of the filming, in dp (D-247). The slider takes the
 * room that is free: between the frame and what lies at the bottom.
 */
internal class FilmPlaces(
    /** the picture: its width, its left and top edges */
    val wide: Float, val left: Float, val top: Float,
    /** the slider as it answers to a finger; it stands on the right, under the thumb */
    val sliderLeft: Float, val sliderWidth: Float, val sliderTop: Float, val sliderHeight: Float,
    /** no room for the name of the panel */
    val tight: Boolean,
) {
    val unit: Float get() = wide / ClipScene.WIDTH

    companion object {
        /** the finger leads it without looking */
        private const val TOUCH = 66f
        /** what is drawn of it */
        const val COLUMN = 40f
        /** so near to the edge of the screen a finger would mean "back" */
        const val AWAY = 12f
        /** the cross that closes the screen, in the right top corner */
        private const val CROSS = 57f
        /** the way of the knob ends so far from both ends of the column: the note and the per cents stand there */
        const val EDGE = 34f
        /** a shorter way is hard to lead */
        const val WAY = 200f
        private const val GAP = 8f
        /** the system takes a swipe from the bottom edge for itself */
        private const val SWIPE = 40f
        /** the panel of the volume without its name, and the name with letters of the usual size */
        private const val PANEL = 126f
        private const val NAME = 22f

        /** [below]: how high is what lies at the bottom; [slider]: it is on the screen now; [covered]: how high is the panel of what is ready. */
        fun of(width: Float, height: Float, scene: ClipScene, below: Float, letters: Float, slider: Boolean, covered: Float = 0f): FilmPlaces {
            val wide = minOf(width, height * ClipScene.WIDTH / ClipScene.HEIGHT)
            val unit = wide / ClipScene.WIDTH
            val left = (width - wide) / 2
            val middle = (height - unit * ClipScene.HEIGHT) / 2
            // the words are beside the picture then, and so is the slider
            fun with(center: Float, top: Float, from: Float, high: Float, tight: Boolean): FilmPlaces {
                val c = minOf(center, width - AWAY - COLUMN / 2)
                val touch = (2 * (width - c)).coerceAtMost(TOUCH)
                return FilmPlaces(wide, left, top, c - touch / 2, touch, from, high, tight)
            }
            if (width > height) {
                // near the edge of the screen, but beside the cross and not over the picture
                val center = maxOf(width - CROSS - TOUCH / 2, left + wide + minOf(left / 2, TOUCH / 2 + GAP))
                val from = if (center + TOUCH / 2 > width - CROSS) CROSS + GAP else height * 0.1f
                return with(center, middle, from, height * 0.9f - from, height < 300)
            }

            val frame = scene.frame ?: return with(width, middle, middle, WAY + 2 * EDGE, false)
            if (covered > 0) {
                // the lines of the song stay above the panel, or it would not be seen what the buttons do; the frame stays on the screen
                val free = height - covered - GAP - maxOf(scene.lines?.bottom ?: 0f, scene.window?.bottom ?: 0f) * unit
                return with(width, minOf(middle, free).coerceAtLeast(-frame.top * unit), middle, WAY + 2 * EDGE, false)
            }
            val wanted = WAY + 2 * EDGE
            val end = height - maxOf(below, SWIPE) - GAP
            if (scene.look == ClipLook.WIDE) {
                val under = frame.bottom * unit + GAP
                val short = (under + middle + wanted - end).coerceAtLeast(0f)
                // first the picture goes up over the black, then the slider is shorter
                val top = if (slider) middle - minOf(short, middle) else middle
                val from = top + under
                return with(left + wide - TOUCH / 2, top, from, (end - from).coerceIn(2 * EDGE + 20, MOST), height - PANEL - NAME * letters - GAP - under < wanted)
            }
            // beside the upright frame there is room along all of it
            val edge = left + frame.right * unit
            val high = minOf(end - middle - frame.top * unit, maxOf(92 * unit, wanted))
            val from = minOf(middle + 50 * unit, end - high)
            return with(edge + minOf((width - edge) / 2, 40f), middle, from, high, false)
        }
        private const val MOST = 340f
    }
}
