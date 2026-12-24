package app.smradio.weather

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs

/**
 * Where the phone is tilted, for the water on the glass ([Tilt]): the gravity sensor, or the accelerometer smoothed.
 * It works only between [start] and [stop]: while the app is on screen and there is water.
 */
class TiltSensor(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = manager?.run { getDefaultSensor(Sensor.TYPE_GRAVITY) ?: getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    private var listener: ((x: Float, y: Float) -> Unit)? = null
    private var x = 0f
    private var y = 0f
    private var first = true
    val works: Boolean get() = sensor != null

    /** [onTilt] is told the part of gravity along the glass, on the main thread, when it changes. */
    fun start(onTilt: (x: Float, y: Float) -> Unit) {
        if (sensor == null || listener != null) return
        listener = onTilt
        first = true
        manager.registerListener(this, sensor, PERIOD_US)
    }

    fun stop() {
        if (listener == null) return
        listener = null
        manager.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val nx = Tilt.x(e.values[0])
        val ny = Tilt.y(e.values[1])
        // the accelerometer feels every step and shake too
        val part = if (first || e.sensor.type == Sensor.TYPE_GRAVITY) 1f else 0.15f
        val toX = x + (nx - x) * part
        val toY = y + (ny - y) * part
        if (!first && e.sensor.type == Sensor.TYPE_GRAVITY && abs(toX - x) + abs(toY - y) < 0.01f) return
        first = false
        x = toX; y = toY
        listener?.invoke(x, y)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object { const val PERIOD_US = 66_000 }
}
