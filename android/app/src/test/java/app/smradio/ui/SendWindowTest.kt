package app.smradio.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.smradio.R
import app.smradio.clip.ClipEar
import app.smradio.clip.ClipException
import app.smradio.clip.ClipFiles
import app.smradio.clip.ClipGrip
import app.smradio.clip.ClipLook
import app.smradio.clip.ClipOrder
import app.smradio.clip.ClipProblem
import app.smradio.clip.ClipRange
import app.smradio.clip.ClipSound
import app.smradio.clip.ClipTheme
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWords
import app.smradio.clip.ClipWorks
import app.smradio.clip.MyCar
import app.smradio.clip.OwnMedia
import app.smradio.clip.Pcm
import app.smradio.clip.Spot
import app.smradio.playback.rec.Recording
import app.smradio.text.Language
import app.smradio.text.speaking
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** What the window "send" shows and what its buttons and its bar do (D-242, D-248, D-250). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h1200dp-mdpi")
class SendWindowTest {
    @get:Rule(order = 0) val zone = SameZone()
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val rec = Recording(id = "1", uri = "content://x/1", fileName = "a.m4a", title = "Song", artist = "Somebody", timeMs = 0, durationSec = 300, sizeBytes = 1)
    private val files by lazy { ClipFiles(folder.root) { 1_000_000_000 } }
    private var problem: ClipProblem? = null

