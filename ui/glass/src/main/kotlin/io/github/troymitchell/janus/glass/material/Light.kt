// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Where the light comes from, as a direction of length 1. Read while drawing, never while composing. */
internal val LocalLight = compositionLocalOf<State<Offset>> { mutableStateOf(direction(REST)) }

/** From above, a little from the left. In radians clockwise from straight up. */
private const val REST = -.55f

/** The light turns this much for each radian the phone is tilted sideways. */
private const val SHARE = .55f

/** A highlight that trembles with the hand looks nervous and costs a frame each time: about 4 degrees. */
private const val STEP = .07f

private fun direction(angle: Float) = Offset(sin(angle), -cos(angle))

/** The light stands still in the room, a little: the highlight wanders when the phone turns. */
@Composable
internal fun rememberLight(follow: Boolean): State<Offset> {
    val light = remember { mutableStateOf(direction(REST)) }
    val context = LocalContext.current
    LifecycleResumeEffect(follow, context) {
        val sensors = if (follow) context.getSystemService(SensorManager::class.java) else null
        val gravity = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        var smooth = Float.NaN
        var shown = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val tilt = event.values[0] / SensorManager.STANDARD_GRAVITY
                smooth = if (smooth.isNaN()) tilt else smooth + (tilt - smooth) * .15f
                if (abs(smooth - shown) * SHARE < STEP) return
                shown = smooth
                light.value = direction(REST + shown.coerceIn(-1f, 1f) * SHARE)
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        if (gravity != null) sensors.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose { sensors?.unregisterListener(listener) }
    }
    return light
}
