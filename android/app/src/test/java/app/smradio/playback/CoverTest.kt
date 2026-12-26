package app.smradio.playback

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.BitmapLoader
import androidx.test.core.app.ApplicationProvider
import app.smradio.data.Station
import app.smradio.playback.rec.Recording
import app.smradio.ui.UiPalette
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** Everything that plays has a cover of ours; without one Samsung paints the notification in colours of its own. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class CoverTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val station = Station(id = "krrl", name = "Real 92.3", frequency = "92.3 FM")
    private fun recording(stationId: String?) = Recording(id = "7", uri = "content://7", fileName = "7.mp3", title = "Song", stationId = stationId, stationName = "Real", timeMs = 1, sizeBytes = 1, durationSec = 200)

    private val nothing = object : BitmapLoader {
        override fun supportsMimeType(mimeType: String) = false
        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = error("not ours")
        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = error("not ours: $uri")
    }

    private fun cover(item: MediaItem, find: (String) -> Station? = { id -> station.takeIf { it.id == id } }): Bitmap =
        RetroArtworkLoader(context, nothing, find).loadBitmap(item.mediaMetadata.artworkUri!!).get(20, TimeUnit.SECONDS)

    @Test fun `every kind of item that plays has the address of a cover, and it is drawn`() {
        val p = UiPalette.GREEN
        val items = mapOf(
            "a station" to PlayRequest.Entry.Radio(station, "http://a").toMediaItem(p),
            "its other stream" to station.toMediaItem("http://b", p),
            "a station of the library" to station.toMediaItem(null, p),
            "a recording" to PlayRequest.Entry.Saved(recording("krrl")).toMediaItem(p),
            "a recording of a forgotten station" to recording("gone").toMediaItem(p),
            "a recording of no station" to recording(null).toMediaItem(p),
        )
        for ((what, item) in items) {
            assertEquals(what, RetroArtwork.SCHEME, item.mediaMetadata.artworkUri?.scheme)
            assertFalse(what, cover(item).sameAs(RetroArtwork.plain(p)))
        }
        assertTrue("another stream keeps the cover", cover(items.getValue("a station")).sameAs(cover(items.getValue("its other stream"))))
    }

    @Test fun `a recording does not look like the live station, another colour is another cover`() {
        val live = station.toMediaItem("http://a", UiPalette.GREEN)
        val saved = recording("krrl").toMediaItem(UiPalette.GREEN)
        assertNotEquals(live.mediaMetadata.artworkUri, saved.mediaMetadata.artworkUri)
        assertFalse(cover(live).sameAs(cover(saved)))
        assertNotEquals(saved.mediaMetadata.artworkUri, recording("krrl").toMediaItem(UiPalette.AMBER).mediaMetadata.artworkUri)
    }

    @Test fun `a cover that cannot be drawn is a plain plate in the colours of the interface`() {
        val broken = cover(recording("krrl").toMediaItem(UiPalette.AMBER)) { error("no catalog") }
        assertTrue(broken.sameAs(RetroArtwork.plain(UiPalette.AMBER)))
        assertEquals(UiPalette.AMBER.bg.toInt(), broken.getPixel(200, 201))
    }
}
