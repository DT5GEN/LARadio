package app.smradio.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** The watcher beside a radio that loses its stream: what the system reports, second by second (D-214). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OtherAudioWatcherTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val audio = shadowOf(context.getSystemService(AudioManager::class.java))
    private var mode = OtherAudio.Mode.PAUSE

    /** the player as the service shows it; [sounding] while the stream is there, [gathering] while it is looked for */
    private inner class Radio : OtherAudioWatcher.Target {
        var sounding = true
        var gathering = false
        val told = mutableListOf<String>()
        var loudness = 1f
        override val isPlaying get() = sounding
        override val wantsToPlay get() = sounding || gathering
        override fun setVolume(v: Float) { loudness = v }
        override fun pause() { told += "pause"; sounding = false; gathering = false; system(); watcher.soundChanged() }
        override fun play() { told += "play"; watcher.played(); sounding = true; system(); watcher.soundChanged() }

        fun broken() { sounding = false; gathering = true; system(); watcher.soundChanged() }
        fun back() { if (gathering) { gathering = false; sounding = true; system(); watcher.soundChanged() } }
        /** Android silences it for a while: another app has taken the focus and will give it back */
        fun silenced() { sounding = false; system(); watcher.soundChanged() }
        /** the listener presses play */
        fun pressed() { watcher.played(); sounding = true; system(); watcher.soundChanged() }
    }

    private val radio = Radio()
    private val watcher = OtherAudioWatcher(context, Handler(Looper.getMainLooper()), mode = { mode }, player = radio)
    private var video = false

    /** the list of the players that sound now: the radio's own, which is music, and the video */
    private fun system() {
        fun sound(type: Int) = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(type).build()
        audio.setActivePlaybackConfigurationsFor(
            listOfNotNull(
                sound(AudioAttributes.CONTENT_TYPE_MUSIC).takeIf { radio.sounding },
                sound(AudioAttributes.CONTENT_TYPE_MOVIE).takeIf { video },
            ),
            true,
        )
    }

    private fun video(on: Boolean) { video = on; system() }

    private fun recording(on: Boolean) = audio.setActiveRecordingConfigurations(
        if (on) listOf(audio.createActiveRecordingConfiguration(7, MediaRecorder.AudioSource.MIC, "org.telegram.messenger")) else emptyList(),
        true,
    )

    private fun after(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    @Before fun start() { system(); watcher.start(); after(2_000) }
    @After fun stop() = watcher.stop()

    @Test fun `broken stream, recording, then the sound - log 25-12, 21-35`() {
        radio.broken()
        after(1_800)
        recording(true)
        after(300)
        assertEquals("the next try is dropped", listOf("pause"), radio.told)
        radio.back()
        after(79_000)
        assertEquals("silent for the whole message", false, radio.sounding)
        recording(false)
        after(10_000)
        assertEquals(listOf("pause", "play"), radio.told)
    }

    @Test fun `broken stream, a video, then the sound - every mode`() {
        for ((m, volume, told) in listOf(
            Triple(OtherAudio.Mode.PAUSE, 1f, listOf("pause", "play")), Triple(OtherAudio.Mode.DUCK, 0.2f, emptyList()),
            Triple(OtherAudio.Mode.DUCK_QUIET, 0.1f, emptyList()), Triple(OtherAudio.Mode.OFF, 1f, emptyList()),
        )) {
            mode = m
            radio.told.clear()
            radio.broken()
            after(500)
            video(true)
            after(1_000)
            radio.back()
            after(5_000)
            assertEquals("$m", volume, radio.loudness, 0.001f)
            assertEquals("$m", m != OtherAudio.Mode.PAUSE, radio.sounding)
            video(false)
            after(5_000)
            assertEquals("$m", told, radio.told)
            assertEquals("$m", 1f, radio.loudness, 0.001f)
            assertEquals("$m", true, radio.sounding)
        }
    }

    @Test fun `silenced by Android for a while - no command of ours, and the radio is there once`() {
        // a lost focus that comes back: play is still asked for, but the radio does not gather anything
        radio.sounding = false
        system(); watcher.soundChanged()
        recording(true)
        after(5_000)
        recording(false)
        after(5_000)
        assertEquals(emptyList<String>(), radio.told)
    }

    @Test fun `the focus comes back in the middle of the recording - paused at once, back once`() {
        radio.sounding = false
        system(); watcher.soundChanged()
        recording(true)
        after(5_000)
        radio.sounding = true
        system(); watcher.soundChanged()
        after(50)
        assertEquals(listOf("pause"), radio.told)
        recording(false)
        after(5_000)
        assertEquals(listOf("pause", "play"), radio.told)
    }

    @Test fun `play pressed during the recording stays`() {
        radio.sounding = false
        system(); watcher.soundChanged()
        recording(true)
        after(3_000)
        radio.pressed()
        after(30_000)
        assertEquals(emptyList<String>(), radio.told)
        recording(false)
        after(5_000)
        assertEquals(true, radio.sounding)
        assertEquals(emptyList<String>(), radio.told)
    }

    // Meant so (INBOX of 26.12): during a voice message the listener may let the other person hear the song. The way: the
    // radio pauses for the mic, play is pressed in the shade, on a headset or in the app, and it plays to the end and after.

    private fun plays(what: String) {
        assertEquals(what, true, radio.sounding)
        assertEquals(what, 1f, radio.loudness, 0.001f)
    }

    /** ...then the recording ends, and the next one pauses again. */
    private fun throughTheRecordingAndAfter() {
        radio.told.clear()
        after(60_000)
        plays("during the recording")
        recording(false)
        after(30_000)
        plays("after it")
        assertEquals("the app did nothing", emptyList<String>(), radio.told)
        recording(true)
        after(1_000)
        assertEquals("the next recording pauses again", listOf("pause"), radio.told)
        recording(false)
        after(1_000)
        assertEquals(listOf("pause", "play"), radio.told)
    }

    @Test fun `paused for the mic, play pressed - it plays through the recording and after it, in every mode`() {
        for (m in OtherAudio.Mode.entries - OtherAudio.Mode.OFF) {
            mode = m
            radio.told.clear()
            recording(true)
            after(1_000)
            assertEquals("$m", listOf("pause"), radio.told)
            radio.pressed()
            throughTheRecordingAndAfter()
            after(5_000)
        }
    }

    @Test fun `silenced by Android and then recorded - the first press is enough`() {
        radio.silenced()
        recording(true)
        after(3_000)
        radio.pressed()
        throughTheRecordingAndAfter()
    }

    @Test fun `a sound of the recording app itself does not stop it either`() {
        recording(true)
        after(1_000)
        radio.pressed()
        after(2_000)
        video(true)
        after(2_000)
        plays("with the sound")
        video(false)
        throughTheRecordingAndAfter()
    }

    @Test fun `the app going on by itself is no press of the listener`() {
        radio.sounding = false
        system(); watcher.soundChanged()
        recording(true)
        after(3_000)
        watcher.byItself { radio.pressed() }
        after(1_000)
        assertEquals(listOf("pause"), radio.told)
    }

    @Test fun `the own second sound of the app is not another app`() {
        // a piece of a song is listened to while the radio is muted for a recording (D-242)
        OwnSound.active = true
        try {
            val music = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            audio.setActivePlaybackConfigurationsFor(listOf(music, music), true)
            after(2_000)
            assertEquals(emptyList<String>(), radio.told)
        } finally { OwnSound.active = false }
    }
}
