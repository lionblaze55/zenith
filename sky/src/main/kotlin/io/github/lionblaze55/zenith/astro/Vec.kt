/*
 * Small vector and matrix types for the astronomy code. Directions on the sky are unit vectors;
 * frames are 3x3 rotation matrices. Kept deliberately plain (doubles, no operator tricks beyond
 * the obvious) so the maths in the other files reads like the textbook formulas.
 */
package io.github.lionblaze55.zenith.astro

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Multiply degrees by this to get radians: `sin(30 * DEG)`. */
const val DEG = PI / 180.0
/** Multiply radians by this to get degrees. */
const val RAD = 180.0 / PI
const val TWO_PI = 2 * PI

/** A 3D vector. Sky directions are unit vectors; positions are in AU or km as noted. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    /** For unit vectors, the cosine of the angle between them. */
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    /** A vector at right angles to both, by the right-hand rule. */
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val l = length()
        return if (l == 0.0) this else Vec3(x / l, y / l, z / l)
    }

    /** Longitude-like angle in radians, 0..2π (right ascension, ecliptic longitude, ...). */
    fun lon(): Double {
        val a = atan2(y, x)
        return if (a < 0) a + TWO_PI else a
    }

    /** Latitude-like angle in radians, -π/2..π/2 (declination, altitude, ...). */
    fun lat(): Double = asin((z / length()).coerceIn(-1.0, 1.0))

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)

        /** Unit vector for a longitude and latitude in radians. */
        fun fromSpherical(lon: Double, lat: Double) = Vec3(cos(lat) * cos(lon), cos(lat) * sin(lon), sin(lat))

        /** Unit vector for right ascension and declination in degrees. */
        fun fromRaDecDeg(raDeg: Double, decDeg: Double) = fromSpherical(raDeg * DEG, decDeg * DEG)
    }
}

/** Angle between two unit vectors, in radians. Accurate for tiny angles too. */
fun angleBetween(a: Vec3, b: Vec3): Double = atan2((a cross b).length(), a dot b)

/**
 * A 3x3 matrix, stored row by row in [m]. Used for rotations between sky frames: `matrix * v` turns
 * a vector, and `b * a` is "first a, then b".
 */
class Mat3(val m: DoubleArray) {
    init { require(m.size == 9) }

    operator fun times(v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )

    operator fun times(o: Mat3): Mat3 {
        val r = DoubleArray(9)
        for (i in 0..2) for (j in 0..2) {
            r[i * 3 + j] = m[i * 3] * o.m[j] + m[i * 3 + 1] * o.m[3 + j] + m[i * 3 + 2] * o.m[6 + j]
        }
        return Mat3(r)
    }

    /** The transpose, which for a rotation is its inverse. */
    fun transposed() = Mat3(doubleArrayOf(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]))

    fun row(i: Int) = Vec3(m[i * 3], m[i * 3 + 1], m[i * 3 + 2])

    companion object {
        val IDENTITY = Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))

        /** Matrix whose rows are [a], [b], [c]. */
        fun rows(a: Vec3, b: Vec3, c: Vec3) = Mat3(doubleArrayOf(a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z))

        // These turn vectors by [a] radians about an axis, counter-clockwise when the axis points at you.

        /** Turns about x: y towards z. */
        fun rotX(a: Double) = Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, cos(a), -sin(a), 0.0, sin(a), cos(a)))
        /** Turns about y: z towards x. */
        fun rotY(a: Double) = Mat3(doubleArrayOf(cos(a), 0.0, sin(a), 0.0, 1.0, 0.0, -sin(a), 0.0, cos(a)))
        /** Turns about z: x towards y. */
        fun rotZ(a: Double) = Mat3(doubleArrayOf(cos(a), -sin(a), 0.0, sin(a), cos(a), 0.0, 0.0, 0.0, 1.0))
    }
}

/** [x] wrapped into 0..360. */
fun norm360(x: Double): Double {
    val r = x % 360.0
    return if (r < 0) r + 360.0 else r
}

/** [x] wrapped into -180..180. */
fun norm180(x: Double): Double {
    val r = norm360(x)
    return if (r > 180) r - 360 else r
}