    private inner class Works : ClipWorks {
        override fun loudness(rec: Recording, columns: Int, alive: () -> Boolean, onPart: (FloatArray) -> Unit) = FloatArray(columns) { 0.5f }
        override fun piece(rec: Recording, range: ClipRange, alive: () -> Boolean) = Pcm.silence(100, range.lengthMs)
        override fun sound(rec: Recording, range: ClipRange, alive: () -> Boolean) = files.done("song.m4a").apply { writeText("x") }
        override fun voice(own: OwnMedia, ms: Long, alive: () -> Boolean): Pcm? = null
        override fun video(order: ClipOrder, alive: () -> Boolean, onPart: (Float) -> Unit): File { problem?.let { throw ClipException(it) }; return files.done("song.mp4").apply { writeText("x") } }
    }
    private object Ear : ClipEar {
        override var muted = false
        override fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, keep: java.nio.ShortBuffer?, onEnd: () -> Unit) = Unit
        override val heardMs = 5L
        override fun songUs(nanos: Long): Long? = null
        override fun stop() = Unit
    }
    private val own = OwnMedia(Uri.parse("content://v"), false, 1080, 1920, durationMs = 400_000, sound = true)
    private var length = 400_000L
    private val handed = ArrayList<String>()
    private val orders = java.util.Collections.synchronizedList(ArrayList<ClipOrder>())
    private val shelf by lazy { app.smradio.clip.CarStore(File(folder.root, "cars")) }
    private fun keep(id: String) = shelf.add(MyCar(id, 600, 260, listOf(Spot(110f, 255f), Spot(480f, 255f))), Bitmap.createBitmap(6, 3, Bitmap.Config.ARGB_8888))
    private val vm by lazy {
        SendViewModel(
            SendTools(
                Works(), files, Ear, ClipWork(), { ClipWords(it.title, it.artist, null, it.stationName, "air") }, { listOf(101_000L to "one", 150_000L to "two") },
                { orders += it; Bitmap.createBitmap(9, 16, Bitmap.Config.ARGB_8888) }, { own.copy(durationMs = length) }, { true }, {}, shelf = shelf, hand = { _, f -> handed += f.name; null },
            ),
            Dispatchers.Unconfined,
        )
    }
    private val now get() = vm.state.value!!

    private fun open(song: Recording = rec) {
        vm.open(song)
        compose.setContent { val ui by vm.state.collectAsState(); CompositionLocalProvider(LocalNow provides { day }) { ui?.let { SendWindow(it, vm, recording = true) } } }
    }
    @After fun after() { vm.close(); ButtonSide.left = false }
    /** the last day of the year: PIER, DISCO, SNOW, the cars, SUNSET, NIGHT */
    private val day = java.time.LocalDate.of(2026, 12, 31).atTime(12, 0).atZone(java.time.ZoneId.of(SameZone.ID)).toInstant().toEpochMilli()
    private fun turn(action: Int) {
        val name = text(action)
        compose.onNodeWithTag(SEND_LOOKS).performScrollTo().fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == name }.action()
        compose.waitForIdle()
    }

    private fun text(id: Int, vararg with: Any) = context.getString(id, *with)
    /** [foot]: below what is scrolled */
    private fun press(id: Int, vararg with: Any, foot: Boolean = false) { compose.onNodeWithText(text(id, *with)).let { if (foot) it else it.performScrollTo() }.performClick(); compose.waitForIdle() }
    private fun seen(id: Int, vararg with: Any) { compose.onNodeWithText(text(id, *with)).performScrollTo().assertIsDisplayed() }
    private fun gone(id: Int) = assertTrue(compose.onAllNodes(hasText(text(id))).fetchSemanticsNodes().isEmpty())

    /** A finger goes from one place of the song to another one, on the track or on the line under it; [lift]: and leaves it upwards. */
    private fun drag(from: Long, to: Long, on: String = SEND_TRACK, lift: Boolean = false) {
        compose.onNodeWithTag(on).performScrollTo().performTouchInput {
            fun x(ms: Long) = ClipGrip.AROUND + (width - 2 * ClipGrip.AROUND) * ms / now.songMs
            val a = x(from); val b = x(to)
            down(Offset(a, centerY))
            if (from != to) for (i in 1..10) moveTo(Offset(a + (b - a) * i / 10, if (lift) centerY - i * 8 else centerY))
            up()
        }
        compose.waitForIdle()
    }
    private fun near(a: Long, b: Long) = assertTrue("$a and $b", abs(a - b) < 6_000)

    @Test fun `the track moves the nearer edge only, wherever it is touched`() {
        open(); press(R.string.send_piece)
        assertEquals(ClipRange(100_000, 30_000), now.range)
        press(R.string.send_seconds, 60)
        drag(140_000, 200_000)
        assertEquals("inside, right of the middle: the beginning stays", 100_000, now.range.startMs)
        near(220_000, now.range.endMs)
        assertTrue("a length of its own", now.free)
        val end = now.range.endMs
        drag(30_000, 10_000)
        assertEquals("outside, left of it: the end stays", end, now.range.endMs)
        near(80_000, now.range.startMs)
        drag(290_000, 100_000)
        assertEquals("five seconds are left", 5_000, now.range.lengthMs)
    }

    @Test fun `the line moves the whole piece, as long as it was`() {
        open(); press(R.string.send_piece)
        drag(115_000, 155_000, SEND_LINE)
        near(140_000, now.range.startMs)
        assertEquals(30_000, now.range.lengthMs)
        assertFalse("the button of its length stays lit", now.free)
        drag(10_000, 50_000, SEND_LINE)
        near(180_000, now.range.startMs)
        val was = now.range.startMs
        drag(200_000, 150_000, SEND_LINE, lift = true)
        near(was - 50_000, now.range.startMs)
        assertEquals("the finger has gone up to the track, it still holds the piece", 30_000, now.range.lengthMs)
        drag(150_000, 299_000, SEND_LINE); drag(10_000, 299_000, SEND_LINE)
        assertEquals(ClipRange(270_000, 30_000), now.range)
        drag(299_000, 1_000, SEND_LINE)
        assertEquals("nor is it squeezed at the beginning", ClipRange(0, 30_000), now.range)
    }

    @Test fun `a touch that does not move changes nothing`() {
        open(); press(R.string.send_piece)
        for (on in listOf(SEND_TRACK, SEND_LINE)) for (ms in listOf(0L, 101_000L, 129_000L, 250_000L)) drag(ms, ms, on)
        assertEquals(ClipRange(100_000, 30_000), now.range)
        assertFalse(now.free)
    }

    @Test fun `five seconds of ten minutes go along the whole line`() {
        open(rec.copy(durationSec = 600)); press(R.string.send_piece)
        vm.edge(false, 0); compose.waitForIdle()
        assertEquals(5_000, now.range.lengthMs)
        drag(400_000, 300_000, SEND_LINE)
        assertTrue("${now.range}", abs(now.range.startMs - 100_000) < 12_000)
        assertEquals(5_000, now.range.lengthMs)
    }

    @Test fun `all of the song, there is nowhere to move it`() {
        open(); press(R.string.send_piece); press(R.string.send_all)
        drag(150_000, 200_000, SEND_LINE)
        assertEquals(ClipRange(0, 300_000), now.range)
        assertFalse(now.free)
    }

    @Config(qualifiers = "w800dp-h360dp-land-mdpi", fontScale = 1.5f)
    @Test fun `on a low screen with big letters the buttons are seen without scrolling`() {
        open(); press(R.string.send_piece)
        for (id in listOf(R.string.send_sound, R.string.back_caps)) compose.onNodeWithText(text(id)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.close)).assertIsDisplayed()
        press(R.string.send_seconds, 15)
        assertEquals(15_000, now.range.lengthMs)
    }

    private fun told(id: Int) = compose.onNodeWithText(text(id)).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(", ")

    @Test fun `each of the three says what the other app gets`() {
        open(rec.copy(fileName = "a.mp3", sizeBytes = 8_500_000))
        assertEquals("${text(R.string.send_whole)}, ${text(R.string.send_whole_is)} · MP3 · ${text(R.string.send_mb, "8.5")}", told(R.string.send_whole))
        assertEquals("${text(R.string.send_piece)}, ${text(R.string.send_piece_is)} · M4A", told(R.string.send_piece))
        assertEquals("${text(R.string.send_video)}, ${text(R.string.send_video_is)} · MP4", told(R.string.send_video))
        compose.runOnIdle { vm.close(); vm.open(rec.copy(fileName = "a", sizeBytes = 0)) }
        assertEquals("what is not known is not written", "${text(R.string.send_whole)}, ${text(R.string.send_whole_is)}", told(R.string.send_whole))
    }

    @Test fun `the kind is the one that is sent`() {
        fun of(name: String) = RecShare.formatOf(rec.copy(fileName = name))
        assertEquals(listOf("MP3", "M4A", "M4A", "OGG", null, null), listOf("a.mp3", "a.aac", "a.M4A", "a.ogg", "a", "a.b.tmp").map(::of))
    }

    @Test fun `to another piece for the video and back, the look and the own video stay`() {
        open(); press(R.string.send_video)
        compose.runOnIdle { vm.theme(ClipTheme.DISCO); vm.own(own.uri) }; compose.waitForIdle()
        fun chip(len: Int, range: String) = text(R.string.clip_piece, text(R.string.span_sec, len), range)
        compose.onNodeWithText(chip(30, "1:40 – 2:10")).performScrollTo().performClick(); compose.waitForIdle()
        assertEquals(SendUi.Step.PIECE, now.step)
        gone(R.string.send_sound)
        press(R.string.send_seconds, 15)
        press(R.string.film_ready, foot = true)
        assertEquals(SendUi.Step.VIDEO, now.step)
        compose.onNodeWithText(chip(15, "1:40 – 1:55")).assertExists()
        assertEquals(ClipTheme.DISCO, now.theme); assertEquals(own.uri, now.own!!.uri)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "w360dp-h640dp-mdpi")
    @Test fun `the three are whole in every language with big letters`() {
        openSide(); compose.runOnIdle { vm.back() }
        val wrong = ArrayList<String>()
        for (l in Language.entries) for (f in listOf(1f, 1.3f)) {
            language = l; letters = f; compose.waitForIdle()
            val all = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            if (all.size != 8) wrong += "${l.tag} $f: ${all.size} texts"
            for (n in all) {
                val t = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action!!(t)
                val r = t.single()
                if (r.lineCount > 2 || n.boundsInRoot.height < n.size.height - 1 || (0 until r.lineCount).any { r.getLineRight(it) - r.getLineLeft(it) > r.size.width + 1 }) wrong += "${l.tag} $f: ${r.layoutInput.text}"
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    private var letters by mutableStateOf(1f)
    private var language by mutableStateOf(Language.RU)
    private fun openSide() {
        vm.open(rec)
        compose.setContent {
            val ui by vm.state.collectAsState()
            val spoken = LocalContext.current.speaking(language)
            val base = LocalContext.current
            val context = object : android.content.ContextWrapper(base) { override fun getResources() = spoken.resources }
            CompositionLocalProvider(LocalNow provides { day }, LocalContext provides context, LocalResources provides spoken.resources, LocalDensity provides Density(1f, letters)) { key(language, letters) { Box(Modifier.testTag("all")) { ui?.let { SendWindow(it, vm, recording = true) } } } }
        }
        compose.runOnIdle { vm.piece() }
    }

    /** What the step is for stands whole on the screen, in every language and on both sides. */
    private fun onTheSide() {
        keep("a"); openSide()
        val wrong = ArrayList<String>()
        for (step in listOf("piece", "video", "own car", "own video", "done")) {
            compose.runOnIdle { when (step) { "video" -> vm.video(); "own car" -> vm.theme(ClipTheme.OWN); "own video" -> vm.own(own.uri); "done" -> vm.make(video = true) } }
            for (l in Language.entries) for (f in listOf(1f, 1.3f)) for (left in listOf(false, true)) {
                language = l; letters = f; ButtonSide.left = left; compose.waitForIdle()
                val at = "$step ${l.tag} $f left $left"
                val root = compose.onNodeWithTag("all").fetchSemanticsNode().boundsInRoot
                fun of(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
                val controls = of(SIDE_CONTROLS).boundsInRoot
                if (controls.width < 280 || (controls.left < of(SIDE_PICTURE).boundsInRoot.left) != left) wrong += "$at: $controls"
                if (of(SIDE_MIDDLE).boundsInRoot.height < 80) wrong += "$at: the middle ${of(SIDE_MIDDLE).boundsInRoot}"
                val foot = of(SIDE_FOOT)
                if (foot.boundsInRoot.bottom > root.bottom || foot.boundsInRoot.height < foot.size.height - 1) wrong += "$at: the foot ${foot.boundsInRoot}"
                for (n in compose.onAllNodes(hasAnyAncestor(hasTestTag(SIDE_FOOT)) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
                    val t = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action!!(t)
                    val over = t.single().let { r -> r.getLineBottom(r.lineCount - 1) > r.size.height + 1 || (0 until r.lineCount).any { r.getLineRight(it) - r.getLineLeft(it) > r.size.width + 1 } }
                    if (over || n.boundsInRoot.width < n.size.width - 1) wrong += "$at: cut off ${t.single().layoutInput.text}"
                }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }
    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "w640dp-h320dp-land-mdpi") @Test fun `on the side of a small phone`() = onTheSide()
    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "w915dp-h412dp-land-mdpi") @Test fun `on the side of a big phone`() = onTheSide()

    @Config(qualifiers = "w915dp-h412dp-land-mdpi")
    @Test fun `on its side the look is chosen on the whole video, close it is drawn finer`() {
        language = Language.EN
        openSide()
        compose.runOnIdle { vm.video() }; compose.waitForIdle()
        assertFalse(orders.last().fine)
        compose.onNodeWithTag(SIDE_CLOSE).performClick(); compose.waitForIdle()
        assertTrue(orders.last().fine)
        assertEquals("nothing else of the video is another one", orders.first().copy(fine = true).style.scene.look, orders.last().style.scene.look)
        // the video is moved as far as the finger goes, however big it is seen
        compose.runOnIdle { vm.own(own.uri) }; compose.waitForIdle()
        val was = now.shift
        compose.onNodeWithTag(SEND_STILL).performTouchInput { down(center); repeat(5) { moveBy(Offset(0f, 12f)) }; up() }
        assertTrue("${now.shift}", now.shift != was)
        compose.onNodeWithContentDescription(text(R.string.close)).performClick(); compose.waitForIdle()
        assertNull(vm.state.value)
    }

    @Test fun `three things for the one who does not see them`() {
        open(); press(R.string.send_piece)
        fun set(id: Int, ms: Float) { compose.onNodeWithContentDescription(text(id)).performSemanticsAction(SemanticsActions.SetProgress) { it(ms) }; compose.waitForIdle() }
        set(R.string.send_frame, 10_000f)
        assertEquals(ClipRange(10_000, 30_000), now.range)
        set(R.string.send_start, 20_000f)
        assertEquals(ClipRange(20_000, 20_000), now.range)
        set(R.string.send_end, 50_000f)
        assertEquals(ClipRange(20_000, 30_000), now.range)
        compose.onNodeWithContentDescription(text(R.string.send_second_on)).performClick()
        assertEquals(21_000, now.range.startMs)
        compose.onNodeWithContentDescription(text(R.string.send_line_on)).performClick()
        assertEquals(100_800, now.range.startMs)
        seen(R.string.send_begins, "one")
        seen(R.string.send_rec_goes)
    }

    @Test fun `all of a long broadcast, the limit is told`() {
        open(rec.copy(durationSec = 3_600)); press(R.string.send_video); compose.runOnIdle { vm.pieceOfVideo() }; press(R.string.send_all)
        assertEquals(600_000, now.range.lengthMs)
        seen(R.string.send_most)
        press(R.string.film_ready, foot = true)
        seen(R.string.clip_long)
        seen(R.string.clip_cost, 201, text(R.string.span_min_sec, 2, 20))
    }

    @Test fun `one's own video, its length and its sound`() {
        open(); press(R.string.send_video)
        gone(R.string.clip_by_video)
        turn(R.string.dial_next)
        assertEquals(ClipTheme.NIGHT, now.theme)
        vm.own(own.uri); compose.waitForIdle()
        press(R.string.clip_by_video)
        assertEquals(ClipRange(0, 300_000), now.range)
        seen(R.string.clip_cut)
        press(R.string.clip_wide)
        assertEquals(ClipLook.WIDE, now.scene.look)
        press(R.string.clip_no_song)
        assertEquals(ClipSound.NO_SONG, now.sound)
        seen(R.string.clip_no_song_hint)
        gone(R.string.clip_cut)
        seen(R.string.span_min_sec, 6, 40)
        press(R.string.clip_song)
        press(R.string.clip_remove)
        assertNull(now.own)
    }

    @Test fun `longer than the video there is nothing, and it is told`() {
        length = 20_000
        open(); press(R.string.send_video)
        vm.own(own.uri); compose.waitForIdle()
        seen(R.string.clip_song_fits, text(R.string.span_sec, 20))
        vm.pieceOfVideo(); compose.waitForIdle()
        seen(R.string.clip_song_fits, text(R.string.span_sec, 20))
        fun dim(id: Int, vararg with: Any) = compose.onNodeWithText(text(id, *with)).fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.StateDescription)
        assertFalse(dim(R.string.send_seconds, 15))
        for (s in listOf(30, 60)) assertTrue("$s", dim(R.string.send_seconds, s))
        assertTrue(dim(R.string.send_all))
        press(R.string.send_seconds, 30)
        assertEquals(ClipRange(100_000, 20_000), now.range)
        drag(125_000, 200_000)
        assertEquals("the end does not go", ClipRange(100_000, 20_000), now.range)
        drag(118_000, 110_000)
        assertTrue("shorter it may be", now.range.lengthMs in 5_000 until 20_000)
    }

    @Test fun `the looks are turned one after another, and the choice counts when the dial stands`() {
        vm.open(rec); vm.piece(); vm.video(); vm.theme(ClipTheme.SNOW)
        compose.setContent { val ui by vm.state.collectAsState(); CompositionLocalProvider(LocalNow provides { day }) { ui?.let { SendWindow(it, vm, recording = false) } } }
        val dial = compose.onNodeWithTag(SEND_LOOKS)
        dial.performScrollTo()
        fun told(id: Int, at: Int) = compose.onNodeWithContentDescription(text(R.string.clip_look_say, text(id), at, 9)).assertExists()
        told(R.string.clip_snow, 3)
        for ((i, t) in listOf(ClipTheme.DRIFT to R.string.clip_drift, ClipTheme.ROOX to R.string.clip_roox, ClipTheme.DELICA to R.string.clip_delica).withIndex()) { turn(R.string.dial_next); assertEquals(t.first, now.theme); told(t.second, 4 + i) }
        turn(R.string.dial_before); assertEquals(ClipTheme.ROOX, now.theme)
        // a finger: nothing is chosen until it is lifted; every name is 48 points wide here, 18 go before it is a drag
        dial.performTouchInput { down(center); for (i in 1..6) moveBy(Offset(-11f, 0f)) }
        compose.waitForIdle()
        assertEquals(ClipTheme.ROOX, now.theme)
        dial.performTouchInput { advanceEventTime(300); up() }; compose.waitForIdle()
        assertEquals(ClipTheme.DELICA, now.theme)
        // up and down it is the window that moves
        dial.performTouchInput { down(center); for (i in 1..8) moveBy(Offset(0f, -10f)); up() }; compose.waitForIdle()
        assertEquals(ClipTheme.DELICA, now.theme)
        // changed by something else
        vm.theme(ClipTheme.PIER); compose.waitForIdle(); told(R.string.clip_pier, 1)
    }

    @Test fun `made, saved and closed`() {
        open(); press(R.string.send_video); press(R.string.clip_make)
        seen(R.string.clip_ready, "0.0")
        press(R.string.clip_gallery)
        seen(R.string.clip_saved)
        press(R.string.back_caps, foot = true)
        assertEquals(SendUi.Step.VIDEO, now.step)
        problem = ClipProblem.CODEC
        press(R.string.clip_make)
        seen(R.string.clip_no_codec)
        press(R.string.back_caps, foot = true); press(R.string.send_piece); press(R.string.send_sound, foot = true)
        assertEquals("the phone asks for the other app at once", listOf("song.m4a"), handed)
        assertEquals(SendUi.Step.DONE, now.step)
        compose.onNodeWithText(text(R.string.close)).performClick()
        assertNull(vm.state.value)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ru-w384dp-h832dp-mdpi")
    @Test fun `upright everything stands where it stood`() {
        keep("a")
        open()
        val wrong = ArrayList<String>()
        fun shot(name: String) { compose.waitForIdle(); Golden.differs("send-$name", compose.onNode(isDialog()).captureToImage())?.let { wrong += it } }
        shot("choice")
        compose.runOnIdle { vm.piece() }; shot("piece")
        compose.runOnIdle { vm.video(); vm.theme(ClipTheme.SUNSET) }; shot("video")
        compose.runOnIdle { vm.theme(ClipTheme.DRIFT) }; shot("car")
        compose.runOnIdle { vm.theme(ClipTheme.OWN) }; shot("own-car")
        compose.runOnIdle { vm.theme(ClipTheme.PIER); vm.own(own.uri) }; shot("own-video")
        compose.runOnIdle { vm.withoutOwn(); vm.make(video = true) }; shot("done")
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun `every reason has its words`() = assertEquals(ClipProblem.entries.size, ClipProblem.entries.map(::wordsOf).toSet().size)

    @Test fun `from a ready car to the own one, and what was behind it stays`() {
        open()
        press(R.string.send_video)
        for ((ready, ground) in listOf(ClipTheme.DRIFT to ClipTheme.DISCO, ClipTheme.ROOX to ClipTheme.PIER, ClipTheme.DELICA to ClipTheme.SNOW)) {
            compose.runOnIdle { vm.theme(ready) }
            press(R.string.car_put)
            assertEquals(ClipTheme.OWN, now.theme)
            assertEquals(ground, now.scene.theme)
            // there is none yet: the page where it is made
            assertTrue(vm.studio.state.value != null)
            compose.runOnIdle { vm.back() }
            assertTrue(vm.studio.state.value == null && now.step == SendUi.Step.VIDEO)
        }
        gone(R.string.car_put)
        seen(R.string.car_add)
    }

    @Test fun `the own car goes left and right only, bigger with two fingers, and is kept`() {
        keep("a"); keep("b")
        open()
        press(R.string.send_video)
        compose.runOnIdle { vm.theme(ClipTheme.OWN) }
        compose.waitForIdle()
        assertEquals("b", now.mine!!.id)
        val ground = now.scene.place!!.ground
        fun still() = compose.onNodeWithTag(SEND_STILL)
        still().performTouchInput { down(center); repeat(10) { moveBy(Offset(4f, 1f)) }; up() }
        assertTrue("${now.mine!!.aside}", now.mine!!.aside > 5)
        assertEquals(ground, now.scene.place!!.ground, 0f)
        still().performTouchInput { down(center); repeat(100) { moveBy(Offset(-9f, 0f)) }; up() }
        now.scene.place!!.let { assertEquals("a third of it is gone at most", -it.width / 3, it.left, 0.1f) }
        val size = now.mine!!.size
        still().performTouchInput { down(0, center - Offset(20f, 0f)); down(1, center + Offset(20f, 0f)); repeat(5) { updatePointerBy(0, Offset(-3f, 0f)); updatePointerBy(1, Offset(3f, 0f)); move() }; up(0); up(1) }
        assertTrue(now.mine!!.size > size)
        press(R.string.car_mirror)
        assertTrue(now.mine!!.mirrored)
        press(R.string.clip_disco)
        assertEquals(ClipTheme.DISCO, now.scene.theme)
        compose.onNodeWithContentDescription(text(R.string.car_say, 1)).performScrollTo().performClick()
        assertEquals("a", now.mine!!.id)
        // closed at once: what was changed is written down all the same
        vm.close()
        app.smradio.clip.CarStore(File(folder.root, "cars")).cars.value.let { assertEquals("a", it.now!!.id); assertTrue(it.cars[1].mirrored) }
    }

    @Config(qualifiers = "w360dp-h780dp-mdpi")
    @Test fun `the own car is seen while the sliders below it are led`() {
        keep("a")
        open()
        press(R.string.send_video)
        compose.runOnIdle { vm.theme(ClipTheme.OWN) }
        compose.onNodeWithTag(CAR_TILT).performScrollTo().performTouchInput { down(center); moveBy(Offset(60f, 0f)); up() }
        assertTrue("${now.mine!!.tilt}", now.mine!!.tilt > 1)
        // all of it, not only its lower edge
        compose.onNodeWithTag(SEND_STILL).fetchSemanticsNode().let { assertEquals("all of the picture", it.size.height.toFloat(), it.boundsInRoot.height, 1f) }
        seen(R.string.clip_make)
    }

    @Test fun `a car is deleted by a long press and a yes`() {
        keep("a")
        open()
        press(R.string.send_video)
        compose.runOnIdle { vm.theme(ClipTheme.OWN) }
        fun long() { compose.onNodeWithContentDescription(text(R.string.car_say, 1)).performScrollTo().performSemanticsAction(SemanticsActions.OnLongClick); compose.waitForIdle() }
        long(); press(R.string.update_cancel)
        assertEquals(1, now.cars.cars.size)
        long()
        // it is told which one
        compose.onNodeWithText("${text(R.string.car_say, 1)}. ${text(R.string.car_delete_ask)}").assertExists()
        press(R.string.car_delete)
        assertNull(now.mine)
        assertTrue(shelf.cars.value.cars.isEmpty())
    }
}
