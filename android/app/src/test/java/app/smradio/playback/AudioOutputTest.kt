package app.smradio.playback

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/** The log names where the sound goes: the headphones when they are connected, not the speaker beside them. */
class AudioOutputTest {
    private val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER

    @Test fun `a connected device wins over the speaker`() {
        assertEquals("Bluetooth", AudioOutput.nameOf(listOf(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertEquals("USB", AudioOutput.nameOf(listOf(speaker, AudioDeviceInfo.TYPE_USB_HEADSET)))
        assertEquals("провод", AudioOutput.nameOf(listOf(speaker, AudioDeviceInfo.TYPE_WIRED_HEADPHONES)))
    }

    @Test fun `the speaker alone, and nothing known`() {
        assertEquals("динамик", AudioOutput.nameOf(listOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, speaker)))
        assertEquals("неизвестно", AudioOutput.nameOf(emptyList()))
    }
}