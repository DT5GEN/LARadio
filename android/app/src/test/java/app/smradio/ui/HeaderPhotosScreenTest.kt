package app.smradio.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import app.smradio.skins.HeaderPhoto
import app.smradio.skins.HeaderSkin
import app.smradio.skins.LoadedPhoto
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A polaroid is drawn with its picture or not at all: no empty frames with a caption (the phone, 19.12). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeaderPhotosScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private fun photo(name: String, onDisk: Boolean): LoadedPhoto {
        val file = File(temp.root, "$name.jpg")
        if (onDisk) file.outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }
        return LoadedPhoto(HeaderPhoto(name, name, "u", "p", "Someone", "CC0"), file.path)
    }

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    @Test fun `a polaroid whose file is gone is not drawn`() {
        val shown = listOf(photo("Pier", onDisk = true), photo("Canals", onDisk = false))
        compose.setContent { HomeHeader({}, {}, {}, {}, header = HeaderSkinUi(HeaderSkin.POLAROID, shown = shown)) }
        compose.waitUntil(5_000) { count("Pier") == 1 }
        assertEquals(0, count("Canals"))
    }

    @Test fun `the big polaroid waits for a picture`() {
        compose.setContent { PhotoViewer(PhotoView(photo("Canals", onDisk = false)), emptySet(), {}, {}) }
        compose.waitForIdle()
        assertEquals(0, count("Canals"))
    }

    @Test fun `the big polaroid shows the big copy when the small one is gone`() {
        val big = photo("big", onDisk = true).path
        compose.setContent { PhotoViewer(PhotoView(photo("Canals", onDisk = false), big), emptySet(), {}, {}) }
        compose.waitUntil(5_000) { count("Canals") == 1 }
        compose.onNodeWithText("Someone · CC0").assertExists()
    }

    @Test fun `the big photo stays inside its frame while it moves`() {
        val big = photo("big", onDisk = true).path
        compose.setContent { PhotoViewer(PhotoView(photo("Canals", onDisk = true), big), emptySet(), {}, {}) }
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Canals").fetchSemanticsNodes().isNotEmpty() }
        val frame = compose.onNodeWithTag(PHOTO_FRAME, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val image = compose.onNodeWithContentDescription("Canals", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(frame, image)
    }
}
