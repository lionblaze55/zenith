/*
 * Which way the phone is pointing, for the "point at the sky" mode.
 *
 * Android's rotation-vector sensor fuses the gyroscope, accelerometer and compass into the
 * phone's orientation relative to east, north and up (exactly Zenith's horizon frame). We
 * smooth it so the sky doesn't shiver when you hold still, but follow quickly when you move,
 * and turn magnetic north into true north with the magnetic declination for your location.
 */
package io.github.lionblaze55.zenith.sky

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Mat3
import kotlin.math.acos
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class Orientation(context: Context) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotation: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    /** True if the phone has the sensors for pointing mode. */
    val available get() = rotation != null

    private val compass: Sensor? = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    /** Compass accuracy as Android reports it (0 = unreliable .. 3 = high). */
    @Volatile var accuracy = 3
        private set

    @Volatile private var target: DoubleArray? = null     // quaternion w, x, y, z (device -> world)
    private var smooth: DoubleArray? = null
    private var declination = 0.0

    /** Degrees added to the heading by hand, to line the sky up when the compass is off. */
    var headingOffset = 0.0

    fun start() {
        rotation?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        // Only for its accuracy: the rotation sensor doesn't reliably say when the compass is off.
        compass?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }
    fun stop() { sm.unregisterListener(this); smooth = null }

    /** Sets the place, so azimuths are measured from true north. */
    fun setLocation(lat: Double, lon: Double) {
        declination = GeomagneticField(lat.toFloat(), lon.toFloat(), 0f, System.currentTimeMillis()).declination.toDouble()
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
        val q = FloatArray(4)
        SensorManager.getQuaternionFromVector(q, e.values)   // w, x, y, z
        target = doubleArrayOf(q[0].toDouble(), q[1].toDouble(), q[2].toDouble(), q[3].toDouble())
    }

    override fun onAccuracyChanged(sensor: Sensor?, acc: Int) {
        if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) accuracy = acc
    }

    /**
     * The view matrix (horizon -> camera) for this frame, or null before the first reading.
     * Call once per frame; it moves the smoothed orientation towards the latest reading.
     */
    fun view(): Mat3? {
        val t = target ?: return null
        val s = smooth
        smooth = if (s == null) t.copyOf() else {
            // Turn faster the further we are behind: steady when still, responsive when moving.
            val angle = angleBetween(s, t)
            val k = (0.06 + angle / (8 * DEG)).coerceIn(0.06, 0.6)
            slerp(s, t, k)
        }
        val r = matrix(smooth!!)     // device -> magnetic east/north/up
        // Camera axes are the device axes (x right, y up, z out of the screen), so horizon ->
        // camera is the transpose, after turning magnetic north to true north.
        return r.transposed() * Mat3.rotZ((declination + headingOffset) * DEG)
    }

    private fun matrix(q: DoubleArray): Mat3 {
        val (w, x, y, z) = q.toList()
        return Mat3(doubleArrayOf(
            1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
            2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
            2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y),
        ))
    }

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]

    private fun angleBetween(a: DoubleArray, b: DoubleArray) = 2 * acos(abs(dot(a, b)).coerceAtMost(1.0))

    private fun slerp(a: DoubleArray, b0: DoubleArray, t: Double): DoubleArray {
        var b = b0
        var d = dot(a, b)
        if (d < 0) { b = DoubleArray(4) { -b0[it] }; d = -d }
        if (d > 0.9995) {
            val r = DoubleArray(4) { a[it] + (b[it] - a[it]) * t }
            val n = sqrt(dot(r, r))
            return DoubleArray(4) { r[it] / n }
        }
        val th = acos(d)
        val s0 = sin((1 - t) * th) / sin(th)
        val s1 = sin(t * th) / sin(th)
        return DoubleArray(4) { a[it] * s0 + b[it] * s1 }
    }
}
