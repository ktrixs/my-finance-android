package app.myfinance.ui.land

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.atan2
import kotlin.math.hypot

/** Which way is down, as the phone is held. */
internal class Tilt {
    /** From the bottom of the screen, clockwise and in radians: 0 while the phone is held upright, and while it lies flat. */
    var down = 0f
        private set

    /** What the phone feels along its own sides, on a screen that is [turned] a number of quarters. */
    fun feels(x: Float, y: Float, turned: Int) {
        val (across, up) = when (turned) {
            Surface.ROTATION_90 -> -y to x
            Surface.ROTATION_180 -> -x to -y
            Surface.ROTATION_270 -> y to -x
            else -> x to y
        }
        // Lying on a table, no side of it is down.
        val upright = (hypot(across, up) / UPRIGHT).coerceIn(0f, 1f)
        val now = (atan2(across, up) * upright).coerceIn(-MOST, MOST)
        down += (now - down) * SOFTLY
    }

    private companion object {
        const val UPRIGHT = 4f
        const val MOST = 1.3f

        /** How much of each reading is taken over, so that a hand that trembles doesn't show. */
        const val SOFTLY = 0.2f
    }
}

/** Follows how the phone is held for as long as this is on screen and [follows]. Android asks for no permission for it. */
@Composable
internal fun rememberTilt(follows: Boolean): Tilt {
    val tilt = remember { Tilt() }
    val context = LocalContext.current
    val view = LocalView.current
    LifecycleResumeEffect(follows) {
        val sensors = if (follows) context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager else null
        val sensor = sensors?.run { getDefaultSensor(Sensor.TYPE_GRAVITY) ?: getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) = tilt.feels(event.values[0], event.values[1], view.display?.rotation ?: Surface.ROTATION_0)

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { sensors?.unregisterListener(listener) }
    }
    return tilt
}
