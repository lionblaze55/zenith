/*
 * The sky's time. Normally the present; you can move it, stop it, or run it fast in either
 * direction.
 */
package io.github.lionblaze55.zenith.sky

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

class SkyClock {
    /** The real time. Screenshot tests replace it with a fixed moment. */
    var source: () -> Long = { System.currentTimeMillis() }
        set(value) {
            field = value
            goLive()
        }

    /** At [real] the sky showed [sky], and it has run at [rate] since. */
    private class Anchor(val real: Long, val sky: Long, val rate: Double)
    private var anchor by mutableStateOf(source().let { Anchor(it, it, 1.0) })

    /** How fast the sky's time runs: 1 = real time, 0 = stopped, negative = backwards. */
    val rate get() = anchor.rate

    fun realNow(): Long = source()

    /** The time the sky shows now. */
    fun now(): Long = anchor.sky + ((realNow() - anchor.real) * anchor.rate).toLong()

    /** True when the sky shows the present moment. */
    val isLive get() = rate == 1.0 && abs(anchor.sky - anchor.real) < 60_000

    /** Moves the sky to a moment. It keeps running at the same rate from there. */
    fun jumpTo(epochMs: Long) {
        anchor = Anchor(realNow(), epochMs, rate)
    }

    /** Moves the sky forwards, or back if negative. */
    fun shift(deltaMs: Long) = jumpTo(now() + deltaMs)

    /** Changes how fast time runs, from the moment shown. */
    fun runAt(rate: Double) {
        anchor = Anchor(realNow(), now(), rate)
    }

    /** Back to the present, at normal speed. */
    fun goLive() {
        anchor = realNow().let { Anchor(it, it, 1.0) }
    }
}
