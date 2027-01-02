package app.smradio.ui

import app.smradio.clip.LineShow
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.smradio.clip.ClipEar
import app.smradio.clip.ClipFiles
import app.smradio.clip.ClipLook
import app.smradio.clip.ClipMic
import app.smradio.clip.ClipOrder
import app.smradio.clip.ClipProblem
import app.smradio.clip.ClipRange
import app.smradio.clip.ClipScene
import app.smradio.clip.ClipSight
import app.smradio.clip.ClipStyle
import app.smradio.clip.ClipTheme
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWords
import app.smradio.clip.ClipWorks
import app.smradio.clip.FilmAsk
import app.smradio.clip.FilmGear
import app.smradio.clip.FilmPulse
import app.smradio.clip.FilmTools
import app.smradio.clip.FilmUi
import app.smradio.clip.FilmViewModel
import app.smradio.clip.Hears
import app.smradio.clip.OwnMedia
import app.smradio.R
import app.smradio.clip.Pcm
import app.smradio.clip.Said
import app.smradio.clip.Shift
import app.smradio.playback.rec.Recording
import app.smradio.text.Language
import app.smradio.text.speaking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The slider of the volume is seen whole wherever it stands (D-247). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w1000dp-h1000dp-mdpi")
class FilmScreenTest {
    @get:Rule(order = 0) val zone = SameZone()
    @get:Rule(order = 1) val compose = createComposeRule()

