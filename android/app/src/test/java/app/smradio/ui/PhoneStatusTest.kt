package app.smradio.ui

import android.provider.Settings
import app.smradio.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The signs beside the clock and what the board under it says. */
class PhoneStatusTest {
    @Test fun `the battery has one, two or three cells`() {
        val cells = mapOf(0 to 1, 14 to 1, 15 to 1, 45 to 1, 46 to 2, 75 to 2, 76 to 3, 100 to 3)
        for ((percent, n) in cells) assertEquals("$percent %", n, BatteryCells.shown(percent, charging = false, step = 5))
    }

    @Test fun `it is red below 15 percent, as before`() {
        assertTrue(ClockAndBattery("03:27", PhoneState(battery = 14)).low)
        assertFalse(ClockAndBattery("03:27", PhoneState(battery = 15)).low)
        assertFalse("unknown", ClockAndBattery("03:27", PhoneState(battery = null)).low)
    }

    @Test fun `on the charger the cells fill in a circle, a full battery stands still`() {
        assertEquals(listOf(1, 2, 3, 1, 2, 3), (0..5).map { BatteryCells.shown(50, charging = true, step = it) })
        assertEquals(listOf(3, 3, 3, 3), (0..3).map { BatteryCells.shown(100, charging = true, step = it) })
        assertEquals("the animations of the phone are off", 2, BatteryCells.shown(50, charging = true, step = null))
    }

    @Test fun `the cells move only on the charger, not full and with the animations on`() {
        assertTrue(BatteryCells.moves(PhoneState(battery = 50, charging = true), animations = true))
        assertFalse(BatteryCells.moves(PhoneState(battery = 50, charging = false), animations = true))
        assertFalse(BatteryCells.moves(PhoneState(battery = 100, charging = true), animations = true))
        assertFalse(BatteryCells.moves(PhoneState(battery = 50, charging = true), animations = false))
        assertFalse(BatteryCells.moves(PhoneState(battery = null, charging = true), animations = true))
    }

    @Test fun `the kind of the network`() {
        assertEquals(Net.NONE, Net.of(internet = false, cellular = true, unmeteredKind = false))
        assertEquals(Net.MOBILE, Net.of(internet = true, cellular = true, unmeteredKind = false))
        assertEquals(Net.WIFI, Net.of(internet = true, cellular = false, unmeteredKind = true))
        assertEquals("a VPN over Wi-Fi keeps both", Net.WIFI, Net.of(internet = true, cellular = true, unmeteredKind = true))
    }

    @Test fun `the board says what is on, and never that Wi-Fi is off when it only has no network`() {
        assertEquals(R.string.board_wifi_on, Board.net(PhoneState(net = Net.WIFI, wifiOn = true)))
        assertEquals(R.string.board_wifi_off_mobile, Board.net(PhoneState(net = Net.MOBILE, wifiOn = false)))
        assertEquals(R.string.board_wifi_idle_mobile, Board.net(PhoneState(net = Net.MOBILE, wifiOn = true)))
        assertEquals(R.string.board_no_net, Board.net(PhoneState(net = Net.NONE, wifiOn = true)))
        assertEquals(R.string.board_gps_on, Board.gps(PhoneState(gps = true)))
        assertEquals(R.string.board_gps_off, Board.gps(PhoneState(gps = false)))
    }

    @Test fun `the button of Wi-Fi leads to the window over the app, on Android 8 and 9 to the settings`() {
        assertEquals(Settings.Panel.ACTION_WIFI, Board.wifiPages(29).first())
        assertEquals(Settings.ACTION_WIFI_SETTINGS, Board.wifiPages(28).first())
        assertEquals("when there is no such window", Settings.ACTION_WIFI_SETTINGS, Board.wifiPages(34).last())
        assertEquals(R.string.board_wifi_window, Board.wifiButton(29))
        assertEquals(R.string.board_settings, Board.wifiButton(28))
    }

    @Test fun `the drawings are even`() {
        for (g in Glyph.entries) assertEquals("$g", 1, g.rows.map { it.length }.distinct().size)
        assertEquals("the battery is as wide with any cells", 1, (1..3).flatMap { Glyph.battery(it) }.map { it.length }.distinct().size)
    }
}
