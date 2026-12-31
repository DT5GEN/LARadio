package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.AudioTimestamp
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.smradio.playback.rec.Recording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A file of [seconds] whose every frame is its own number, [BITE] of them in a packet. The decoder of the tests gives back what it gets. */
@Implements(MediaExtractor::class)
class CountingFile {
    private var at = 0
    @Implementation fun setDataSource(context: Context, uri: Uri, headers: Map<String, String>?) = Unit
    @Implementation fun getTrackCount() = if (mute) 0 else 1
    @Implementation fun getTrackFormat(index: Int): MediaFormat = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 1)
    @Implementation fun selectTrack(index: Int) = Unit
    /** it can only begin at a packet */
    @Implementation fun seekTo(us: Long, mode: Int) { at = (us * RATE / 1_000_000 / BITE).toInt() }
    @Implementation fun readSampleData(into: ByteBuffer, offset: Int): Int {
        if (at * BITE >= seconds * RATE) return -1
        into.clear()
        into.order(ByteOrder.nativeOrder())
        for (i in 0 until BITE) into.putShort(((at * BITE + i) % 30_000).toShort())
        into.flip()
        return BITE * 2
    }
    @Implementation fun getSampleTime() = at * BITE * 1_000_000L / RATE
    @Implementation fun advance(): Boolean { at++; return true }
    @Implementation fun release() = Unit

    companion object { const val RATE = 22_050; const val BITE = 200; var seconds = 20; var mute = false }
}

/** A microphone whose clock is known. */
@Implements(AudioRecord::class)
class TimedRecord {
    @Implementation fun __constructor__(from: Int, rate: Int, channels: Int, encoding: Int, size: Int) { source = from }
    @Implementation fun getState() = AudioRecord.STATE_INITIALIZED
    @Implementation fun getAudioSessionId() = 5
    @Implementation fun startRecording() = Unit
    @Implementation fun read(into: ShortArray, offset: Int, size: Int): Int { for (i in 0 until size) into[offset + i] = 700; return size }
    @Implementation fun stop() = Unit
    @Implementation fun release() = Unit
    @Implementation fun getTimestamp(into: AudioTimestamp, base: Int): Int { into.framePosition = 1_000; into.nanoTime = AT; return AudioRecord.SUCCESS }
    companion object {
        const val AT = 7_000_000_000L
        var source = -1
        @JvmStatic @Implementation fun getMinBufferSize(rate: Int, channels: Int, encoding: Int) = 2_000
    }
}

