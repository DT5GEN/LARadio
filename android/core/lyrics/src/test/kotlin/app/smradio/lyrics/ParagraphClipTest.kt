package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The piece of a recording that one paragraph of the lyrics covers (lyrics time = recording position + offset). */
class ParagraphClipTest {
    private val lines = listOf(
        LrcLine(10_000, "a"), LrcLine(12_000, "b"), LrcLine(15_000, ""),
        LrcLine(20_000, "c"), LrcLine(23_000, "d"),
    )

    @Test fun `a paragraph plays from its first line to the line after it, a little earlier`() =
        assertEquals(ParagraphClip.Range(9_600, 15_300), ParagraphClip.of(lines, listOf(0, 1), offsetMs = 0, durationMs = 60_000))

    @Test fun `the offset moves the piece in the recording`() =
        assertEquals(ParagraphClip.Range(7_600, 13_300), ParagraphClip.of(lines, listOf(0, 1), offsetMs = 2_000, durationMs = 60_000))

    @Test fun `the last paragraph plays a few seconds after its last line`() =
        assertEquals(ParagraphClip.Range(19_600, 29_000), ParagraphClip.of(lines, listOf(3, 4), offsetMs = 0, durationMs = 60_000))

    @Test fun `the piece never goes past the end of the recording or before its start`() {
        assertEquals(ParagraphClip.Range(19_600, 26_000), ParagraphClip.of(lines, listOf(3, 4), offsetMs = 0, durationMs = 26_000))
        assertEquals(ParagraphClip.Range(0, 3_300), ParagraphClip.of(lines, listOf(0, 1), offsetMs = 12_000, durationMs = 60_000))
    }

    @Test fun `a paragraph outside the recording gives nothing`() =
        assertNull(ParagraphClip.of(lines, listOf(3, 4), offsetMs = 0, durationMs = 15_000))
}
