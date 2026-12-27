package app.smradio.ui

import androidx.compose.ui.test.performClick
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Column
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import app.smradio.skins.HeaderPhoto
import app.smradio.skins.HeaderSkin
import app.smradio.skins.HeaderVideo
import app.smradio.skins.LoadedPhoto
import app.smradio.skins.VideoClip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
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
        compose.setContent { HomeHeader({}, {}, {}, header = HeaderSkinUi(HeaderSkin.POLAROID, shown = shown)) }
        compose.waitUntil(5_000) { count("Pier") == 1 }
        assertEquals(0, count("Canals"))
    }

    // D-227: the photos of another country take the place of those before, nothing is empty in between
    @Test fun `other photos come softly over those before`() {
        var shown by mutableStateOf(listOf(photo("Pier", onDisk = true)))
        compose.setContent { HomeHeader({}, {}, {}, header = HeaderSkinUi(HeaderSkin.POLAROID, shown = shown)) }
        compose.waitUntil(5_000) { count("Pier") == 1 }
        compose.mainClock.autoAdvance = false
        shown = listOf(photo("Rhine", onDisk = true))
        val end = System.currentTimeMillis() + 5_000
        while (count("Rhine") == 0 && System.currentTimeMillis() < end) {
            assertEquals("until the new one is ready the old one is there", 1, count("Pier"))
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(5)
        }
        assertEquals("both while they change", 1, count("Pier"))
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(0, count("Pier"))
        assertEquals(1, count("Rhine"))
    }

    @Test fun `the settings offer whose photos to show`() {
        val chosen = mutableListOf<Boolean>()
        compose.setContent { Column { HeaderSkinSettings(HeaderSkinUi(HeaderSkin.COLLAGE), {}, chosen::add) } }
        compose.onNodeWithText("Лос-Анджелес").performClick()
        compose.onNodeWithText("Страна, которую слушаю").performClick()
        assertEquals(listOf(false, true), chosen)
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

    // lying, the card was taller than the screen: the place, the heart and the author were cut off (the phone, 20.12)
    @Test
    @Config(qualifiers = "ru-w891dp-h411dp-land")
    fun `on a lying phone the whole card is seen`() {
        compose.setContent { PhotoViewer(PhotoView(photo("Canals", onDisk = true)), emptySet(), {}, {}) }
        compose.waitUntil(5_000) { count("Canals") == 1 }
        val screen = compose.onRoot().fetchSemanticsNode().size
        val frame = compose.onNodeWithTag(PHOTO_FRAME, useUnmergedTree = true).fetchSemanticsNode()
        val author = compose.onNodeWithText("Someone · CC0", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("${frame.positionInRoot} ${frame.size} in $screen", frame.positionInRoot.y > 0 && frame.size.height > screen.height / 2)
        assertEquals(40f / 30, frame.size.width.toFloat() / frame.size.height, 0.02f)
        assertTrue("${author.positionInRoot} ${author.size} in $screen", author.size.height > 0 && author.positionInRoot.y + author.size.height < screen.height)
    }

    private val video = HeaderVideo(VideoClip("v.webm", "Waves", setOf("Canals"), 0, 10), "https://u/v", "https://c/v", "Ann", "CC BY 3.0")

    /** Opens the photo with [video]; the returned function tells the screen that the video is on (or failed). */
    private fun openWithVideo(): (Boolean) -> Unit {
        var tell: (Boolean) -> Unit = {}
        val view = PhotoView(photo("Canals", onDisk = true), video = video)
        compose.setContent { PhotoViewer(view, emptySet(), {}, {}, videoLayer = { _, onPlaying -> tell = onPlaying }) }
        compose.waitUntil(5_000) { count("Canals") == 1 }
        return { on -> compose.runOnIdle { tell(on) } }
    }

    @Test fun `until the video plays the photo keeps its own caption`() {
        openWithVideo()
        compose.onNodeWithText("Someone · CC0").assertExists()
        assertEquals(0, count("Waves"))
    }

    @Test fun `while the video plays its author and licence are named`() {
        val playing = openWithVideo()
        playing(true)
        compose.onNodeWithText("▶ Waves").assertExists()
        compose.onNodeWithText("Ann · CC BY 3.0").assertExists()
        playing(false)
        compose.onNodeWithText("Someone · CC0").assertExists()
    }
}
