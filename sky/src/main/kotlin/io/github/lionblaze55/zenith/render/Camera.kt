/*
 * Building the view matrix (horizon frame -> camera) from where you're looking.
 *
 * The horizon frame is x = east, y = north, z = up. The camera looks down its -z axis with
 * +y up the screen and +x to the right, so the matrix rows are the camera's right, up and
 * backward directions written in horizon coordinates.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.norm360
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object Camera {
    /** Looking towards azimuth [azDeg] (from north through east) and altitude [altDeg], horizon level. */
    fun lookAt(azDeg: Double, altDeg: Double): Mat3 {
        val az = azDeg * DEG
        val alt = altDeg.coerceIn(-89.99, 89.99) * DEG   // straight up, "right" would have no meaning
        val forward = Vec3(sin(az) * cos(alt), cos(az) * cos(alt), sin(alt))
        val right = Vec3(cos(az), -sin(az), 0.0)
        val up = right cross forward
        return Mat3.rows(right, up, -forward)
    }

    /** The horizon-frame direction at the centre of the screen. */
    fun forward(view: Mat3): Vec3 = -view.row(2)

    /** Screen-up direction in the horizon frame. */
    fun up(view: Mat3): Vec3 = view.row(1)

    /** Azimuth (degrees) the camera faces. */
    fun azimuth(view: Mat3): Double = azAlt(forward(view)).first

    /** Altitude (degrees) the camera faces. */
    fun altitude(view: Mat3): Double = azAlt(forward(view)).second

    /** Azimuth and altitude (degrees) of a horizon-frame direction. */
    fun azAlt(h: Vec3): Pair<Double, Double> = norm360(atan2(h.x, h.y) * RAD) to asin(h.z.coerceIn(-1.0, 1.0)) * RAD
}
