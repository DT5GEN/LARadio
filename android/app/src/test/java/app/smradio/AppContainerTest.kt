package app.smradio

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.smradio.lyrics.SavedFirstLyrics
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The parts of the app are put together without the network and without starting anything. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppContainerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `the parts are made and share what they must share`() {
        val c = AppContainer(app)
        assertTrue(c.songs.lyrics is SavedFirstLyrics)
        assertSame(c.songs.lyricsQuickSave, c.songs.lyricsQuickSave)
        assertSame(c.network.http, c.network.proxy.base)
        assertTrue(c.debugHeader().startsWith("Приложение: $APP_VERSION"))
    }

    @Test fun `the texts found before move out of the cache`() {
        File(app.cacheDir, "lyrics").apply { mkdirs() }.resolve("old.json").writeText("{}")
        AppContainer(app)
        assertTrue(File(app.noBackupFilesDir, "lyrics/old.json").isFile)
    }
}
