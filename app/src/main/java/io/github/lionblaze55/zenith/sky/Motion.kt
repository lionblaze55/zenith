/*
 * The parts SkyCamera's movements are made of: how a move speeds up and slows down, and what has to
 * be remembered while one is under way. SkyCamera moves them on, once per frame.
 *
 * To change how a movement feels, change the curves and times here.
 */
package io.github.lionblaze55.zenith.sky

import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.render.Camera
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

// ---- Curves: progress 0..1 in, how far along the move is 0..1 out ----

/** Slow, fast, slow. */
internal fun ease(t: Double) = if (t < 0.5) 4 * t * t * t else 1 - (-2 * t + 2).pow(3) / 2

/** Fast, then slowing to a stop. */
internal fun easeOut(t: Double) = 1 - (1 - t).pow(3)

/** Between two fields of view. Zooming feels even when it's even in ratio, not in degrees, hence the logarithms. */
internal fun lerpLog(from: Double, to: Double, t: Double) = exp(ln(from) + (ln(to) - ln(from)) * t)

/**
 * The dive towards an object: speeds up for the first 40%, then brakes into it. The two halves meet
 * at the same speed, so there's no jolt.
 */
internal fun dive(t: Double) =
    if (t < DIVE_PEAK) DIVE_PEAK * (t / DIVE_PEAK).pow(3)
    else DIVE_PEAK + (1 - DIVE_PEAK) * easeOut((t - DIVE_PEAK) / (1 - DIVE_PEAK))

/** How fast [dive] is going at [t]: 0 at both ends, 3 at the fastest (1 would be the average). */
internal fun diveSpeed(t: Double) =
    if (t < DIVE_PEAK) 3 * (t / DIVE_PEAK).pow(2) else 3 * (1 - (t - DIVE_PEAK) / (1 - DIVE_PEAK)).pow(2)

private const val DIVE_PEAK = 0.4

// ---- Moves under way ----

/** Zooming without turning. [t] goes from 0 to 1 in [SECONDS]. */
internal class Zoom(val from: Double, val to: Double) {
    var t = 0.0

    companion object {
        const val SECONDS = 0.5
    }
}

/** A short turn to a fixed point while zooming in on it. [t] goes from 0 to 1 in [SECONDS]. */
internal class Glide(
    val fromAz: Double, val fromAlt: Double, val toAz: Double, val toAlt: Double, val fromFov: Double, val toFov: Double,
) {
    var t = 0.0

    companion object {
        const val SECONDS = 0.5
    }
}

/**
 * A flight to a target: pull back to [cruiseFov] (if it's far off) while turning to it, then dive in
 * towards it, fast at first and braking at the end, overshooting a touch and settling at [toFov]. The
 * stars stream past during the dive. SkyCamera aims at the target afresh every frame, so it lands
 * exactly even if the target moves or time is running fast.
 *
 * Times are in seconds; [t] is how long it's been going.
 */
internal class Flight(
    val fromAz: Double, val fromAlt: Double, val fromFov: Double, val cruiseFov: Double, val toFov: Double,
    val turnTime: Double, val diveTime: Double, val onArrival: () -> Unit,
) {
    var t = 0.0
    private val divesIn = toFov < cruiseFov
    val settleTime = if (divesIn) 0.4 else 0.0
    /** Where the dive aims: a little past the target zoom, for the settle. */
    val diveFov = if (divesIn) toFov * 0.9 else toFov
}

/** Zoom speed in ln(field of view) per second, during and after a pinch, and the pixel it zooms about. */
internal class Pinch {
    var speed = 0.0
    var x = 0f
    var y = 0f
    var lastNanos = 0L
}

/** A short blend away from the view [from], so switching to or from pointing doesn't jump. */
internal class Blend(val from: Mat3) {
    var t = 0.0

    /** The view between [from] and [to]. */
    fun towards(to: Mat3): Mat3 {
        val e = ease(t)
        val forward = (Camera.forward(from) * (1 - e) + Camera.forward(to) * e).normalized()
        val up = Camera.up(from) * (1 - e) + Camera.up(to) * e
        val right = (forward cross up).normalized()
        return Mat3.rows(right, right cross forward, -forward)
    }

    companion object {
        const val SECONDS = 0.45
    }
}
