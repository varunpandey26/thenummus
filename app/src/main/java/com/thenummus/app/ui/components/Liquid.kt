package com.thenummus.app.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt

/**
 * How high the liquid stands for a given share of the coin, so the *area* filled matches the share
 * (a straight level would overstate the middle and understate the ends of a circle).
 * Returns the depth as a share of the diameter, 0 (empty) to 1 (full).
 */
fun liquidDepth(fraction: Float): Float {
    val f = fraction.coerceIn(0f, 1f)
    if (f == 0f || f == 1f) return f
    // Area of the part of a unit circle below a level at depth d (0..2 of the radius), as a share of π.
    fun share(d: Double): Double {
        val h = d - 1.0 // signed distance of the level from the centre
        return (acos(-h) + h * sqrt(1 - h * h)) / PI
    }
    var lo = 0.0
    var hi = 2.0
    repeat(40) {
        val mid = (lo + hi) / 2
        if (share(mid) < f) lo = mid else hi = mid
    }
    return ((lo + hi) / 4).toFloat()
}

/**
 * The liquid's motion: the surface leans to stay level with the ground, swings past and settles
 * like something heavy (honey more than water), and ripples after a shake.
 */
class Slosh {
    /** The surface's lean against the screen, in radians (clockwise positive). */
    var angle = 0f
        private set
    private var speed = 0f
    /** How stirred up the surface is, which sets how tall its waves are. */
    var energy = 0f
        private set
    /** Where the waves are along their travel. */
    var phase = 0f
        private set

    fun step(seconds: Float, target: Float, shake: Float) {
        val dt = seconds.coerceIn(0f, 0.05f)
        // Lean the short way round, so turning past upside down doesn't spin the liquid.
        var gap = (target - angle) % TWO_PI
        if (gap > PI) gap -= TWO_PI else if (gap < -PI) gap += TWO_PI
        speed += (STIFFNESS * gap - DAMPING * speed) * dt
        angle += speed * dt
        energy = min(MAX_ENERGY, (energy + abs(speed) * dt * 0.5f + shake * dt * 0.04f) * exp(-CALMING * dt))
        phase = (phase + dt * (2.2f + energy * 12f)) % TWO_PI
    }

    /** Wave height as a share of the radius: a gentle idle wave plus whatever movement stirred up. */
    fun waveHeight(): Float = IDLE_WAVE + energy

    private companion object {
        const val TWO_PI = (2 * PI).toFloat()
        const val STIFFNESS = 20f
        const val DAMPING = 3.2f
        const val CALMING = 1.6f
        const val MAX_ENERGY = 0.09f
        const val IDLE_WAVE = 0.018f
    }
}

/** The phone's tilt as the liquid should see it: the lean of "up" against the screen, in radians. */
fun tiltAngle(x: Float, y: Float): Float? {
    // Lying nearly flat, there's no clear "down" across the screen; keep the surface where it is.
    if (sqrt(x * x + y * y) < FLAT) return null
    return atan2(x, y)
}

private const val FLAT = 2.5f

/** True when the phone's animations are turned off (Accessibility → Remove animations). */
fun motionReduced(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/**
 * Runs [Slosh] from the phone's motion while the screen is in front of the user, and returns it.
 * The sensor is off whenever the app is in the background; nothing leaves the phone.
 */
@Composable
fun rememberSlosh(): LiveSlosh? {
    val context = LocalContext.current
    if (remember { motionReduced(context) }) return null
    val slosh = remember { Slosh() }
    // Bumped every frame so the drawing reads fresh values.
    val tick = remember { mutableFloatStateOf(0f) }
    val reading = remember { FloatArray(4) } // gravity x, gravity y, shake, have-reading
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    DisposableEffect(lifecycle) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accel = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                if (reading[3] == 0f) { reading[0] = x; reading[1] = y; reading[3] = 1f }
                // Smooth out hand jitter to get gravity; what's left over is a shake.
                reading[0] += (x - reading[0]) * 0.12f
                reading[1] += (y - reading[1]) * 0.12f
                val jolt = abs(sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH)
                reading[2] = reading[2] * 0.8f + jolt
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        fun start() = accel?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        fun stop() = sensors.unregisterListener(listener)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> start()
                Lifecycle.Event.ON_PAUSE -> stop()
                else -> Unit
            }
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); stop() }
    }

    LaunchedEffect(slosh) {
        var last = 0L
        var target = 0f
        while (true) {
            withFrameNanos { now ->
                val seconds = if (last == 0L) 0f else (now - last) / 1e9f
                last = now
                if (reading[3] != 0f) tiltAngle(reading[0], reading[1])?.let { target = it }
                slosh.step(seconds, target, reading[2])
                tick.floatValue = slosh.phase
            }
        }
    }
    return remember { LiveSlosh(slosh, tick) }
}

/** The motion plus a per-frame tick: drawing that calls [read] redraws every frame, without recomposing. */
class LiveSlosh(private val slosh: Slosh, private val tick: MutableFloatState) {
    fun read(): Slosh { tick.floatValue; return slosh }
}
