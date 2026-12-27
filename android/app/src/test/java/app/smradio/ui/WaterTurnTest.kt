package app.smradio.ui

import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.smradio.weather.GlassTurn
import app.smradio.weather.LiveDrops
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor

/** The water outlives the screen, and the sensor works only while there is water to move. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w360dp-h640dp-mdpi")
class WaterTurnTest {
    @get:Rule val compose = createComposeRule()

    private val manager = ApplicationProvider.getApplicationContext<android.content.Context>().getSystemService(SensorManager::class.java)
    private val gravity: Sensor = ShadowSensor.newInstance(Sensor.TYPE_GRAVITY)

    @Test fun `the same water in all four turns, a new glass in a window of another size`() {
        val keeper = GlassKeeper()
        val live = keeper.liveOf(GlassTurn.of(0, 384f, 832f))
        live.drops.put(LiveDrops.Drop(100f, 200f, 3f))
        for (r in 1..3) assertSame(live, keeper.liveOf(if (r % 2 == 0) GlassTurn.of(r, 384f, 832f) else GlassTurn.of(r, 832f, 384f)))
        assertEquals(3, live.turn.rotation)
        assertEquals(100f, live.drops.drops.single().x)
        assertNotSame(live, keeper.liveOf(GlassTurn.of(0, 384f, 410f)))
    }

    @Test fun `the ice stays scraped off after a turn`() {
        val keeper = GlassKeeper()
        keeper.iceOf(GlassTurn.of(0, 384f, 832f)).scrape(40f, 100f, 40f, 160f)
        val side = GlassTurn.of(1, 832f, 384f)
        assertEquals(1f, keeper.iceOf(side).clearAt(side.screenX(40f, 130f), side.screenY(40f, 130f)), 0.01f)
        assertSame(keeper.iceOf(side), keeper.iceOf(side))
    }

    @Test fun `the sensor works on screen while there is water, and no longer`() {
        shadowOf(manager).addSensor(gravity)
        val live = GlassKeeper().liveOf(GlassTurn.of(0, 360f, 640f))
        live.drops.put(LiveDrops.Drop(200f, 200f, 12f))
        val visible = MutableStateFlow(true)
        var shown by mutableStateOf(true)
        val fog = mutableFloatStateOf(0f)
        fun listeners() = shadowOf(manager).listeners.size
        fun wait(ms: Long) { compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }
        compose.mainClock.autoAdvance = false
        compose.setContent { CompositionLocalProvider(LocalOnScreen provides visible) { LiveGlassFrames(live, shown, 0f, fog) } }
        wait(300)
        assertEquals(1, listeners())
        // held on its left side: the drop runs to the left
        shadowOf(manager).sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(gravity).setValues(floatArrayOf(9.81f, 0f, 0f)).build())
        val x = live.drops.drops.maxBy { it.r }.x
        // looked at on the way: a quick drop is over the edge before the two seconds end, and only its beads are left
        var ran = false
        for (i in 1..20) { wait(100); if (live.drops.drops.any { it.r > 4 && it.x < x - 10 }) { ran = true; break } }
        assertTrue("to the left of $x", ran)
        visible.value = false
        compose.waitForIdle(); shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("in the background", 0, listeners())
        visible.value = true
        repeat(5) { wait(300) }
        assertEquals(1, listeners())
        compose.runOnIdle { shown = false }
        // a busy computer composes a few frames later
        var steps = 0
        while (listeners() > 0 && steps++ < 20) wait(50)
        assertEquals("the glass is off", 0, listeners())
    }
}
