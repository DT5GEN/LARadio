package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What of the video is seen on a phone that lies on its side (D-270). */
class ClipSightTest {
    private val scenes = ClipLook.entries.flatMap { look -> listOf(false, true).map { ClipScene(look, words = it) } }
    private val places = listOf(360f to 320f, 587f to 412f, 500f to 360f, 300f to 600f)

    @Test fun `the whole video is seen whole and in the middle`() {
        for (s in scenes) for ((w, h) in places) {
            val a = ClipSight.of(s, w, h, close = false)
            assertTrue("$a", a.left <= 0.01f && a.top <= 0.01f && a.right >= 107.99f && a.bottom >= 191.99f)
            assertEquals(54f, (a.left + a.right) / 2, 0.01f)
            assertEquals(96f, (a.top + a.bottom) / 2, 0.01f)
        }
    }

    @Test fun `close the lit frame is whole, with the words in it, and bigger`() {
        for (s in scenes) for ((w, h) in places) {
            val a = ClipSight.of(s, w, h, close = true)
            val frame = s.frame ?: s.panel!!
            val at = "${s.look} words ${s.lines != null} $w x $h: $a"
            for (part in listOfNotNull(frame, s.window, s.lines)) assertTrue("$at, $part", a.left <= part.left && a.right >= part.right && a.top <= part.top && a.bottom >= part.bottom)
            assertTrue(at, a.height <= ClipSight.of(s, w, h, close = false).height + 0.01f)
        }
        // on a usual phone the wide frame is more than twice as big
        val s = ClipScene(ClipLook.WIDE)
        assertTrue(ClipSight.of(s, 587f, 412f, close = true).height * 2 < ClipSight.of(s, 587f, 412f, close = false).height)
    }

    @Test fun `nothing is stretched, and there is no black where there could be a picture`() {
        for (s in scenes) for (close in listOf(false, true)) for ((w, h) in places) {
            val a = ClipSight.of(s, w, h, close)
            assertEquals(w / h, a.width / a.height, 0.001f)
            if (a.height < ClipScene.HEIGHT) assertTrue("$a", a.top >= 0f && a.bottom <= ClipScene.HEIGHT + 0.01f)
        }
    }

    @Test fun `a place without a size is no place`() = assertEquals(ClipSight.WHOLE, ClipSight.of(scenes[0], 0f, 10f, true))
}
