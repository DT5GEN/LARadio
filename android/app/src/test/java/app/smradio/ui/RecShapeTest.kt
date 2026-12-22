package app.smradio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The REC button: the corners of the others at rest, the cut corners of a stop sign while it records. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class RecShapeTest {
    private fun inside(progress: Float, at: Offset): Boolean {
        val o = recShape { progress }.createOutline(Size(60f, 32f), LayoutDirection.Ltr, Density(1f)) as Outline.Generic
        val region = android.graphics.Region()
        region.setPath(o.path.asAndroidPath(), android.graphics.Region(0, 0, 60, 32))
        return region.contains(at.x.toInt(), at.y.toInt())
    }

    @Test fun `at rest it fills its place up to the round corners`() {
        assertTrue(inside(0f, Offset(4f, 4f)))
        assertFalse(inside(0f, Offset(0f, 0f)))
    }

    @Test fun `recording it has cut corners`() {
        assertFalse(inside(1f, Offset(3f, 3f)))
        assertTrue(inside(1f, Offset(30f, 1f)) && inside(1f, Offset(1f, 16f)))
    }

    @Test fun `on the way it is not lopsided`() {
        for (p in listOf(0.2f, 0.5f, 0.8f)) for (x in 0..8) for (y in 0..8) {
            val at = inside(p, Offset(x.toFloat(), y.toFloat()))
            val near = (-1..1).any { inside(p, Offset(59f - x + it, y.toFloat())) == at }
            assertTrue("$p: $x $y", near)
        }
    }

    // while the phone turns, the button may get no height at all, or just a few pixels (the phone, 23.12)
    @Test fun `it can be drawn at any size`() {
        val sides = listOf(0f, 0.01f, 0.5f, 1f, 2f, 5f, 9.372583f, 10f, 16f, 28f, 90f, 200f, 1_000f)
        for (density in listOf(1f, 2.8125f, 3.75f)) for (w in sides) for (h in sides) for (p in listOf(0f, 0.5f, 1f)) {
            val size = Size(w, h)
            val bounds = try {
                recShape { p }.createOutline(size, LayoutDirection.Ltr, Density(density)).bounds
            } catch (e: IllegalArgumentException) {
                throw AssertionError("$size, density $density, progress $p", e)
            }
            assertTrue("$size $p: $bounds", bounds.left >= -0.6f && bounds.top >= -0.6f && bounds.right <= w + 0.6f && bounds.bottom <= h + 0.6f)
        }
    }

    @Test fun `the same button goes down to nothing and comes back`() {
        val shape = recShape { 1f }
        for (h in listOf(32f, 0f, 3f, 0f, 32f)) shape.createOutline(Size(60f, h), LayoutDirection.Ltr, Density(1f))
        val o = shape.createOutline(Size(60f, 32f), LayoutDirection.Ltr, Density(1f)) as Outline.Generic
        assertTrue(o.path.getBounds().height > 31f)
    }
}
