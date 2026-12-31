package app.smradio.share

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What is sent goes to the window of the phone with every app in it, whatever is installed (D-241). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SendingTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val one = "content://media/1".toUri()
    private val two = "content://media/2".toUri()

    private fun inside(chooser: Intent): Intent = requireNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
    private fun sent(): Intent = shadowOf(app).nextStartedActivity

    private fun install(name: String) {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = name })
        val screen = ComponentName(name, "$name.Share")
        shadowOf(app.packageManager).addActivityIfNotPresent(screen)
        shadowOf(app.packageManager).addIntentFilterForActivity(screen, IntentFilter(Intent.ACTION_SEND).apply { addDataType("audio/*"); addCategory(Intent.CATEGORY_DEFAULT) })
    }

    @Test fun `the exact kind of one file, and of several alike`() {
        assertEquals("audio/mpeg", Sending.typeOf(listOf("a.mp3")))
        assertEquals("audio/mp4", Sending.typeOf(listOf("a.m4a", "b.M4A")))
        assertEquals("audio/*", Sending.typeOf(listOf("a.mp3", "b.m4a")))
        assertEquals("audio/*", Sending.typeOf(listOf("a.unknown")))
        assertEquals("video/mp4", Sending.typeOf(listOf("clip.mp4")))
    }

    @Test fun `the window of the phone opens without Telegram`() {
        assertNull(Sending.open(app, listOf(one), "audio/mpeg"))
        val chooser = sent()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = inside(chooser)
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("audio/mpeg", send.type)
        assertEquals(one, IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
    }

    @Test fun `Telegram is one of the apps, not the only one`() {
        install("org.telegram.messenger")
        install("com.whatsapp")
        assertNull(Sending.open(app, listOf(one), "audio/mp4"))
        val chooser = sent()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertNull("nobody is chosen for the listener", inside(chooser).`package`)
        assertNull("nobody stands there twice", chooser.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS))
    }

    @Test fun `several files go together, each may be read`() {
        assertNull(Sending.open(app, listOf(one, two), "audio/*"))
        val send = inside(sent())
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        assertEquals(listOf(one, two), IntentCompat.getParcelableArrayListExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals(2, send.clipData?.itemCount)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
