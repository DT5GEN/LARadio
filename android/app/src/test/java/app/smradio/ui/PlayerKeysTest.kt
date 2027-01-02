package app.smradio.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.Catalog
import app.smradio.data.DEFAULT_GENRES
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.text.UiText
import app.smradio.ui.nav.Destination
import app.smradio.weather.City
import app.smradio.weather.TestWeather
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

/** The keys, lights and displays of the player (D-273): upright, on its side and in the car. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w1000dp-h1000dp-mdpi")
class PlayerKeysTest {
    @get:Rule val compose = createComposeRule()

    private enum class Kind { UP, SIDE, CAR, CAR_SIDE }

    private val playing = PlayerUi(stationId = "s", stationName = "REAL 92.3", track = "Исполнитель - Название песни", isPlaying = true, info = UiText.Raw("320K · MP3"))
    private var kind by mutableStateOf(Kind.UP)
    private var size by mutableStateOf(DpSize(360.dp, 780.dp))
    private var ui by mutableStateOf(playing)
    private var rec by mutableStateOf(RecState(canRecord = true))
    private var own by mutableStateOf(RecPlayState())
    private var eqOn by mutableStateOf(true)
    private var ready by mutableStateOf(true)
    private var synced by mutableStateOf(true)
    private var open by mutableStateOf<Destination?>(null)
    private var back by mutableStateOf(false)
    private var weather by mutableStateOf<Double?>(-12.0)
    private var letters by mutableStateOf(1f)
    private var language by mutableStateOf("ru")
    private var sleep by mutableStateOf<Long?>(null)
    private val buffer = MutableStateFlow(6)
    private val events = ArrayList<String>()

    @After fun restore() { ThemePalette.current = UiPalette.GREEN; ButtonSide.put(false) }

    private val catalog = Catalog(genres = DEFAULT_GENRES, stations = DEFAULT_GENRES.map { Station(it.id, "KIIS", genres = listOf(it.id), region = "ua", streams = listOf(Stream("http://x"))) })

    private fun corner(look: WeatherSize): (@Composable () -> Unit)? = weather?.let { t ->
        { WeatherCorner(WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, glassOn = false, test = TestWeather(t, 80, false)), {}, {}, look) }
    }

    private fun show(dense: Float = 1f) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val lying = kind == Kind.SIDE || kind == Kind.CAR_SIDE
            val config = Configuration(LocalConfiguration.current).apply {
                setLocale(Locale.forLanguageTag(language)); orientation = if (lying) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
            }
            val context = LocalContext.current.createConfigurationContext(config)
            CompositionLocalProvider(
                LocalContext provides context, LocalResources provides context.resources, LocalConfiguration provides config, LocalPhoneState provides PhoneState(87),
                LocalSegments provides SegmentStyle.AMBER, LocalNow provides { 1_798_891_200_000L }, LocalDensity provides Density(dense, letters),
                // what the theme of the app gives every line
                LocalTextStyle provides TextStyle(lineHeight = 24.sp),
            ) { Box(Modifier.requiredSize(size).testTag("phone").background(Bg)) { key(kind) { Player() } } }
        }
        settle()
    }

    @Composable private fun Player() {
        val d = LocalDensity.current
        when (kind) {
            Kind.UP -> Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
                MiniPlayer(
                    ui, own, { events += "seek" }, { events += "radio" }, { events += "play" }, { events += "live" }, { events += "power" }, { events += "prev" }, { events += "next" }, {},
                    eqOn, { events += "eq" }, rec, { events += "rec" }, buffer, MutableStateFlow(sleep), false, {}, lyricsReady = ready, lyricsSynced = synced, onLyrics = { events += "text" },
                    eqOpen = open == Destination.Eq, lyricsOpen = open == Destination.Lyrics, corner = corner(WeatherSize.SMALL),
                )
            }
            Kind.SIDE -> CompositionLocalProvider(LocalDensity provides Density(d.density * SIDE_SCALE, d.fontScale)) {
                LandscapeShell(
                    ui, eqOn, rec, { events += "rec" }, back, { events += "back" }, { events += "play" }, { events += "live" }, { events += "power" }, { events += "prev" }, { events += "next" },
                    { events += "eq" }, { events += "settings" }, { events += "car" }, { events += "recs" }, {}, { events += "text" }, ready, synced, { it == open }, corner(WeatherSize.FAR),
                ) { Box(Modifier.fillMaxSize()) }
            }
            else -> CarScreen(
                catalog = catalog, favorites = emptySet(), ui = ui, regions = listOf(Region("ua")), regionId = "ua", onRegion = {}, onPlay = { _, _ -> }, onToggle = { events += "play" },
                onGoLive = { events += "live" }, onPrev = { events += "prev" }, onNext = { events += "next" }, onExit = { events += "exit" }, landscape = kind == Kind.CAR_SIDE,
                textOpen = open == Destination.Lyrics, onText = { events += "text $it" }, rec = rec, onRec = { events += "rec" }, onRecs = { events += "recs" },
                lyrics = CarLyrics(if (!ready) LyricsState() else LyricsState(Song("a", "b"), lyrics = Lyrics(if (synced) listOf(LrcLine(0, "one")) else emptyList(), "one", false)), 0, { 0 }, { true }, {}, {}),
                weather = corner(if (kind == Kind.CAR_SIDE) WeatherSize.CAR_SIDE else WeatherSize.CAR),
            )
        }
    }

    private fun settle() { repeat(3) { compose.waitForIdle(); compose.mainClock.advanceTimeBy(200) }; compose.waitForIdle() }
    private fun nodes(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes()
    private fun box(tag: String): Rect = nodes(tag).single().boundsInRoot
    private fun named(name: String): SemanticsNode = compose.onNode(hasContentDescription(name)).fetchSemanticsNode()
    private fun state(name: String) = named(name).config.getOrNull(SemanticsProperties.StateDescription)
    private fun light(tag: String): Int { val b = box(tag); val p = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot; val c = b.center - p.topLeft
        // not on a scratch
        return compose.onNodeWithTag("phone").captureToImage().asAndroidBitmap().getPixel((c.x - b.width * 0.32f).toInt(), (c.y + b.height * 0.1f).toInt()) }
    private fun bright(c: Int) = maxOf(c shr 16 and 255, c shr 8 and 255, c and 255)
    private fun green(c: Int) = (c shr 8 and 255) > 150 && (c shr 16 and 255) < 120
    private fun amber(c: Int) = (c shr 16 and 255) > 180 && (c shr 8 and 255) in 100..200 && (c and 255) < 60
    private fun red(c: Int) = (c shr 16 and 255) > 180 && (c shr 8 and 255) < 100

    @Test fun `what the light over the round key says`() {
        val cases = listOf(
            playing to AirLed.PLAYS, playing.copy(isPlaying = false) to AirLed.WAITS, playing.copy(isPlaying = false, buffering = true) to AirLed.CONNECTS,
            playing.copy(offline = true) to AirLed.SILENT, playing.copy(failed = true) to AirLed.SILENT, playing.copy(isPlaying = false, off = true) to AirLed.OFF, PlayerUi() to AirLed.OFF,
        )
        for ((of, led) in cases) assertEquals(of.toString(), led, AirLed.of(of))
        show()
        assertTrue(green(light("led-air"))); assertTrue(green(light("led-eq"))); assertTrue("dark", bright(light("led-rec")) < 90)
        ui = playing.copy(isPlaying = false); settle(); assertTrue(amber(light("led-air")))
        ui = playing.copy(isPlaying = false, off = true); eqOn = false; settle()
        assertTrue(bright(light("led-air")) < 90); assertTrue(bright(light("led-eq")) < 90)
        ui = playing; rec = RecState(canRecord = true, recording = true, seconds = 84); settle()
        assertTrue(red(light("led-rec"))); assertTrue("red is the recording's alone", green(light("led-air")))
    }

    @Test fun `the light blinks while it connects`() {
        ui = playing.copy(isPlaying = false, buffering = true); show()
        val seen = HashSet<Boolean>()
        repeat(16) { seen += bright(light("led-air")) > 150; compose.mainClock.advanceTimeBy(150); compose.waitForIdle() }
        assertEquals(setOf(true, false), seen)
    }

    @Test fun `what the word of the lyrics says and does`() {
        show()
        fun can() = named("Текст песни").config.getOrNull(SemanticsActions.OnClick) != null
        for (k in listOf(Kind.UP, Kind.SIDE, Kind.CAR, Kind.CAR_SIDE)) {
            kind = k; size = if (k == Kind.UP || k == Kind.CAR) DpSize(360.dp, 780.dp) else DpSize(780.dp, 360.dp); ready = true; synced = true; open = null; settle()
            assertEquals("по времени", state("Текст песни")); assertTrue(can())
            val place = named("Текст песни").boundsInRoot
            synced = false; settle(); assertEquals("без времени", state("Текст песни")); assertEquals("$k", place, named("Текст песни").boundsInRoot)
            ready = false; settle(); assertEquals("нет", state("Текст песни")); assertFalse(can()); assertEquals("nothing jumps when a text is found, $k", place, named("Текст песни").boundsInRoot)
            ready = true; synced = true; open = Destination.Lyrics; settle(); assertEquals("открыт", state("Текст песни"))
            events.clear(); compose.onNode(hasContentDescription("Текст песни")).performClick(); settle(); assertEquals(1, events.size)
        }
    }

    @Test fun `the word breathes while it plays and is steady else`() {
        assertEquals(0.62f, Breath.at(0), 0.001f); assertEquals(0.81f, Breath.at(750), 0.001f); assertEquals(1f, Breath.at(1_500), 0.001f); assertEquals(0.81f, Breath.at(2_250), 0.001f)
        show()
        fun sum(): Long { val b = named("Текст песни").boundsInRoot; val p = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot; val m = compose.onNodeWithTag("phone").captureToImage().toPixelMap()
            var s = 0L; for (x in b.left.toInt() until b.right.toInt()) for (y in b.top.toInt() until b.bottom.toInt()) s += (m[x - p.left.toInt(), y - p.top.toInt()].red * 255).toLong(); return s }
        fun looks(n: Int, step: Long): Set<Long> { val seen = LinkedHashSet<Long>(); repeat(n) { seen += sum(); compose.mainClock.advanceTimeBy(step); compose.waitForIdle() }; return seen }
        assertTrue("it breathes", looks(6, 400).size >= 4)
        ui = playing.copy(isPlaying = false); settle(); assertEquals("steady on pause", 1, looks(5, 400).size)
        ui = playing; synced = false; settle(); assertEquals("steady without the times", 1, looks(5, 400).size)
        synced = true; kind = Kind.CAR; settle(); assertTrue("in the car too", looks(6, 400).size >= 4)
        compose.mainClock.advanceTimeBy(10_000); settle(); assertEquals("three breaths and then steady", 1, looks(5, 400).size)
        ui = playing.copy(track = "Another - One"); settle(); assertTrue("anew for another song", looks(6, 400).size >= 4)
    }

    @Test fun `what EQ says`() {
        show()
        for (k in listOf(Kind.UP, Kind.SIDE)) {
            kind = k; size = if (k == Kind.UP) DpSize(360.dp, 780.dp) else DpSize(780.dp, 360.dp); eqOn = true; open = null; settle()
            assertEquals("включён", state("Эквалайзер")); assertTrue(green(light("led-eq")))
            eqOn = false; settle(); assertEquals("выключен", state("Эквалайзер")); assertTrue(bright(light("led-eq")) < 90)
            open = Destination.Eq; settle(); assertEquals("выключен, открыт", state("Эквалайзер")); assertTrue("the page is open, the sound is not changed", bright(light("led-eq")) < 90)
            eqOn = true; settle(); assertEquals("включён, открыт", state("Эквалайзер"))
        }
    }

    @Test fun `each key does its own`() {
        show()
        fun press(name: String, does: String) { events.clear(); compose.onNode(hasContentDescription(name)).performClick(); settle(); assertEquals(name, listOf(does), events.toList()) }
        press("Эквалайзер", "eq"); press("Запись", "rec"); press("Предыдущая", "prev"); press("Следующая", "next"); press("Пауза", "play")
        own = RecPlayState(id = "1", playing = true, posMs = 4_000, durMs = 250_000); settle(); compose.onNode(androidx.compose.ui.test.hasText("РАДИО", substring = true)).performClick(); settle(); assertEquals("radio", events.last())
        kind = Kind.SIDE; size = DpSize(780.dp, 360.dp); back = true; settle()
        for ((n, d) in listOf("Эквалайзер" to "eq", "Запись" to "rec", "Предыдущая" to "prev", "Следующая" to "next", "Пауза" to "play")) press(n, d)
    }

    private fun boxes(vararg names: String) = names.associateWith { named(it).boundsInRoot }

    @Test fun `every key is as big as a finger and none lies over another`() {
        show()
        val wrong = ArrayList<String>()
        for ((k, sizes) in mapOf(
            Kind.UP to listOf(320 to 640, 360 to 780, 412 to 915), Kind.CAR to listOf(320 to 640, 360 to 780, 412 to 915),
            Kind.SIDE to listOf(640 to 320, 780 to 360, 915 to 412), Kind.CAR_SIDE to listOf(640 to 320, 780 to 360, 915 to 412),
        )) for ((w, h) in sizes) for (f in listOf(1f, 1.3f)) for (left in if (w > h) listOf(false, true) else listOf(false)) for (b in if (k == Kind.SIDE) listOf(false, true) else listOf(false)) {
            kind = k; size = DpSize(w.dp, h.dp); letters = f; ButtonSide.put(left); back = b; settle()
            val where = "$k $w x $h letters $f left $left back $b"
            val phone = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot
            val play = named("Пауза").boundsInRoot
            val keys = boxes("Запись", "Предыдущая", "Следующая", "Пауза") + if (k == Kind.UP || k == Kind.SIDE) boxes("Эквалайзер") else emptyMap()
            for ((n, r) in keys) {
                if (r.width < 47.5f || r.height < 47.5f) wrong += "$where: $n is ${r.width} x ${r.height}"
                if (r.left < phone.left - 0.5f || r.right > phone.right + 0.5f || r.bottom > phone.bottom + 0.5f || r.top < phone.top) wrong += "$where: $n over the edge $r"
                if (n !in setOf("Предыдущая", "Следующая", "Пауза")) for ((o, q) in keys) if (o != n && minOf(r.right, q.right) - maxOf(r.left, q.left) > 0.5f && minOf(r.bottom, q.bottom) - maxOf(r.top, q.top) > 0.5f) wrong += "$where: $n lies over $o"
            }
            if (!(keys.getValue("Предыдущая").center.x < play.center.x && play.center.x < keys.getValue("Следующая").center.x)) wrong += "$where: the order is another"
            if (w > h) {
                val r = keys.getValue("Запись"); if (if (left) r.center.x > play.center.x else r.center.x < play.center.x) wrong += "$where: the recording is not at the outer edge"
                val side = box("side-keys"); if (left != (side.left < phone.center.x)) wrong += "$where: the keys are on the other side"
                for (tag in listOf("upper-display", "lower-display")) { val d = box(tag); if (d.left < phone.left || d.right > phone.right + 0.5f || d.top < phone.top || d.bottom > phone.bottom + 0.5f) wrong += "$where: $tag $d" }
            }
            if (k == Kind.SIDE) {
                val bars = box("side-bars"); val prev = keys.getValue("Предыдущая"); val sky = box("side-weather")
                if (!left && (bars.left < prev.left - 0.5f || bars.right > sky.left + 0.5f) || left && sky.right > bars.left + 0.5f) wrong += "$where: the bars $bars, the weather $sky, the key $prev"
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun `on the border the round key wins, its corners are the arrows'`() {
        show()
        val play = named("Пауза").boundsInRoot
        fun at(x: Float, y: Float): String { events.clear(); val p = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot; compose.onNodeWithTag("phone").performTouchInput { click(Offset(x - p.left, y - p.top)) }; settle(); return events.joinToString() }
        assertEquals("play", at(play.left + 2, play.center.y)); assertEquals("play", at(play.right - 2, play.center.y))
        assertEquals("prev", at(play.left - 6, play.center.y)); assertEquals("next", at(play.right + 6, play.center.y))
    }

    private fun texts(t: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes()
    private fun seen(t: String) = texts(t).isNotEmpty()
    private val word get() = box("word-frame")

    /** every state of the small line */
    private val lineStates = listOf<Pair<String, () -> Unit>>(
        "live" to { ui = playing; buffer.value = 6 }, "live, 99 s" to { ui = playing; buffer.value = 99 }, "buffered" to { ui = playing.copy(behindSec = 623); buffer.value = 623 },
        "paused" to { ui = playing.copy(isPlaying = false, behindSec = 130); buffer.value = 140 }, "connects" to { ui = playing.copy(isPlaying = false, buffering = true); buffer.value = 0 }, "no net" to { ui = playing.copy(isPlaying = false, offline = true) },
    )
    private val lineSizes = listOf(320 to 640, 360 to 780, 412 to 915, 800 to 1000)

    // D-283: each thing of the small line has its own place, by the axes of the keys
    @Test fun `the buffer is over the round key and the time of the recording over REC, whatever is on`() {
        show()
        val wrong = ArrayList<String>()
        for ((w, h) in lineSizes) for (f in listOf(1f, 1.3f)) for (l in listOf("ru", "en", "es", "pt", "uk", "kk")) {
            size = DpSize(w.dp, h.dp); letters = f; language = l
            ui = playing.copy(stationName = "Радио Дача Супердискотека всех времён"); rec = RecState(canRecord = true); settle()
            val display = box("display"); val first = word
            // 360 dp is the phone of the sketch: the note is there (LYRICS is a letter longer)
            if (w >= 360 && f == 1f && (l != "en" || w > 360) && !seen("♪")) wrong += "$w $l: no note"
            for ((name, set) in lineStates) for (time in listOf<Int?>(null, 84, 1_724, 3_744)) for ((r, s) in listOf(true to true, true to false, false to false)) {
                if (l != "ru" && (time != 1_724 || !s)) continue
                set(); ready = r; synced = s; rec = RecState(canRecord = true, recording = time != null, seconds = time ?: 0); settle()
                val where = "$w x $h letters $f $l $name $time $r $s"
                val play = (box("led-air").left + box("led-air").right) / 2
                val key = (box("led-rec").left + box("led-rec").right) / 2
                val said = nodes("line-buffer").single().children.single().boundsInRoot
                if (kotlin.math.abs(said.center.x - play) > 1f) wrong += "$where: the buffer ${said.center.x}, the key $play"
                if (kotlin.math.abs(word.left - first.left) > 0.5f || kotlin.math.abs(word.width - first.width) > 0.5f) wrong += "$where: the word $word was $first"
                if (said.right > word.left || said.left < display.left + 1) wrong += "$where: the buffer $said, the word $word"
                val t = nodes("line-time").singleOrNull()?.children?.single()?.boundsInRoot
                if ((t == null) != (time == null)) wrong += "$where: the time is $t"
                if (t != null) {
                    if (time!! < 3_600 && kotlin.math.abs(t.center.x - key) > 1f) wrong += "$where: the time ${t.center.x}, the key $key"
                    if (t.left < word.right || t.right > display.right - 1) wrong += "$where: the time $t, the word $word, the display $display"
                }
                if (ready && !nodes("phone").isEmpty() && box("display") != display) wrong += "$where: the display is another"
            }
        }
        assertEquals("", wrong.distinct().take(25).joinToString("\n"))
    }

    @Test fun `what has no room goes - the codec, the bitrate, then ON AIR, then the note`() {
        fun at(k: Float) = InfoPlaces.Widths(70 * k, 28 * k, 48 * k, 60 * k, 108 * k, 58 * k, 45 * k, 46 * k)
        fun of(wide: Float, more: Float = 1f) = InfoPlaces.of(wide / 2, wide - 17, wide + 8, 4f) { at(it * more) }
        of(324f).let { assertEquals(InfoPlaces.Stream.WHOLE, it.stream); assertEquals((70 + 132) / 2f, it.air!!, 0.1f); assertTrue(it.note); assertEquals(1f, it.scale, 0f) }
        of(284f).let { assertEquals(InfoPlaces.Stream.RATE, it.stream); assertEquals((28 + 112) / 2f, it.air!!, 2f); assertFalse(it.note) }
        of(284f, 1.3f).let { assertTrue(it.scale < 1f) }
        InfoPlaces.of(90f, 307f, 332f, 4f, ::at).let { assertEquals(InfoPlaces.Stream.NONE, it.stream); assertEquals(30f, it.air!!, 0.1f) }
        InfoPlaces.of(70f, 307f, 332f, 4f, ::at).let { assertEquals(InfoPlaces.Stream.RATE, it.stream); assertEquals("nothing but the bitrate before the buffer", null, it.air) }
    }

    @Test fun `on its side the running song does not touch the time of the recording`() {
        show(); kind = Kind.SIDE; size = DpSize(780.dp, 360.dp)
        val long = "Святослав Вакарчук та Shumei - Там де немає людей, і ще довша назва цієї пісні, щоб вона бігла аж до самого краю рядка"
        ui = playing.copy(track = long); rec = RecState(canRecord = true, recording = true, title = long, seconds = 8); settle()
        // what is seen of it: the bounds are cut by the window it runs in
        val song = texts(long).maxOf { it.boundsInRoot.right }; val time = box("rec-time").left
        assertTrue("it runs to the edge", song > box("rec-time").left - 40)
        assertTrue("$song, $time", time - song >= 8 * SIDE_SCALE - 0.5f)
    }

    /** D-286. As dense as a phone: with one pixel to a point each letter is rounded up. */
    @Config(qualifiers = "w1000dp-h1100dp-xxhdpi")
    @Test fun `on the air the bitrate is seen beside ON AIR`() {
        show(dense = 3f)
        for ((w, h) in lineSizes) for (l in listOf("ru", "en", "es", "pt", "uk", "kk")) for ((rate, whole) in listOf("128K" to "128K · AAC", "320K" to "320K · MP3")) for (sec in listOf(6, 99)) {
            size = DpSize(w.dp, h.dp); letters = 1f; language = l
            ui = playing.copy(info = UiText.Raw(whole)); buffer.value = sec; rec = RecState(canRecord = true); settle()
            assertTrue("$w $l $whole $sec: no ON AIR", seen("ON AIR"))
            assertTrue("$w $l $whole $sec", if (w >= 360) seen(whole) else seen(whole) || seen(rate))
        }
    }

    @Test fun `a line of the recording runs on the first three places, the word and the time stay`() {
        show()
        val was = word
        rec = RecState(canRecord = true, message = UiText.Raw("Песня не сохранена: у неё нет начала. REC ещё раз — записать с этого места"), refusedAt = android.os.SystemClock.uptimeMillis()); settle()
        assertFalse(seen("320K")); assertTrue(nodes("line-buffer").isEmpty()); assertEquals(was, word)
        val line = texts("Песня не сохранена").single()
        assertTrue("it is read aloud", compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        // at once, though the name and the song take turns with it
        fun look() = compose.onNodeWithTag("phone").captureToImage().asAndroidBitmap().let { p -> val d = box("display"); val top = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot.topLeft
            IntArray((was.left - d.left).toInt() * was.height.toInt()).also { p.getPixels(it, 0, (was.left - d.left).toInt(), (d.left - top.x).toInt(), (was.top - top.y).toInt(), (was.left - d.left).toInt(), was.height.toInt()) }.toList() }
        val stands = look(); compose.mainClock.advanceTimeBy(5_000); compose.waitForIdle(); assertFalse("it runs", stands == look())
        // and to its end while it is there
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        for (l in listOf("ru", "en", "es", "pt", "uk", "kk")) for (f in listOf(1f, 1.3f)) for (what in listOf(app.smradio.R.string.rec_not_whole, app.smradio.R.string.rec_not_a_song)) {
            val t = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(l)) }).getString(what)
            language = l; letters = f; size = DpSize(320.dp, 640.dp); rec = rec.copy(message = UiText.Raw(t)); settle()
            val over = texts(t).single().size.width - (word.left - box("display").left - 14)
            val needs = MarqueeTiming.START_PAUSE_MS + MarqueeTiming.forwardMs(over, 30f)
            assertTrue("$l $f: needs $needs", needs <= app.smradio.playback.rec.RecPress.saidMs(t.length))
        }
        language = "ru"; letters = 1f; size = DpSize(360.dp, 780.dp)
        rec = RecState(canRecord = true); settle(); assertTrue(seen("320K"))
    }

    @Test fun `what stays for long gives the buffer back`() {
        show(); sleep = System.currentTimeMillis() + 600_000; settle()
        assertTrue("the timer", seen("СОН")); assertFalse(seen("320K"))
        compose.mainClock.advanceTimeBy(11_000); compose.waitForIdle(); assertFalse(seen("СОН")); assertEquals(1, nodes("line-buffer").size)
        compose.mainClock.advanceTimeBy(16_000); compose.waitForIdle(); assertTrue("again", seen("СОН"))
    }

    @Test fun `three red flashes over REC and on it, in every look of the player`() {
        show()
        for (k in Kind.entries) {
            kind = k; size = if (k == Kind.UP || k == Kind.CAR) DpSize(360.dp, 780.dp) else DpSize(780.dp, 360.dp); rec = RecState(canRecord = true); settle()
            rec = RecState(canRecord = true, message = UiText.Raw("нет"), refusedAt = android.os.SystemClock.uptimeMillis()); compose.waitForIdle()
            compose.mainClock.advanceTimeBy(100); compose.waitForIdle()
            val lit = ArrayList<Boolean>()
            repeat(8) { lit += red(light("led-rec")); compose.mainClock.advanceTimeBy(250); compose.waitForIdle() }
            assertEquals("$k", listOf(true, false, true, false, true, false, false, false), lit)
        }
    }

    @Test fun `the name has the whole display, the delay is said once`() {
        ui = playing.copy(behindSec = 623, stationName = "ДИСКОТЕКА 90-Х"); buffer.value = 623; show()
        assertTrue(texts("ДИСКОТЕКА 90-Х").single().size.width > 100); assertEquals(1, texts("10:23").size); assertFalse(seen("БУФЕР 10")); assertFalse(seen("ON AIR"))
        ui = playing; settle(); assertTrue(seen("ON AIR"))
    }

    // D-284
    @Test fun `the word of the lyrics is a button only when there is something to open`() {
        show()
        fun edge(): Int { val p = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot; val b = word; return compose.onNodeWithTag("phone").captureToImage().asAndroidBitmap().getPixel((b.left - p.left + 10).toInt(), (b.top - p.top).toInt()) }
        fun inside(): Int { val p = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot; val b = word; return compose.onNodeWithTag("phone").captureToImage().asAndroidBitmap().getPixel((b.left - p.left + 3).toInt(), (b.center.y - p.top).toInt()) }
        for (k in listOf(Kind.UP, Kind.SIDE)) {
            kind = k; size = if (k == Kind.UP) DpSize(360.dp, 780.dp) else DpSize(780.dp, 360.dp); ui = playing.copy(isPlaying = false); ready = true; synced = true; open = null; settle()
            assertTrue("$k timed", amber(edge())); assertTrue(bright(inside()) < 60)
            synced = false; settle(); assertTrue("$k plain", green(edge()))
            ready = false; settle(); assertTrue("$k none", bright(edge()) < 60)
            ready = true; synced = true; open = Destination.Lyrics; settle(); assertTrue("$k open", amber(inside()))
            if (k == Kind.UP) { assertEquals(18f, word.height, 1f); assertTrue(named("Текст песни").boundsInRoot.let { it.height >= 48f && it.width >= 48f }) }
        }
    }

    @Test fun `on its side the bars stand before EQ and the letters of the four keys are alike`() {
        kind = Kind.SIDE; size = DpSize(780.dp, 360.dp); show()
        for (l in listOf("ru", "en", "es", "pt", "uk", "kk")) for (f in listOf(1f, 1.3f)) for ((w, h) in listOf(640 to 320, 780 to 360, 915 to 412)) {
            language = l; letters = f; size = DpSize(w.dp, h.dp); settle()
            val side = box("side-keys")
            val eq = texts("EQ").map { it.boundsInRoot }.single { it.left >= side.left }
            val rows = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("letters") { it.config.getOrNull(SemanticsProperties.Text) != null }, useUnmergedTree = true).fetchSemanticsNodes()
                .filter { it.boundsInRoot.left >= side.left && it.boundsInRoot.top > box("upper-display").bottom && it.boundsInRoot.bottom < named("Пауза".takeIf { l == "ru" } ?: pauseName()).boundsInRoot.top && it.config[SemanticsProperties.Text].first().text.length > 1 }
            val high = rows.map { it.boundsInRoot.height }
            if (w > 700) { assertTrue("$l $f $w: $high", rows.size == 4 && high.max() - high.min() <= 1f); assertEquals("$l $f $w", 2, rows.map { (it.boundsInRoot.center.y / 3).toInt() }.distinct().size) }
            val sign = box("eq-sign"); assertTrue("$l $f $w $sign $eq", sign.right <= eq.left && kotlin.math.abs(sign.center.y - eq.center.y) < 3)
        }
    }
    private fun pauseName(): String { val c = Configuration(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        return androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().createConfigurationContext(c).getString(PlayerIcon.PAUSE.label) }

    @Test fun `the panel is at most 26 dp higher than it was`() {
        show()
        val phone = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot
        // the old one took 170 of 780, without the lines of the theme
        assertTrue("${phone.bottom - box("display").top}", phone.bottom - (box("display").top - 5) <= 170 + 26)
    }

    /** such signs come from another font of the phone, and its lines are higher */
    @Test fun `a sign of another font in a name or a song moves nothing`() {
        show()
        for (k in Kind.entries) {
            kind = k; size = if (k == Kind.UP || k == Kind.CAR) DpSize(360.dp, 780.dp) else DpSize(780.dp, 360.dp); ui = playing; settle()
            val tag = if (k == Kind.UP || k == Kind.CAR) "display" else "lower-display"
            val plain = box(tag)
            for (t in listOf("● ЗАПИСЬ", "ヒット曲", "🎵 Hits", "อาหาร")) { ui = playing.copy(stationName = t, track = t); settle(); assertEquals("$k $t", plain, box(tag)) }
        }
    }

    @Test fun `the side of the keys is chosen in the settings`() {
        compose.setContent { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { LookSettings(InterfaceLook()) } }
        assertFalse(ButtonSide.left)
        compose.onNodeWithText("СЛЕВА").performScrollTo().performClick(); compose.waitForIdle(); assertTrue(ButtonSide.left)
        compose.onNodeWithText("СПРАВА").performScrollTo().performClick(); compose.waitForIdle(); assertFalse(ButtonSide.left)
    }

    /** to look at: with SHOTS set */
    @Test fun `pictures of it`() {
        val dir = System.getenv("SHOTS") ?: return
        show()
        fun shot(name: String) { settle(); File(dir, "k-$name.png").outputStream().use { compose.onNodeWithTag("phone").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val heights = listOf(6, 8, 8, 8, 5, 4, 6, 8, 8, 7, 4, 4, 8, 8, 8, 6)
        app.smradio.playback.dsp.SpectrumBus.levels = app.smradio.playback.dsp.SoundLevels { _, _, into -> for (i in into.indices) into[i] = heights[i] * 3.5f - 0.1f; 0L }
        val states = listOf<Pair<String, () -> Unit>>(
            "1play" to {}, "2pause" to { ui = playing.copy(isPlaying = false, behindSec = 130) }, "3connect" to { ui = playing.copy(isPlaying = false, buffering = true) }, "4net" to { ui = playing.copy(isPlaying = false, offline = true) },
            "5off" to { ui = playing.copy(isPlaying = false, off = true); eqOn = false }, "6rec" to { rec = RecState(canRecord = true, recording = true, seconds = 84) },
            "7own" to { own = RecPlayState(id = "1", playing = true, posMs = 4_000, durMs = 250_000); ready = true; synced = false }, "8text" to { open = Destination.Lyrics; back = true; ready = true }, "9bare" to { weather = null; ready = false },
            "a-buffered" to { ui = playing.copy(behindSec = 623, stationName = "ДИСКОТЕКА 90-Х"); rec = RecState(canRecord = true, recording = true, seconds = 84) }, "b-hours" to { ui = playing.copy(behindSec = 623); rec = RecState(canRecord = true, recording = true, seconds = 3_744) },
            "c-refused" to { ui = playing.copy(behindSec = 623); rec = RecState(canRecord = true, message = UiText.Raw("Песня не сохранена: у неё нет начала. REC ещё раз — записать с этого места"), refusedAt = android.os.SystemClock.uptimeMillis()) },
        )
        for (l in listOf("ru", "en", "es", "pt", "uk", "kk")) for (k in Kind.entries) {
            kind = k; size = if (k == Kind.UP || k == Kind.CAR) DpSize(320.dp, 640.dp) else DpSize(640.dp, 320.dp); language = l; letters = 1.3f; back = true; ButtonSide.put(l in setOf("en", "uk"))
            rec = RecState(canRecord = true, recording = true, seconds = 84); weather = if (l == "en") 38.0 else -25.0
            shot("lang-$l-$k")
        }
        language = "ru"; letters = 1f; ButtonSide.put(false)
        for (p in UiPalette.entries) for (k in listOf(Kind.UP, Kind.SIDE)) {
            ThemePalette.current = p; kind = k; size = if (k == Kind.UP) DpSize(360.dp, 780.dp) else DpSize(780.dp, 360.dp); rec = RecState(canRecord = true); weather = -12.0; open = Destination.Eq
            shot("pal-$p-$k")
        }
        ThemePalette.current = UiPalette.GREEN
        for (k in Kind.entries) for ((n, set) in states) {
            kind = k; size = if (k == Kind.UP || k == Kind.CAR) DpSize(360.dp, 780.dp) else DpSize(780.dp, 360.dp)
            ui = playing; rec = RecState(canRecord = true); own = RecPlayState(); eqOn = true; ready = true; synced = true; open = null; back = false; weather = -12.0
            set(); shot("$k-$n")
        }
    }
}
