package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFitTest {
    private val square = Area(0f, 0f, 10f, 10f)

    @Test fun `the frame is chosen by the video`() {
        assertEquals(ClipLook.TALL, VideoFit.lookOf(1080, 1920))
        assertEquals(ClipLook.WIDE, VideoFit.lookOf(1920, 1080))
        assertEquals("a square one goes into the upright frame", ClipLook.TALL, VideoFit.lookOf(1000, 1000))
    }

    @Test fun `what does not fit is cut off evenly`() {
        assertEquals(Area(0.25f, 0f, 0.75f, 1f), VideoFit.part(200, 100, square))
        assertEquals(Area(0f, 0.25f, 1f, 0.75f), VideoFit.part(100, 200, square))
        assertEquals(Area(0f, 0f, 1f, 1f), VideoFit.part(100, 100, square))
        assertEquals("nothing is known of it", Area(0f, 0f, 1f, 1f), VideoFit.part(0, 0, square))
    }

    @Test fun `moved to the edge and no further`() {
        assertEquals(Area(0f, 0f, 0.5f, 1f), VideoFit.part(200, 100, square, Shift(-1f)))
        assertEquals(Area(0.5f, 0f, 1f, 1f), VideoFit.part(200, 100, square, Shift(1f)))
    }

    @Test fun `the picture goes with the finger`() {
        // half of the video is seen: a finger over the half of the window moves it by a quarter of the video
        assertEquals(Shift(-1f, 0f), VideoFit.dragged(Shift(), 0.5f, 0.4f, 200, 100, square))
        assertEquals(Shift(0.5f, 0f), VideoFit.dragged(Shift(), -0.25f, 0f, 200, 100, square))
        assertEquals(Shift(0f, 1f), VideoFit.dragged(Shift(), 0f, -7f, 100, 200, square))
        assertEquals("nothing to move", Shift(), VideoFit.dragged(Shift(), 1f, 1f, 100, 100, square))
    }
}
