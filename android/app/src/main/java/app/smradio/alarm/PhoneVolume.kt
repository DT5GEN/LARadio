package app.smradio.alarm

import android.content.Context
import android.media.AudioManager
import app.smradio.debug.DebugLog

/** The volume of the alarms: read for the screen of the alarm, raised only when the listener presses for it. */
class PhoneVolume(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    fun read() = AlarmVolume(audio.getStreamVolume(AudioManager.STREAM_ALARM), audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))

    fun raise() {
        val v = read()
        DebugLog.i(AlarmStore.TAG, "прибавить громкость будильника: ${v.now} → ${v.better} из ${v.max}")
        runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, v.better, 0) }.onFailure { DebugLog.e(AlarmStore.TAG, "громкость не прибавлена", it) }
    }
}