    private object Ear : ClipEar {
        override var muted = false
        override fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, keep: java.nio.ShortBuffer?, onEnd: () -> Unit) = Unit
        override val heardMs = 0L
        override fun songUs(nanos: Long): Long? = null
        override fun stop() = Unit
    }
    private object Nothing : ClipMic, FilmGear, ClipWorks {
        override val allowed = true
        override fun start(mostMs: Long, raw: Boolean, onEdge: () -> Unit) = Unit
        override fun stop(): Said? = null
        override fun style(style: ClipStyle, words: ClipWords) = Unit
        override fun pulse(pulse: FilmPulse?) = Unit
        override fun film(file: File, lengthMs: Long, songUs: (Long) -> Long?, onEnd: (OwnMedia?) -> Unit) = Unit
        override fun cut() = Unit
        override fun show(own: OwnMedia?, shift: Shift) = Unit
        override fun release() = Unit
        override fun loudness(rec: Recording, columns: Int, alive: () -> Boolean, onPart: (FloatArray) -> Unit) = FloatArray(0)
        override fun piece(rec: Recording, range: ClipRange, alive: () -> Boolean): Pcm? = null
        override fun sound(rec: Recording, range: ClipRange, alive: () -> Boolean): File? = null
        override fun voice(own: OwnMedia, ms: Long, alive: () -> Boolean): Pcm? = null
        override fun video(order: ClipOrder, alive: () -> Boolean, onPart: (Float) -> Unit): File? = null
    }

    private val vm by lazy {
        FilmViewModel(
            FilmAsk(Recording(id = "1", uri = "content://x/1", fileName = "a.mp3", title = "Song", timeMs = 0, durationSec = 180, sizeBytes = 1), ClipRange(0, 15_000), app.smradio.clip.ClipTheme.SNOW, ClipWords("Song", null, null, "KJLH", "air"), false),
            FilmTools(Nothing, ClipFiles(File("x")) { 0 }, Ear, Nothing, Nothing, ClipWork(), { Hears.SPEAKER }, { true }, {}),
        )
    }

    private var ui by mutableStateOf(FilmUi())
    /** the place of the camera cannot be drawn into a picture */
    private var still = false
    private var size by mutableStateOf(DpSize(384.dp, 832.dp))
    private var letters by mutableStateOf(1f)
    private var language by mutableStateOf(Language.RU)

    private fun open() = compose.setContent {
        val base = LocalContext.current
        val spoken = base.speaking(language)
        val context = object : ContextWrapper(base) { override fun getResources() = spoken.resources }
        CompositionLocalProvider(LocalContext provides context, LocalResources provides spoken.resources, LocalConfiguration provides Configuration(spoken.resources.configuration), LocalDensity provides Density(1f, letters), LocalInspectionMode provides still) {
            Box(Modifier.requiredSize(size)) { key(language, size, letters) { FilmScreen(ui, vm, noCamera = false, onScreen = { _, _, _, done -> done() }, onMic = {}, onClose = {}, onPick = { picks(it) }, onPart = { part = it }) } }
        }
    }

    /** what of the frame is seen */
    private var part = ClipSight.WHOLE
    @After fun after() { ButtonSide.left = false; ButtonSide.keep = {} }

    private fun bounds(tag: String): Rect? = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    private fun Rect.hits(b: Rect) = !b.isEmpty && left < b.right - 0.5f && b.left < right - 0.5f && top < b.bottom - 0.5f && b.top < bottom - 0.5f

    private val states = buildMap {
        for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) {
            put("ready $look", FilmUi(look = look))
            put("ready with a voice $look", FilmUi(look = look, mic = true, recording = true))
            put("ready, not aloud $look", FilmUi(look = look, mic = true, aloud = false, recording = true))
            put("the words are seen $look", FilmUi(FilmUi.Step.FILM, look = look, mic = true, aloud = false, sings = true, lengthMs = 15_000))
            put("ready with bluetooth $look", FilmUi(look = look, mic = true, hears = Hears.BLUETOOTH, recording = true))
            put("ready with words $look", FilmUi(look = look, sings = true, show = LineShow.ME, mic = true, recording = true))
            put("not filmed $look", FilmUi(look = look, problem = ClipProblem.CODEC))
            put("count $look", FilmUi(FilmUi.Step.COUNT, count = 2, look = look))
            put("begins $look", FilmUi(FilmUi.Step.COUNT, look = look))
            put("ready with a timer $look", FilmUi(look = look, timer = 10))
            put("film $look", FilmUi(FilmUi.Step.FILM, look = look, songMs = 3_000, lengthMs = 15_000))
            for (d in FilmUi.Draw.entries) {
                put("volume $d $look", FilmUi(FilmUi.Step.REVIEW, look = look, draw = d, lengthMs = 15_000))
                put("volume $d of an own video $look", FilmUi(FilmUi.Step.REVIEW, look = look, draw = d, pickMs = 5_000, given = true, canReturn = true, lengthMs = 15_000))
            }
        }
    }

    @Test fun `upright everything stands where it stood`() {
        still = true
        open()
        val wrong = ArrayList<String>()
        for ((name, state) in states) for (f in if (name.startsWith("ready TALL") || name.startsWith("volume GO")) listOf(1f, 1.3f) else listOf(1f)) {
            letters = f; ui = state; compose.waitForIdle()
            Golden.differs("film-" + name.replace(Regex("[^A-Za-z]+"), "-") + "-$f", compose.onNodeWithTag(TAG_ROOT).captureToImage())?.let { wrong += it }
        }
        for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) { ui = FilmUi(FilmUi.Step.REVIEW, look = look, sings = true, lengthMs = 15_000, songMs = 4_000, voice = 1f, quieter = true); compose.waitForIdle(); Golden.differs("film-review-$look", compose.onNodeWithTag(TAG_ROOT).captureToImage())?.let { wrong += it } }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun `the slider is seen whole in every state`() {
        open()
        val wrong = ArrayList<String>()
        val phone = DpSize(384.dp, 832.dp)
        val rounds = Language.entries.flatMap { l -> listOf(1f, 1.3f).map { f -> Triple(l, f, phone) } } +
            listOf(DpSize(360.dp, 640.dp), DpSize(360.dp, 740.dp), DpSize(412.dp, 915.dp), DpSize(600.dp, 960.dp)).map { Triple(Language.RU, 1.3f, it) }
        for ((l, f, s) in rounds) for ((name, state) in states) {
            language = l; letters = f; size = s; ui = state
            compose.waitForIdle()
            val slider = bounds(TAG_SLIDER)
            val picture = bounds(TAG_PICTURE)!!
            val at = "$name, ${l.tag}, letters $f, $s"
            if (slider == null) { wrong += "$at: no slider"; continue }
            val unit = picture.width / ClipScene.WIDTH
            val frame = state.scene.frame!!.let { Rect(picture.left + it.left * unit, picture.top + it.top * unit, picture.left + it.right * unit, picture.top + it.bottom * unit) }
            // the column with the note, the per cents and the knob at 0, 30 and 100 %
            val way = slider.height - 2 * FilmPlaces.EDGE
            val parts = listOf(slider) + listOf(0f, 0.3f, 1f).map { v -> (slider.bottom - FilmPlaces.EDGE - v * way).let { y -> Rect(slider.left, y - 9, slider.right, y + 9) } }
            val root = Rect(picture.left - (s.width.value - picture.width) / 2, bounds(TAG_ROOT)!!.top, picture.left + (s.width.value + picture.width) / 2, bounds(TAG_ROOT)!!.bottom)
            for (p in parts) {
                if (p.hits(frame)) wrong += "$at: over the frame $p $frame"
                bounds(TAG_BELOW)?.takeIf { it.height > 17 }?.let { if (p.hits(it)) wrong += "$at: under the panel $p $it" }
                if (p.top < root.top || p.bottom > root.bottom - 24 || p.left < root.left || p.right > root.right - FilmPlaces.AWAY + 0.5f) wrong += "$at: off the screen $p $root"
            }
            for (b in compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = true).fetchSemanticsNodes()) if (slider.hits(b.boundsInRoot)) wrong += "$at: over a button ${b.boundsInRoot}"
            if (slider.left < picture.center.x) wrong += "$at: not on the right"
            if (s == phone && way < FilmPlaces.WAY - 1) wrong += "$at: the way is only $way"
            if (way < 80) wrong += "$at: too short, $way"
        }
        assertEquals("", wrong.distinct().take(25).joinToString("\n"))
    }

    @Test fun `what is ready is seen down to the lines of the song`() {
        open()
        for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) for (l in Language.entries) for (s in listOf(DpSize(384.dp, 832.dp), DpSize(412.dp, 915.dp))) {
            language = l; size = s
            ui = FilmUi(FilmUi.Step.REVIEW, look = look, sings = true, lengthMs = 15_000, voice = 1f, quieter = true)
            compose.waitForIdle()
            val picture = bounds(TAG_PICTURE)!!
            val lines = picture.top + ui.scene.lines!!.bottom * picture.width / ClipScene.WIDTH
            assertTrue("$look ${l.tag} $s: the lines end at $lines, the panel is at ${bounds(TAG_READY)!!.top}", lines <= bounds(TAG_READY)!!.top)
            assertTrue("$look ${l.tag} $s: the frame is not over the edge", picture.top + ui.scene.frame!!.top * picture.width / ClipScene.WIDTH >= bounds(TAG_ROOT)!!.top)
        }
    }

    @Test fun `the small player before a car is under the finger, nothing lies over it`() {
        open()
        val wrong = ArrayList<String>()
        for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) for (theme in listOf(ClipTheme.DRIFT, ClipTheme.ROOX, ClipTheme.DELICA)) for (f in listOf(1f, 1.3f)) for (s in listOf(DpSize(384.dp, 832.dp), DpSize(360.dp, 640.dp))) {
            letters = f; size = s
            for (state in listOf(FilmUi(look = look, theme = theme, mic = true, aloud = false, recording = true, hears = Hears.BLUETOOTH), FilmUi(FilmUi.Step.FILM, look = look, theme = theme, songMs = 3_000, lengthMs = 15_000))) {
                ui = state; compose.waitForIdle()
                val player = bounds(TAG_PLAYER)!!
                val at = "$look $theme letters $f $s ${state.step}: $player"
                if (player.width < 71.5f || player.height < 71.5f) wrong += "$at: too small"
                if (player.top < bounds(TAG_ROOT)!!.top || player.bottom > bounds(TAG_ROOT)!!.bottom) wrong += "$at: off the screen"
                if (bounds(TAG_SLIDER)?.hits(player) == true) wrong += "$at: under the slider"
                for (b in compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and !hasTestTag(TAG_PLAYER), useUnmergedTree = true).fetchSemanticsNodes()) if (player.hits(b.boundsInRoot)) wrong += "$at: under a button ${b.boundsInRoot}"
            }
        }
        assertEquals("", wrong.take(20).joinToString("\n"))
    }

    /** not cut off by what it lies in */
    private fun whole(n: SemanticsNode) = Rect(n.positionInRoot, Size(n.size.width.toFloat(), n.size.height.toFloat()))
    private fun nodes(what: SemanticsMatcher) = compose.onAllNodes(what, useUnmergedTree = true).fetchSemanticsNodes()
    private val pressed = SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)
    private val sides = listOf(DpSize(640.dp, 320.dp), DpSize(832.dp, 384.dp), DpSize(915.dp, 412.dp))

    @Test fun `on its side everything is on the screen, and what it is for stands below`() {
        open()
        val wrong = ArrayList<String>()
        for (l in Language.entries) for (f in listOf(1f, 1.3f)) for (s in sides) for (left in listOf(false, true)) for ((name, state) in states + ("review" to FilmUi(FilmUi.Step.REVIEW, look = ClipLook.WIDE, sings = true, lengthMs = 15_000, voice = 1f, quieter = true, canReturn = true)) + ("work" to FilmUi(FilmUi.Step.WORK, percent = 40))) {
            language = l; letters = f; size = s; ButtonSide.left = left; ui = state
            compose.waitForIdle()
            val at = "$name, ${l.tag}, letters $f, $s, left $left"
            val root = bounds(TAG_ROOT)!!
            val picture = bounds(SIDE_PICTURE)!!
            val controls = bounds(SIDE_CONTROLS)!!
            if (controls.width < 280 || controls.hits(picture) || (controls.left < picture.left) != left || controls.width + picture.width < root.width - 1) wrong += "$at: the sides $picture $controls"
            val middle = nodes(hasTestTag(SIDE_MIDDLE)).singleOrNull()?.boundsInRoot
            if (middle != null && middle.height < 56) wrong += "$at: nothing is left for the middle, $middle"
            val slider = bounds(TAG_SLIDER)
            if (slider != null) {
                val edge = if (left) slider.left - root.left else root.right - slider.right
                if (edge < 11.5f || edge > 13) wrong += "$at: the volume is $edge from the edge"
                if (slider.height - 2 * FilmPlaces.EDGE < 150 || slider.bottom > root.bottom - 8) wrong += "$at: the volume $slider"
            }
            for (n in nodes(pressed)) {
                val b = whole(n)
                // what of the frame is over the edge is not pressed; what is in the middle is scrolled
                val inPicture = b.center.x in picture.left..picture.right
                val scrolled = middle != null && generateSequence(n) { it.parent }.any { it.config.getOrNull(SemanticsProperties.TestTag) == SIDE_MIDDLE }
                if (!inPicture && !scrolled && (b.left < controls.left - 0.5f || b.right > controls.right + 0.5f || b.top < root.top - 0.5f || b.bottom > root.bottom + 0.5f)) wrong += "$at: over the edge $b"
                if (!inPicture && slider != null && slider.hits(n.boundsInRoot)) wrong += "$at: under the volume $b"
                if (!inPicture && !scrolled) n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.let { get -> val t = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); get.action!!(t); if (t.single().hasVisualOverflow) wrong += "$at: cut off ${t.single().layoutInput.text}" }
            }
            nodes(hasTestTag(TAG_SHUTTER)).singleOrNull()?.let { whole(it) }?.let {
                if (it.width !in 88f..96f || it.height !in 88f..96f || it.bottom > root.bottom) wrong += "$at: the button $it"
                if (slider?.hits(it) == true) wrong += "$at: the button is under the volume"
            }
        }
        assertEquals("", wrong.distinct().take(25).joinToString("\n"))
    }

    @Test fun `on its side only the time, the stop and the volume are left, where they were`() {
        open(); size = sides[2]
        for (left in listOf(false, true)) for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) {
            ButtonSide.left = left
            ui = FilmUi(look = look, mic = true, hears = Hears.BLUETOOTH, recording = true, lengthMs = 30_000); compose.waitForIdle()
            val before = bounds(TAG_SLIDER)!! to bounds(TAG_SHUTTER)!!
            ui = ui.copy(step = FilmUi.Step.COUNT, count = 3); compose.waitForIdle()
            assertEquals(before, bounds(TAG_SLIDER) to bounds(TAG_SHUTTER))
            ui = ui.copy(step = FilmUi.Step.FILM, songMs = 8_000); compose.waitForIdle()
            assertEquals(before, bounds(TAG_SLIDER) to bounds(TAG_SHUTTER))
            assertEquals("the button and the player in the frame", setOf(TAG_SHUTTER, TAG_PLAYER), nodes(pressed).map { it.config.getOrNull(SemanticsProperties.TestTag) }.toSet())
            assertEquals(1, nodes(hasText("0:08")).size)
            assertEquals(1, nodes(hasText("из 0:30")).size)
        }
    }

    @Test fun `close or all of the video, the one side or the other`() {
        open(); size = sides[2]; ui = FilmUi(look = ClipLook.WIDE); compose.waitForIdle()
        assertTrue("the filming begins close: $part", part.height < ClipScene.HEIGHT / 2)
        compose.onNodeWithTag(SIDE_CLOSE).performClick(); compose.waitForIdle()
        assertEquals(ClipScene.HEIGHT, part.height, 0.01f)
        // the player is seen whole then, and is pressed as before
        val player = whole(nodes(hasTestTag(TAG_PLAYER)).single())
        assertTrue("$player", player.width >= 71.5f && player.top >= bounds(TAG_ROOT)!!.top && player.bottom <= bounds(TAG_ROOT)!!.bottom)
        var kept: Boolean? = null
        ButtonSide.keep = { kept = it }
        val swap = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.side_swap)
        compose.onNodeWithContentDescription(swap).performClick(); compose.waitForIdle()
        assertEquals(true, kept)
        assertTrue(bounds(SIDE_CONTROLS)!!.left < bounds(SIDE_PICTURE)!!.left)
        assertEquals("the look at it stays", ClipScene.HEIGHT, part.height, 0.01f)
        // upright it is always all of it
        compose.onNodeWithTag(SIDE_CLOSE).performClick(); size = DpSize(412.dp, 915.dp); compose.waitForIdle()
        assertEquals(ClipSight.WHOLE, part)
    }

    @Test fun `it does not move when the filming begins`() {
        for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) {
            if (look == ClipLook.TALL) open()
            ui = FilmUi(look = look, mic = true, hears = Hears.BLUETOOTH, recording = true); compose.waitForIdle()
            val before = bounds(TAG_SLIDER)
            ui = ui.copy(step = FilmUi.Step.COUNT, count = 3); compose.waitForIdle()
            ui = ui.copy(step = FilmUi.Step.FILM); compose.waitForIdle()
            assertEquals(before, bounds(TAG_SLIDER))
        }
    }

    private fun said(id: Int) = compose.onAllNodes(androidx.compose.ui.test.hasText(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(id))).fetchSemanticsNodes().size

    @Test fun `the volume waits, begins and goes, each has its words and buttons`() {
        open()
        fun volume(draw: FilmUi.Draw?, pick: Long? = null) { ui = FilmUi(FilmUi.Step.REVIEW, look = ClipLook.WIDE, draw = draw, pickMs = pick, lengthMs = 15_000); compose.waitForIdle() }
        volume(null)
        assertEquals(1, said(R.string.film_from_start)); assertEquals(1, said(R.string.film_volume))
        volume(FilmUi.Draw.WAIT)
        val slider = bounds(TAG_SLIDER)
        for (id in listOf(R.string.film_volume_wait, R.string.film_volume_start, R.string.film_cancel)) assertEquals(1, said(id))
        assertEquals("nothing to throw away yet", 0, said(R.string.film_volume_anew))
        volume(FilmUi.Draw.WAIT, 5_000)
        assertEquals(1, said(R.string.film_volume_wait_at))
        for (draw in listOf(FilmUi.Draw.LEAD, FilmUi.Draw.GO)) {
            volume(draw)
            for (id in listOf(R.string.film_volume_anew, R.string.film_ready, R.string.film_cancel)) assertEquals("$draw", 1, said(id))
            assertEquals("$draw", if (draw == FilmUi.Draw.LEAD) 1 else 0, said(R.string.film_volume_soon))
            assertEquals("it does not go from under the finger", slider, bounds(TAG_SLIDER))
        }
    }

    @Test fun `the buttons of the volume are whole in every language, upright and on the side`() {
        open()
        val wrong = ArrayList<String>()
        for (l in Language.entries) for (f in listOf(1f, 1.3f, 1.6f)) for (s in listOf(DpSize(384.dp, 832.dp), DpSize(360.dp, 640.dp), DpSize(832.dp, 384.dp), DpSize(640.dp, 360.dp))) for (d in FilmUi.Draw.entries) {
            language = l; letters = f; size = s; ui = FilmUi(FilmUi.Step.REVIEW, look = if (s.width > s.height) ClipLook.WIDE else ClipLook.TALL, draw = d, lengthMs = 15_000)
            compose.waitForIdle()
            val root = bounds(TAG_ROOT)!!
            val below = bounds(TAG_BELOW) ?: bounds(SIDE_FOOT)!!
            val at = "${l.tag} $f $s $d"
            if (below.top < root.top || below.bottom > root.bottom) wrong += "$at: off the screen $below"
            for (n in compose.onAllNodes(hasTestTag(TAG_CHOICE), useUnmergedTree = true).fetchSemanticsNodes()) {
                val b = n.boundsInRoot
                if (b.left < below.left || b.right > below.right + 0.5f || b.bottom > below.bottom + 0.5f || b.height < 30) wrong += "$at: $b in $below"
                val t = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
                n.config[SemanticsActions.GetTextLayoutResult].action!!(t)
                if (t.single().hasVisualOverflow) wrong += "$at: cut off ${t.single().layoutInput.text}"
            }
        }
        assertEquals("", wrong.take(20).joinToString("\n"))
    }

    @Test fun `the words before the volume begins are whole, upright and on the side`() {
        open()
        val wrong = ArrayList<String>()
        for (l in Language.entries) for (f in listOf(1f, 1.3f, 1.6f)) for (s in listOf(DpSize(384.dp, 832.dp), DpSize(360.dp, 640.dp), DpSize(832.dp, 384.dp), DpSize(640.dp, 360.dp))) for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) for (d in listOf(FilmUi.Draw.WAIT, FilmUi.Draw.LEAD)) {
            language = l; letters = f; size = s; ui = FilmUi(FilmUi.Step.REVIEW, look = look, draw = d, pickMs = 5_000, lengthMs = 15_000)
            compose.waitForIdle()
            val n = compose.onAllNodes(hasTestTag(TAG_WORDS), useUnmergedTree = true).fetchSemanticsNodes().single()
            val t = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action!!(t)
            // the letters themselves: the room of a line that has been laid out for more is not one of them
            val over = t.single().let { r -> r.getLineBottom(r.lineCount - 1) > r.size.height + 1 || (0 until r.lineCount).any { r.getLineRight(it) - r.getLineLeft(it) > r.size.width + 1 } }
            if (over || n.boundsInRoot.height < n.size.height - 1 || n.boundsInRoot.width < n.size.width - 1) wrong += "${l.tag} $f $s $look $d: ${n.size} in ${n.boundsInRoot}, ${t.single().size} ${t.single().getLineBottom(t.single().lineCount - 1)}"
        }
        assertEquals("", wrong.take(20).joinToString("\n"))
    }

    @Test fun `a finger along the line goes to a place of the video`() {
        val seen = ArrayList<Long?>()
        open(); ui = FilmUi(FilmUi.Step.REVIEW, lengthMs = 10_000); compose.waitForIdle()
        picks = { seen += it }
        compose.onNodeWithTag(TAG_LINE, useUnmergedTree = true).performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.5f, centerY)); moveTo(androidx.compose.ui.geometry.Offset(width * 0.7f, centerY)); up() }
        compose.waitForIdle()
        assertTrue("$seen", seen.first()!! in 4_800..5_200 && seen[seen.size - 2]!! in 6_800..7_200)
        assertEquals("and stays there when it is lifted", null, seen.last())
    }
    private var picks: (Long?) -> Unit = {}
}
