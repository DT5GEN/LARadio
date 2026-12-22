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

    @Test fun `on the way it is in between`() = assertTrue(inside(0.5f, Offset(30f, 16f)))
}
