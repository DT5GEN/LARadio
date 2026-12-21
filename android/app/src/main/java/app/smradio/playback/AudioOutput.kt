package app.smradio.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Where the sound goes, for the log: a stutter in the file and a stutter on the way to the headphones look the same. */
object AudioOutput {
    fun describe(context: Context): String {
        val devices = context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        return nameOf(devices.map { it.type })
    }

    /** The system sends music to the connected device, to the speaker only when there is none. */
    internal fun nameOf(types: List<Int>): String = when {
        types.any { it == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it == AudioDeviceInfo.TYPE_BLE_HEADSET || it == AudioDeviceInfo.TYPE_BLE_SPEAKER } -> "Bluetooth"
        types.any { it == AudioDeviceInfo.TYPE_USB_HEADSET || it == AudioDeviceInfo.TYPE_USB_DEVICE } -> "USB"
        types.any { it == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it == AudioDeviceInfo.TYPE_WIRED_HEADSET } -> "провод"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER in types -> "динамик"
        else -> "неизвестно"
    }
}
