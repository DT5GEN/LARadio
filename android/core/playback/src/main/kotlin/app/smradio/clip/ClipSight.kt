package app.smradio.clip

/**
 * What is seen of the video in a place of another shape, in the units of [ClipScene] (D-270). The video is always the same;
 * where the place is wider or higher than what is seen, the area goes over the edges of the video: nothing is there.
 */
object ClipSight {
    val WHOLE = Area(0f, 0f, ClipScene.WIDTH, ClipScene.HEIGHT)
    /** around the lit frame, so that it does not end at the very edge */
    private const val AROUND = 2f

    /** In a place of [width] by [height] of any measure; [close]: the lit frame with what is in it, as big as it gets, otherwise all of the video. */
    fun of(scene: ClipScene, width: Float, height: Float, close: Boolean): Area {
        if (width <= 0 || height <= 0) return WHOLE
        val frame = scene.frame ?: scene.panel!!
        val high = if (close) frame.height + 2 * AROUND else ClipScene.HEIGHT
        // nothing at the sides is cut off: the frame is nearly as wide as the video
        val unit = minOf(width / ClipScene.WIDTH, height / high)
        val w = width / unit
        val h = height / unit
        val left = (ClipScene.WIDTH - w) / 2
        val top = if (h >= ClipScene.HEIGHT) (ClipScene.HEIGHT - h) / 2 else ((frame.top + frame.bottom - h) / 2).coerceIn(0f, ClipScene.HEIGHT - h)
        return Area(left, top, left + w, top + h)
    }
}
