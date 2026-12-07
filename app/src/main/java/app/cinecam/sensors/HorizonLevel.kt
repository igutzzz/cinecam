package app.cinecam.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.atan2

/**
 * Camera roll for the landscape-locked app: the angle of world "up" in the screen plane.
 * Stable with the phone upright (how it films), unlike getOrientation's roll, which degenerates there.
 */
class HorizonLevel(context: Context) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val r = FloatArray(9)

    private val _roll = MutableStateFlow(0f)
    val rollDeg: StateFlow<Float> = _roll

    fun start() { sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) } }
    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(r, e.values)
        // Row 3 of R is world "up" expressed in device coordinates.
        _roll.value = rollDeg(r[6], r[7])
    }

    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}

    companion object {
        /** Landscape with the top of the phone to the left: level means up = +x. */
        fun rollDeg(upX: Float, upY: Float) = Math.toDegrees(atan2(upY, upX).toDouble()).toFloat()
    }
}