/** Reading a recording by its places, and what is made of it (D-242, D-248, D-250). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, shadows = [CountingFile::class, TimedRecord::class])
class ClipSoundTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files by lazy { ClipFiles(folder.root) { free } }
    private var free = 1_000_000_000L
    private val paces = mutableMapOf<Boolean, Float>()
    private val maker by lazy {
        ClipMaker(context, files, object : ClipPace { override fun of(own: Boolean) = paces[own] ?: 0.2f; override fun keep(own: Boolean, pace: Float) { paces[own] = pace } })
    }
    private val rec = Recording(id = "1", uri = "content://x/1", fileName = "a.mp3", title = "Song", artist = "Somebody", timeMs = 0, durationSec = 20, sizeBytes = 1)

    @Before fun before() { CountingFile.seconds = 20; CountingFile.mute = false }

    /** the number of the frame of the file that is heard [ms] after the beginning of [pcm] */
    private fun Pcm.number(ms: Long): Int = ShortArray(2).let { read((ms * rate / 1000).toInt(), it, 1); it[0].toInt() }
    private fun near(expected: Long, got: Int) = assertTrue("$expected and $got", kotlin.math.abs(expected * CountingFile.RATE / 1000 % 30_000 - got) <= 2)

    @Test fun `a piece out of the middle begins where it was asked to`() {
        val pcm = PcmReader(context, Uri.parse("content://x/1")).read(ClipRange(5_003, 2_000))!!
        assertEquals(PcmReader.RATE, pcm.rate)
        assertEquals(2_000, pcm.ms)
        near(5_003, pcm.number(0))
        near(6_503, pcm.number(1_500))
    }

    @Test fun `a file without a sound`() {
        CountingFile.mute = true
        assertNull(PcmReader(context, Uri.parse("content://x/1")).read(ClipRange(0, 1_000)))
        assertNull(maker.piece(rec, ClipRange(0, 1_000)) { true })
        assertFalse(maker.listen(rec, ClipRange(12_000, 1_000), { true }) { })
    }

    @Test fun `listened to before all of it is read`() {
        var pcm: Pcm? = null
        assertTrue(maker.listen(rec, ClipRange(12_000, 3_000), { true }) { pcm = it })
        near(13_000, pcm!!.number(1_000))
        assertEquals("soft at its beginning", 0, pcm!!.number(0))
        CountingFile.seconds = 1
        var short: Pcm? = null
        assertTrue(PcmReader(context, Uri.parse("content://x/1")).flow(ClipRange(800, 3_000), { true }) { short = it })
        assertTrue("the file is over early", short!!.ms in 150..210)
    }

    @Test fun `the song is kept while the window is open`() {
        val told = mutableListOf<FloatArray>()
        val loud = maker.loudness(rec, 40, { true }) { told += it }
        assertTrue(told.isNotEmpty())
        assertTrue(loud.all { it > 0 })
        CountingFile.mute = true
        near(9_000, maker.piece(rec, ClipRange(8_000, 4_000)) { true }!!.number(1_000))
        maker.forget()
        assertNull("now it would have to be read", maker.piece(rec, ClipRange(8_000, 4_000)) { true })
    }

    @Test fun `a broadcast of hours is only tried here and there`() {
        CountingFile.seconds = 3_600
        val loud = maker.loudness(rec.copy(durationSec = 3_600), 40, { true }) { }
        // the decoder of the tests keeps a packet of the place before, one of a phone forgets it
        assertTrue(loud.joinToString(), loud.count { it > 0 } >= 20)
    }

    @Test fun `the sound of a short video is silent when it is over`() {
        val own = OwnMedia(Uri.parse("content://v"), photo = false, 720, 1280, durationMs = 2_000, sound = true)
        val pcm = maker.voice(own, 5_000) { true }!!
        assertEquals(5_000, pcm.ms)
        near(500, pcm.number(500))
        assertEquals("it does not begin again", 0, pcm.number(2_500))
        assertEquals(0, pcm.number(4_500))
        CountingFile.mute = true
        assertNull(maker.voice(own, 5_000) { true })
    }

    @Test fun `packed as a sound, and nothing is left behind`() {
        val packed = PackedSound.of(Pcm.silence(PcmReader.RATE, 700))
        assertNotNull(packed.format)
        Mp4Writer.soundOnly(Pcm.silence(PcmReader.RATE, 700), File(folder.root, "a.m4a")) { true }
        File(folder.root, "a.m4a").delete()
        assertNull("not wanted any more", maker.sound(rec, ClipRange(0, 1_000)) { false })
        free = 1_000
        val e = runCatching { maker.sound(rec, ClipRange(0, 1_000)) { true } }.exceptionOrNull() as ClipException
        assertEquals(ClipProblem.SPACE, e.problem)
        assertEquals(emptyList<File>(), folder.root.walk().filter { it.isFile }.toList())
    }

    @Test fun `a short sound is in the memory, for a long one there has to be room on the phone`() {
        assertEquals(1_000, DiskRoom(files).take(1_000).capacity())
        free = 60_000_000
        val e = runCatching { DiskRoom(files).take(10_000_000) }.exceptionOrNull() as ClipException
        assertEquals(ClipProblem.SPACE, e.problem)
    }

    @Test fun `the microphone says when its first word was in the air`() {
        val mic = MicTake(context, SoundRoom.MEMORY)
        mic.start(1_000)
        assertNull("not allowed", mic.stop())
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        mic.start(500)
        Thread.sleep(300)
        val said = mic.stop()!!
        assertEquals("no longer than it was asked for", PcmReader.RATE / 2, said.samples.limit())
        assertEquals(700, said.samples.get(1_000).toInt())
        assertEquals(TimedRecord.AT - 1_000 * 1_000_000_000L / PcmReader.RATE, said.firstNanos, 1_000)
        assertEquals(500_000_000L, said.lastNanos - said.firstNanos, 1_000)
        assertNull("given once", mic.stop())
        assertEquals("with headphones as every camera does", MediaRecorder.AudioSource.CAMCORDER, TimedRecord.source)
        mic.start(100, raw = true)
        Thread.sleep(100)
        assertNotNull(mic.stop())
        assertEquals("the song is to be taken out: nobody may change the sound before", MediaRecorder.AudioSource.VOICE_RECOGNITION, TimedRecord.source)
    }
    private fun assertEquals(a: Long, b: Long, within: Long) = assertTrue("$a and $b", kotlin.math.abs(a - b) <= within)

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun `a photo of one's own`() {
        val file = File(folder.root, "p.png")
        file.outputStream().use { Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertNull("neither a video nor a photo", OwnMedia.look(context, Uri.parse("content://nothing")))
        assertNull(OwnMedia.still(context, OwnMedia(Uri.parse("content://nothing"), false, 10, 10), 100))
        assertNotNull(OwnMedia.picture(context, Uri.fromFile(file), 100))
    }
}
