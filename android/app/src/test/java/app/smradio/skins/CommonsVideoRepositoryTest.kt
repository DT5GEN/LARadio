package app.smradio.skins

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/** The videos of the places: the list is asked for once a week, and the player cannot touch the sound of the radio. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CommonsVideoRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var asked = 0
    private var offline = false
    private var body = answer()
    private var now = 1_000_000L

    private fun answer() = LaVideos.clips.map { it.fileTitle }.distinct().joinToString(",", """{"query":{"pages":[""", "]}}") {
        """{"title":"File:$it","videoinfo":[{"descriptionurl":"https://c/$it","derivatives":[{"src":"https://u/$it","type":"video/webm; codecs=\"vp9\"","height":480}],
            "extmetadata":{"Artist":{"value":"Ann"},"LicenseShortName":{"value":"CC BY 3.0"}}}]}"""
    }

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        asked++
        if (offline) throw IOException("offline")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("-")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private fun repository() = CommonsVideoRepository(app, http, unmetered = { true }) { now }

    private fun known(r: CommonsVideoRepository = repository()) = runBlocking { r.known() }

    @After fun clean() { File(app.filesDir, "skins").deleteRecursively() }

    @Test fun `the list is asked for once and kept between launches`() {
        assertEquals(LaVideos.clips.size, known().size)
        assertEquals(LaVideos.clips.size, known().size)
        assertEquals(LaVideos.clips.size, repository().saved().size)
        assertEquals(1, asked)
    }

    @Test fun `a week later it is asked for again, without the network the old one serves`() {
        known()
        now += 8 * 24 * 3_600_000L
        offline = true
        assertEquals(LaVideos.clips.size, known().size)
        assertEquals(2, asked)
    }

    @Test fun `a sign-in page is not kept as the list`() {
        body = "<html>sign in</html>"
        assertTrue(runCatching { known() }.exceptionOrNull() is IOException)
        assertTrue(repository().saved().isEmpty())
    }

    @Test fun `the player has no sound at all and plays the clip in a circle`() {
        val video = known().first { it.clip.startSec > 0 }
        val player = VideoPlayers(app, http).create(video)
        try {
            assertEquals(listOf(C.TRACK_TYPE_VIDEO), (0 until player.rendererCount).map(player::getRendererType))
            assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
            val clipping = player.currentMediaItem!!.clippingConfiguration
            assertEquals(video.clip.startSec * 1000L, clipping.startPositionMs)
            assertEquals(video.clip.endSec * 1000L, clipping.endPositionMs)
        } finally {
            player.release()
        }
    }
}
